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
JDK8_BIN="${JDK8_BIN:-}"
MODE="${1:-all}"

if [ -z "$JDK17_BIN" ] || [ ! -x "$JDK17_BIN" ]; then
  echo "ERROR: JDK 17+ executable not found (set JDK17_BIN)." >&2
  exit 1
fi

require_jdk8() {
  if [ -z "$JDK8_BIN" ] || [ ! -x "$JDK8_BIN" ]; then
    echo "ERROR: Set JDK8_BIN=/path/to/jdk8/bin/java to run JDK 8 benchmark targets." >&2
    exit 1
  fi
}

mkdir -p "$OUT_DIR"
cd "$REPO_ROOT"

echo "=== Compiling main + test + generated DSDL benchmarks ==="
./mvnw -B -ntp test-compile -Pdsdl-codegen -Ddsdl.python="$DSDL_PY" >/dev/null
CP_FILE="$(mktemp /tmp/cyphalj-bench-cp.XXXXXX)"
trap 'rm -f "$CP_FILE"' EXIT
./mvnw -B -ntp dependency:build-classpath -Dmdep.includeScope=test -Dmdep.outputFile="$CP_FILE" >/dev/null
CP="target/test-classes:target/classes:$(cat "$CP_FILE")"

BENCH_REGEX='io\.github\.cyphalj\.bench\..*'

run_jmh_jdk() {
  local tag="$1"
  local java_bin="$2"
  local jvm_opts="$3"

  echo "=== Running JMH Throughput + GC on $tag ($java_bin $jvm_opts) ==="
  "$java_bin" $jvm_opts -cp "$CP" org.openjdk.jmh.Main \
    -bm thrpt -tu s -f 2 -wi 2 -i 4 -w 500ms -r 500ms -prof gc \
    -rf json -rff "$OUT_DIR/jmh-${tag}-thrpt-gc.json" \
    "$BENCH_REGEX" | tee "$OUT_DIR/jmh-${tag}-thrpt-gc.txt"

  echo "=== Running JMH Sample Latency on $tag ($java_bin $jvm_opts) ==="
  "$java_bin" $jvm_opts -cp "$CP" org.openjdk.jmh.Main \
    -bm sample -tu us -f 1 -wi 2 -i 3 -w 500ms -r 500ms \
    -rf json -rff "$OUT_DIR/jmh-${tag}-sample-us.json" \
    "$BENCH_REGEX" | tee "$OUT_DIR/jmh-${tag}-sample-us.txt"
}

run_smoke() {
  "$JDK17_BIN" -Xms256m -Xmx256m -XX:+UseG1GC -cp "$CP" org.openjdk.jmh.Main \
    -bm thrpt -tu s -f 1 -wi 1 -i 1 -w 200ms -r 200ms -prof gc \
    "$BENCH_REGEX"
}

run_heap_and_rss() {
  local out="$OUT_DIR/heap-and-rss-baseline.txt"
  {
    echo "=== Sustained Heap & Process RSS Baseline (100,000 transfers) ==="
    date -u
    echo "--- JDK 17+ ($JDK17_BIN, -Xms256m -Xmx256m -XX:+UseG1GC) ---"
    "$JDK17_BIN" -version 2>&1
    "$JDK17_BIN" -Xms256m -Xmx256m -XX:+UseG1GC -Xlog:gc*:file="$OUT_DIR/gc-jdk17-heapcheck.log" \
      -cp "$CP" io.github.cyphalj.bench.CyphalJmhBenchmark --heap-check 100000
    if [ -n "$JDK8_BIN" ] && [ -x "$JDK8_BIN" ]; then
      echo "--- JDK 8 ($JDK8_BIN, -Xms256m -Xmx256m -XX:+UseG1GC) ---"
      "$JDK8_BIN" -version 2>&1
      "$JDK8_BIN" -Xms256m -Xmx256m -XX:+UseG1GC -XX:+PrintGCDetails -XX:+PrintGCTimeStamps \
        -Xloggc:"$OUT_DIR/gc-jdk8-heapcheck.log" \
        -cp "$CP" io.github.cyphalj.bench.CyphalJmhBenchmark --heap-check 100000
    else
      echo "--- JDK 8 skipped (JDK8_BIN not set) ---"
    fi
    echo "--- Process RSS /usr/bin/time -v ---"
    /usr/bin/time -v "$JDK17_BIN" -Xms64m -Xmx64m -XX:+UseG1GC -cp "$CP" io.github.cyphalj.bench.CyphalJmhBenchmark --heap-check 25000 2>&1 | grep -E "Sustained|Maximum resident|User time|System time|Elapsed"
    if [ -n "$JDK8_BIN" ] && [ -x "$JDK8_BIN" ]; then
      /usr/bin/time -v "$JDK8_BIN" -Xms64m -Xmx64m -XX:+UseG1GC -cp "$CP" io.github.cyphalj.bench.CyphalJmhBenchmark --heap-check 25000 2>&1 | grep -E "Sustained|Maximum resident|User time|System time|Elapsed"
    fi
  } | tee "$out"
}

case "$MODE" in
  smoke)
    run_smoke
    ;;
  jdk17)
    run_jmh_jdk "jdk17" "$JDK17_BIN" "-Xms256m -Xmx256m -XX:+UseG1GC"
    ;;
  jdk8)
    require_jdk8
    run_jmh_jdk "jdk8" "$JDK8_BIN" "-Xms256m -Xmx256m -XX:+UseG1GC"
    ;;
  heap)
    run_heap_and_rss
    ;;
  all)
    run_jmh_jdk "jdk17" "$JDK17_BIN" "-Xms256m -Xmx256m -XX:+UseG1GC"
    if [ -n "$JDK8_BIN" ] && [ -x "$JDK8_BIN" ]; then
      run_jmh_jdk "jdk8" "$JDK8_BIN" "-Xms256m -Xmx256m -XX:+UseG1GC"
    else
      echo "Skipping JDK 8 JMH run (set JDK8_BIN=/path/to/jdk8/bin/java to enable)."
    fi
    run_heap_and_rss
    ;;
  *)
    echo "Usage: $0 [smoke|jdk17|jdk8|heap|all]" >&2
    exit 2
    ;;
esac
