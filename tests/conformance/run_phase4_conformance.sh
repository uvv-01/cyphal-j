#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
INTEROP_DIR="$REPO_ROOT/tests/interoperability/libcanard-v4"
BUILD_DIR="$SCRIPT_DIR/build"
UPDATE_EVIDENCE=0
for arg in "$@"; do
  if [ "$arg" = "--update-evidence" ]; then UPDATE_EVIDENCE=1; fi
done
if [ "$UPDATE_EVIDENCE" -eq 1 ]; then
  EVIDENCE_DIR="${EVIDENCE_DIR:-$REPO_ROOT/research/phase-4/evidence}"
else
  EVIDENCE_DIR="${EVIDENCE_DIR:-$BUILD_DIR/evidence}"
fi
IFACE="${VCAN_IFACE:-vcan0}"
LIBCANARD_DIR="${LIBCANARD_DIR:-$REPO_ROOT/../libcanard}"
PINNED_LIBCANARD_SHA="d362f195c074f37056dfe5aef33e4558da3cd53a"

check_python_deps() {
  "$1" -c "import pydsdl, jinja2" >/dev/null 2>&1
}

resolve_dsdl_python() {
  if [ -n "${DSDL_PYTHON:-}" ]; then
    local resolved
    resolved="$(command -v "$DSDL_PYTHON" 2>/dev/null || printf '%s' "$DSDL_PYTHON")"
    if [ ! -x "$resolved" ]; then
      echo "ERROR: Supplied DSDL_PYTHON is not executable: $DSDL_PYTHON" >&2
      exit 1
    fi
    if ! check_python_deps "$resolved"; then
      echo "ERROR: Supplied DSDL_PYTHON ($resolved) lacks required 'pydsdl' and 'jinja2' packages." >&2
      echo "Install pinned dependencies: $resolved -m pip install -r $REPO_ROOT/tools/dsdl-java-generator/requirements.lock" >&2
      exit 1
    fi
    DSDL_PYTHON="$resolved"
    return 0
  fi

  local candidates=()
  [ -x "$REPO_ROOT/.venv/bin/python" ] && candidates+=("$REPO_ROOT/.venv/bin/python")
  [ -n "${VIRTUAL_ENV:-}" ] && [ -x "$VIRTUAL_ENV/bin/python" ] && candidates+=("$VIRTUAL_ENV/bin/python")
  command -v python3 >/dev/null 2>&1 && candidates+=("$(command -v python3)")
  command -v python >/dev/null 2>&1 && candidates+=("$(command -v python)")

  local cand
  for cand in "${candidates[@]}"; do
    if [ -x "$cand" ] && check_python_deps "$cand"; then
      DSDL_PYTHON="$cand"
      return 0
    fi
  done

  cat >&2 <<EOF
ERROR: No Python interpreter with 'pydsdl' and 'jinja2' was found.
Clean-checkout setup options:
  1) Create a repository virtual environment and install pinned build-time tools:
       python3 -m venv "$REPO_ROOT/.venv"
       "$REPO_ROOT/.venv/bin/python" -m pip install -r "$REPO_ROOT/tools/dsdl-java-generator/requirements.lock"
  2) Or supply an existing prepared environment via DSDL_PYTHON:
       DSDL_PYTHON=/path/to/venv/bin/python "$0"
EOF
  exit 1
}

for cmd in gcc java javac candump git ip; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "ERROR: Required tool '$cmd' not found on PATH." >&2
    exit 1
  fi
done

resolve_dsdl_python

if [ ! -f "$LIBCANARD_DIR/libcanard/canard.c" ]; then
  cat >&2 <<EOF
ERROR: Pinned OpenCyphal libcanard v4.0.0 not found at $LIBCANARD_DIR.
Clone it adjacent to this repository or set LIBCANARD_DIR:
  git clone https://github.com/OpenCyphal/libcanard.git "$LIBCANARD_DIR"
  git -C "$LIBCANARD_DIR" checkout --detach "$PINNED_LIBCANARD_SHA"
EOF
  exit 1
fi
ACTUAL_SHA="$(git -C "$LIBCANARD_DIR" rev-parse HEAD)"
if [ "$ACTUAL_SHA" != "$PINNED_LIBCANARD_SHA" ]; then
  echo "ERROR: Unexpected libcanard commit $ACTUAL_SHA (expected $PINNED_LIBCANARD_SHA)" >&2
  exit 1
