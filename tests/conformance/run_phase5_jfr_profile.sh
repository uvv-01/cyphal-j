#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
OUT_DIR="${OUT_DIR:-$SCRIPT_DIR/build/benchmarks}"

resolve_dsdl_python() {
  if [ -n "${DSDL_PYTHON:-}" ]; then
    local resolved
    resolved="$(command -v "$DSDL_PYTHON" 2>/dev/null || printf '%s' "$DSDL_PYTHON")"
    if [ -x "$resolved" ] && "$resolved" -c "import pydsdl, jinja2" >/dev/null 2>&1; then
      printf '%s' "$resolved"
      return 0
    fi
    echo "ERROR: Supplied DSDL_PYTHON ($DSDL_PYTHON) is missing or lacks pydsdl/jinja2." >&2
    exit 1
  fi
  for cand in "$REPO_ROOT/.venv/bin/python" "${VIRTUAL_ENV:-}/bin/python" "$(command -v python3 || true)"; do
    if [ -n "$cand" ] && [ -x "$cand" ] && "$cand" -c "import pydsdl, jinja2" >/dev/null 2>&1; then
      printf '%s' "$cand"
      return 0
    fi
  done
  echo "ERROR: Could not find Python with pydsdl and jinja2 (set DSDL_PYTHON)." >&2
  exit 1
}

DSDL_PY="$(resolve_dsdl_python)"
JDK17_BIN="${JDK17_BIN:-$(command -v java || true)}"
JFR_BIN="${JFR_BIN:-$(command -v jfr || true)}"
if [ -z "$JDK17_BIN" ] || [ ! -x "$JDK17_BIN" ] || [ -z "$JFR_BIN" ] || [ ! -x "$JFR_BIN" ]; then
  echo "ERROR: Both JDK 17+ 'java' (JDK17_BIN) and 'jfr' (JFR_BIN) tools are required." >&2
  exit 1
fi

mkdir -p "$OUT_DIR"
cd "$REPO_ROOT"

./mvnw -B -ntp test-compile -Pdsdl-codegen -Ddsdl.python="$DSDL_PY" >/dev/null
CP_FILE="$(mktemp /tmp/cyphalj-jfr-cp.XXXXXX)"
trap 'rm -f "$CP_FILE"' EXIT
./mvnw -B -ntp dependency:build-classpath -Dmdep.includeScope=test -Dmdep.outputFile="$CP_FILE" >/dev/null
CP="target/test-classes:target/classes:$(cat "$CP_FILE")"