fi

ip link show "$IFACE" >/dev/null 2>&1 || {
  echo "ERROR: SocketCAN interface '$IFACE' not found. Setup: sudo modprobe vcan && sudo ip link add dev $IFACE type vcan && sudo ip link set up $IFACE" >&2
  exit 1
}

mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dsdl" "$EVIDENCE_DIR"
cd "$REPO_ROOT"
./mvnw --batch-mode --no-transfer-progress -DskipTests test-compile >/dev/null
"$DSDL_PYTHON" tools/dsdl-java-generator/generate.py --dsdl src/test/dsdl --out "$BUILD_DIR/dsdl" >/dev/null

gcc -std=c11 -Wall -Wextra -Werror -O2   "$INTEROP_DIR/c/socketcan_bridge.c"   -o "$BUILD_DIR/socketcan_bridge"

gcc -std=c11 -Wall -Wextra -Werror -O2   -I"$LIBCANARD_DIR/libcanard"   -I"$LIBCANARD_DIR/lib/cavl2"   "$LIBCANARD_DIR/libcanard/canard.c"   "$SCRIPT_DIR/c/conformance_peer.c"   -o "$BUILD_DIR/conformance_peer"

javac --release 8   -cp "$REPO_ROOT/target/classes"   -d "$BUILD_DIR/classes"   $(find "$BUILD_DIR/dsdl" -name '*.java')   "$INTEROP_DIR/java/io/github/cyphalj/interop/SocketCanDriver.java"   "$SCRIPT_DIR/java/io/github/cyphalj/interop/Phase4ConformanceRunner.java"

CP="$REPO_ROOT/target/classes:$BUILD_DIR/classes"

wait_ready() {
  local fifo="$1"
  local label="$2"
  local line=""
  if ! read -r -t 10 line < "$fifo"; then
    echo "Timed out waiting for READY from $label" >&2
    return 1
  fi
  if [ "$line" != "READY" ]; then
    echo "Expected READY from $label, got: $line" >&2
    return 1
  fi
}

run_pair() {
  local case_id="$1"
  local rx_side="$2"
  local rx_mode="$3"
  local tx_side="$4"
  local tx_mode="$5"

  local trace="$EVIDENCE_DIR/${case_id}.candump"
  local log="$EVIDENCE_DIR/${case_id}.log"
  local rx_out="$BUILD_DIR/${case_id}_rx.out"
  local tx_out="$BUILD_DIR/${case_id}_tx.out"
  local fifo="$BUILD_DIR/${case_id}.fifo"
  rm -f "$trace" "$log" "$rx_out" "$tx_out" "$fifo"
  mkfifo "$fifo"

  candump -L "$IFACE" > "$trace" 2>/dev/null &
  local candump_pid=$!
  sleep 0.15

  if [ "$rx_side" = "java" ]; then
    java -cp "$CP" io.github.cyphalj.interop.Phase4ConformanceRunner "$IFACE" "$BUILD_DIR/socketcan_bridge" "$rx_mode" > "$fifo" 2>&1 &
  else
    "$BUILD_DIR/conformance_peer" "$IFACE" "$rx_mode" > "$fifo" 2>&1 &
  fi
  local rx_pid=$!

  exec 3<"$fifo"
  wait_ready /dev/fd/3 "${case_id}_rx"
  cat <&3 > "$rx_out" &
  local drain_pid=$!

  local tx_rc=0
  if [ "$tx_side" = "java" ]; then
    java -cp "$CP" io.github.cyphalj.interop.Phase4ConformanceRunner "$IFACE" "$BUILD_DIR/socketcan_bridge" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
  else
    "$BUILD_DIR/conformance_peer" "$IFACE" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
  fi

  local rx_rc=0
  wait "$rx_pid" || rx_rc=$?
  wait "$drain_pid" || true
  exec 3<&-
  rm -f "$fifo"
  sleep 0.15
  kill "$candump_pid" >/dev/null 2>&1 || true
  wait "$candump_pid" >/dev/null 2>&1 || true

  {
    echo "$case_id (iface=$IFACE, tx_rc=$tx_rc, rx_rc=$rx_rc)"
    echo "--- TX ($tx_side/$tx_mode) ---"
    cat "$tx_out"
    echo "--- RX ($rx_side/$rx_mode) ---"
    echo "READY"
    cat "$rx_out"
    echo "--- Frames captured ---"
    wc -l "$trace"
  } | tee "$log"

  if [ "$tx_rc" -ne 0 ] || [ "$rx_rc" -ne 0 ]; then
    echo "$case_id: FAIL" >&2
    exit 1
  fi
  echo "$case_id: PASS"
}

run_tid_policy_comparison() {
  local case_id="p4_case_07"
  local trace="$EVIDENCE_DIR/${case_id}.candump"
  local log="$EVIDENCE_DIR/${case_id}.log"
  local j_out="$BUILD_DIR/${case_id}_java_rx.out"
  local c_out="$BUILD_DIR/${case_id}_lc_rx.out"
  local tx_out="$BUILD_DIR/${case_id}_tx.out"
  local j_fifo="$BUILD_DIR/${case_id}_java.fifo"
  local c_fifo="$BUILD_DIR/${case_id}_c.fifo"
  rm -f "$trace" "$log" "$j_out" "$c_out" "$tx_out" "$j_fifo" "$c_fifo"
  mkfifo "$j_fifo" "$c_fifo"

  candump -L "$IFACE" > "$trace" 2>/dev/null &
  local candump_pid=$!
  sleep 0.15

  java -cp "$CP" io.github.cyphalj.interop.Phase4ConformanceRunner "$IFACE" "$BUILD_DIR/socketcan_bridge" tid_policy_rx > "$j_fifo" 2>&1 &
  local j_pid=$!
  "$BUILD_DIR/conformance_peer" "$IFACE" tid_policy_lc_rx > "$c_fifo" 2>&1 &
  local c_pid=$!

  exec 3<"$j_fifo"
  exec 4<"$c_fifo"
  wait_ready /dev/fd/3 "${case_id}_java_rx"
  wait_ready /dev/fd/4 "${case_id}_lc_rx"
  cat <&3 > "$j_out" &
  local j_drain=$!
  cat <&4 > "$c_out" &
  local c_drain=$!

  local tx_rc=0
  "$BUILD_DIR/conformance_peer" "$IFACE" tid_policy_tx > "$tx_out" 2>&1 || tx_rc=$?

  local j_rc=0 c_rc=0
  wait "$j_pid" || j_rc=$?
  wait "$c_pid" || c_rc=$?
  wait "$j_drain" "$c_drain" || true
  exec 3<&-
  exec 4<&-
  rm -f "$j_fifo" "$c_fifo"
  sleep 0.15
  kill "$candump_pid" >/dev/null 2>&1 || true
  wait "$candump_pid" >/dev/null 2>&1 || true

  {
    echo "$case_id (iface=$IFACE, tx_rc=$tx_rc, java_rx_rc=$j_rc, lc_rx_rc=$c_rc)"
    echo "--- TX (c/tid_policy_tx) ---"
    cat "$tx_out"
    echo "--- Cyphal-J RX (half-modulo policy) ---"
    echo "READY"
    cat "$j_out"
    echo "--- libcanard RX (diff>1 policy) ---"
    echo "READY"
    cat "$c_out"
    echo "--- Frames captured ---"
    wc -l "$trace"
  } | tee "$log"

  if [ "$tx_rc" -ne 0 ] || [ "$j_rc" -ne 0 ] || [ "$c_rc" -ne 0 ]; then
    echo "$case_id: FAIL" >&2
    exit 1
  fi
  echo "$case_id: PASS"
}

run_pair p4_case_01a java boundary_rx c boundary_tx
run_pair p4_case_01b c boundary_rx java boundary_tx
run_pair p4_case_02a java rollover_rx c rollover_tx
run_pair p4_case_02b c rollover_rx java rollover_tx
run_pair p4_case_03a java anon_rx c anon_tx
run_pair p4_case_03b c anon_rx java anon_tx
run_pair p4_case_04 java preempt_rx c preempt_tx
run_pair p4_case_04b c xsub_preempt_rx java cl_xsub_preempt_tx
run_pair p4_case_05 c dsdl_service_server java dsdl_service_client
run_pair p4_case_06 java adversarial_rx c adversarial_tx
run_tid_policy_comparison

echo "ALL PHASE 4 VCAN0 CONFORMANCE CASES PASSED"