run_jfr_case() {
  local name="$1"
  local bench_pattern="$2"
  local jfr_file
  jfr_file="$(mktemp /tmp/cyphalj-${name}.XXXXXX.jfr)"
  rm -f "$jfr_file"
  echo "=== Recording JFR for $name ($bench_pattern) ==="
  "$JDK17_BIN" -Xms256m -Xmx256m -XX:+UseG1GC -cp "$CP" org.openjdk.jmh.Main \
    -bm thrpt -tu s -f 1 -wi 1 -i 3 -w 500ms -r 500ms \
    -jvmArgsAppend "-XX:StartFlightRecording=filename=${jfr_file},settings=profile,dumponexit=true" \
    "$bench_pattern" >/dev/null

  echo "=== JFR SUMMARY: $name ===" >> "$OUT_DIR/jfr-profile-summary.txt"
  "$JFR_BIN" summary "$jfr_file" >> "$OUT_DIR/jfr-profile-summary.txt"
  echo "" >> "$OUT_DIR/jfr-profile-summary.txt"

  python3 - "$jfr_file" "$name" "$JFR_BIN" << 'PY' >> "$OUT_DIR/jfr-profile-summary.txt"
import json, subprocess, sys
from collections import Counter, defaultdict

jfr_file, name, jfr_bin = sys.argv[1], sys.argv[2], sys.argv[3]

def dump(events):
    out = subprocess.check_output(
        [jfr_bin, "print", "--json", "--events", events, jfr_file],
        text=True,
        stderr=subprocess.DEVNULL,
    )
    data = json.loads(out)
    return data.get("recording", {}).get("events", [])

exec_evs = dump("jdk.ExecutionSample")
top_methods = Counter()
for ev in exec_evs:
    frames = (ev.get("values", {}).get("stackTrace") or {}).get("frames") or []
    for fr in frames:
        m = fr.get("method", {})
        cls = (m.get("type") or {}).get("name", "").replace("/", ".")
        if cls.startswith("io.github.cyphalj.") or cls.startswith("telemetry."):
            top_methods[f"{cls}.{m.get('name','?')}"] += 1
            break
print(f"--- Top Cyphal-J CPU Stack Leaf Methods ({len(exec_evs)} total samples) ---")
for k, v in top_methods.most_common(12):
    print(f"  {v:5d}  {k}")

alloc_evs = dump("jdk.ObjectAllocationSample")
alloc_by_type = Counter()
alloc_by_site = Counter()
alloc_bytes_by_type = defaultdict(int)
for ev in alloc_evs:
    vals = ev.get("values", {})
    cls_name = (vals.get("objectClass") or {}).get("name", "?").replace("/", ".")
    weight = int(vals.get("weight", 0) or 0)
    alloc_by_type[cls_name] += 1
    alloc_bytes_by_type[cls_name] += weight
    frames = (vals.get("stackTrace") or {}).get("frames") or []
    site = "<non-cyphalj>"
    for fr in frames:
        m = fr.get("method", {})
        c = (m.get("type") or {}).get("name", "").replace("/", ".")
        if (c.startswith("io.github.cyphalj.") or c.startswith("telemetry.")) and not c.startswith("io.github.cyphalj.bench.jmh_generated."):
            site = f"{c}.{m.get('name','?')}:{fr.get('lineNumber', '?')}"
            break
    alloc_by_site[(cls_name, site)] += weight

print(f"--- JFR ObjectAllocationSample ({len(alloc_evs)} events, weighted) ---")
for cls_name, total_w in sorted(alloc_bytes_by_type.items(), key=lambda kv: -kv[1])[:10]:
    print(f"  {total_w:12d} B  ({alloc_by_type[cls_name]:4d} samples)  {cls_name}")
print("--- Top Allocation Sites (Cyphal-J frames) ---")
for (cls_name, site), total_w in alloc_by_site.most_common(15):
    print(f"  {total_w:12d} B  {cls_name} <- {site}")

def parse_dur_ns(v):
    if v is None:
        return 0.0
    if isinstance(v, (int, float)):
        return float(v)
    s = str(v)
    if s.startswith("PT") and s.endswith("S"):
        return float(s[2:-1]) * 1e9
    return float(s)

mon_evs = dump("jdk.JavaMonitorEnter")
mon_by_cls = Counter()
mon_dur_ns = defaultdict(float)
for ev in mon_evs:
    vals = ev.get("values", {})
    mcls = (vals.get("monitorClass") or {}).get("name", "?").replace("/", ".")
    dur = parse_dur_ns(vals.get("duration", 0))
    frames = (vals.get("stackTrace") or {}).get("frames") or []
    site = "<unknown>"
    for fr in frames:
        m = fr.get("method", {})
        c = (m.get("type") or {}).get("name", "").replace("/", ".")
        if c.startswith("io.github.cyphalj.") and not c.startswith("io.github.cyphalj.bench.jmh_generated."):
            site = f"{c}.{m.get('name','?')}:{fr.get('lineNumber', '?')}"
            break
    mon_by_cls[(mcls, site)] += 1
    mon_dur_ns[(mcls, site)] += dur
print(f"--- JavaMonitorEnter Contention ({len(mon_evs)} events) ---")
for (mcls, site), cnt in mon_by_cls.most_common(10):
    print(f"  {cnt:5d} events  {mon_dur_ns[(mcls, site)]/1e6:8.3f} ms total  {mcls} @ {site}")

gc_evs = dump("jdk.GarbageCollection")
gc_total_ns = sum(parse_dur_ns(ev.get("values", {}).get("duration", 0)) for ev in gc_evs)
print(f"--- GarbageCollection: {len(gc_evs)} collections, total={gc_total_ns/1e6:.3f} ms ---\n")
PY
  rm -f "$jfr_file"
}

: > "$OUT_DIR/jfr-profile-summary.txt"
{
  echo "=== Cyphal-J JFR Profile Summary ($("$JDK17_BIN" -version 2>&1 | head -n 1), -Xms256m -Xmx256m -XX:+UseG1GC) ==="
  date -u
  echo ""
} >> "$OUT_DIR/jfr-profile-summary.txt"

run_jfr_case "pollIdle" "CyphalPollingJmhBenchmark.pollIdle"
run_jfr_case "msgCanFd150BMultiFrame" "CyphalPhase5JmhBenchmark.msgCanFd150BMultiFrame"
run_jfr_case "msgClassicMulti32B" "CyphalPhase5JmhBenchmark.msgClassicMulti32B"
run_jfr_case "serviceRoundTripCanFd48B" "CyphalPhase5JmhBenchmark.serviceRoundTripCanFd48B"
run_jfr_case "dsdlBatch" "CyphalDsdlJmhBenchmark.dsdlBatch"
run_jfr_case "concurrentPubSubAndService" "CyphalConcurrencyJmhBenchmark.concurrentPubSubAndService"

echo "Saved JFR summary to $OUT_DIR/jfr-profile-summary.txt"
