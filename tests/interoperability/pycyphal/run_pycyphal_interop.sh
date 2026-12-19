#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
CONF_DIR="$REPO_ROOT/tests/conformance"
BUILD_DIR="$SCRIPT_DIR/build"
EVIDENCE_DIR="${EVIDENCE_DIR:-$BUILD_DIR/evidence}"
IFACE="${VCAN_IFACE:-vcan0}"

check_pycyphal_deps() {
  "$1" -c "import pycyphal, pycyphal.transport.can.media.socketcan" >/dev/null 2>&1
}

resolve_pycyphal_python() {
  if [ -n "${PYCYPHAL_PYTHON:-}" ]; then
    local resolved
    resolved="$(command -v "$PYCYPHAL_PYTHON" 2>/dev/null || printf '%s' "$PYCYPHAL_PYTHON")"
    if [ ! -x "$resolved" ] || ! check_pycyphal_deps "$resolved"; then
      echo "ERROR: Supplied PYCYPHAL_PYTHON ($PYCYPHAL_PYTHON) is missing or lacks pycyphal/python-can." >&2
      exit 1
    fi
    PYCYPHAL_PYTHON="$resolved"
    return 0
  fi

  local candidates=()
  [ -x "$REPO_ROOT/.venv-pycyphal/bin/python" ] && candidates+=("$REPO_ROOT/.venv-pycyphal/bin/python")
  [ -x "$REPO_ROOT/.venv/bin/python" ] && candidates+=("$REPO_ROOT/.venv/bin/python")
  [ -n "${VIRTUAL_ENV:-}" ] && [ -x "$VIRTUAL_ENV/bin/python" ] && candidates+=("$VIRTUAL_ENV/bin/python")
  command -v python3 >/dev/null 2>&1 && candidates+=("$(command -v python3)")

  local cand
  for cand in "${candidates[@]}"; do
    if [ -x "$cand" ] && check_pycyphal_deps "$cand"; then
      PYCYPHAL_PYTHON="$cand"
      return 0
    fi
  done

  cat >&2 <<EOF
ERROR: No Python interpreter with pinned pycyphal (1.27.1) and python-can was found.
Setup an isolated environment:
  python3 -m venv "$REPO_ROOT/.venv-pycyphal"
  "$REPO_ROOT/.venv-pycyphal/bin/python" -m pip install -r "$SCRIPT_DIR/requirements.lock"
Or pass PYCYPHAL_PYTHON=/path/to/venv/bin/python $0
EOF
  exit 1
}

resolve_dsdl_python() {
  if [ -n "${DSDL_PYTHON:-}" ] && [ -x "$DSDL_PYTHON" ] && "$DSDL_PYTHON" -c "import pydsdl, jinja2" >/dev/null 2>&1; then
    return 0
  fi
  for cand in "$REPO_ROOT/.venv/bin/python" "${VIRTUAL_ENV:-}/bin/python" "$PYCYPHAL_PYTHON" "$(command -v python3 || true)"; do
    if [ -n "$cand" ] && [ -x "$cand" ] && "$cand" -c "import pydsdl, jinja2" >/dev/null 2>&1; then
      DSDL_PYTHON="$cand"
      return 0
    fi
  done
  echo "ERROR: Could not find Python with pydsdl and jinja2 (set DSDL_PYTHON)." >&2
  exit 1
}

for cmd in gcc java javac candump ip; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "ERROR: Missing tool $cmd" >&2; exit 1; }
done
resolve_pycyphal_python
resolve_dsdl_python
ip link show "$IFACE" >/dev/null 2>&1 || { echo "ERROR: $IFACE does not exist" >&2; exit 1; }

mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dsdl" "$EVIDENCE_DIR"
cd "$REPO_ROOT"
./mvnw --batch-mode --no-transfer-progress -DskipTests test-compile >/dev/null
"$DSDL_PYTHON" tools/dsdl-java-generator/generate.py --dsdl src/test/dsdl --out "$BUILD_DIR/dsdl" >/dev/null

gcc -std=c11 -Wall -Wextra -Werror -O2 "$REPO_ROOT/tests/interoperability/libcanard-v4/c/socketcan_bridge.c" -o "$BUILD_DIR/socketcan_bridge"
gcc -std=c11 -Wall -Wextra -Werror -O2 "$CONF_DIR/c/canfd_bridge.c" -o "$BUILD_DIR/canfd_bridge"

javac --release 8 -cp "$REPO_ROOT/target/classes" -d "$BUILD_DIR/classes"   $(find "$BUILD_DIR/dsdl" -name '*.java')   "$REPO_ROOT/tests/interoperability/libcanard-v4/java/io/github/cyphalj/interop/SocketCanDriver.java"   "$CONF_DIR/java/io/github/cyphalj/interop/Phase4ConformanceRunner.java"   "$CONF_DIR/java/io/github/cyphalj/conformance/fd/SocketCanFdDriver.java"   "$CONF_DIR/java/io/github/cyphalj/conformance/fd/Phase4CanFdRunner.java"

CP="$REPO_ROOT/target/classes:$BUILD_DIR/classes"

wait_ready() {
  local fifo="$1" label="$2" line=""
  if ! read -r -t 10 line < "$fifo" || [ "$line" != "READY" ]; then
    echo "ERROR waiting for READY from $label (got '$line')" >&2
    return 1
  fi
}

run_pyc_pair() {
  local case_id="$1" runner_kind="$2" rx_side="$3" rx_mode="$4" tx_side="$5" tx_mode="$6"
  local trace="$EVIDENCE_DIR/${case_id}.candump"
  local log="$EVIDENCE_DIR/${case_id}.log"
  local rx_out="$BUILD_DIR/${case_id}_rx.out" tx_out="$BUILD_DIR/${case_id}_tx.out" fifo="$BUILD_DIR/${case_id}.fifo"
  rm -f "$trace" "$log" "$rx_out" "$tx_out" "$fifo"
  mkfifo "$fifo"

  candump -L "$IFACE" > "$trace" 2>/dev/null &
  local candump_pid=$!
  sleep 0.15

  local j_class bridge
  if [ "$runner_kind" = "fd" ]; then
    j_class="io.github.cyphalj.conformance.fd.Phase4CanFdRunner"
    bridge="$BUILD_DIR/canfd_bridge"
  else
    j_class="io.github.cyphalj.interop.Phase4ConformanceRunner"
    bridge="$BUILD_DIR/socketcan_bridge"
  fi

  if [ "$rx_side" = "java" ]; then
    java -cp "$CP" "$j_class" "$IFACE" "$bridge" "$rx_mode" > "$fifo" 2>&1 &
  else
    "$PYCYPHAL_PYTHON" "$SCRIPT_DIR/pycyphal_peer.py" "$IFACE" "$rx_mode" > "$fifo" 2>&1 &
  fi
  local rx_pid=$!

  exec 3<"$fifo"
  wait_ready /dev/fd/3 "${case_id}_rx"
  cat <&3 > "$rx_out" &
  local drain_pid=$!

  local tx_rc=0
  if [ "$tx_side" = "java" ]; then
    java -cp "$CP" "$j_class" "$IFACE" "$bridge" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
  else
    "$PYCYPHAL_PYTHON" "$SCRIPT_DIR/pycyphal_peer.py" "$IFACE" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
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

run_pyc_pair pyc_cl_01 classic java boundary_rx pyc cl_boundary_tx
run_pyc_pair pyc_cl_02 classic pyc cl_boundary_rx java boundary_tx
run_pyc_pair pyc_cl_03 classic java rollover_rx pyc cl_rollover_tx
run_pyc_pair pyc_cl_04 classic pyc cl_rollover_rx java rollover_tx
run_pyc_pair pyc_cl_05 classic java anon_rx pyc cl_anon_tx
run_pyc_pair pyc_cl_06 classic pyc cl_anon_rx java anon_tx
run_pyc_pair pyc_cl_07 classic pyc cl_dsdl_svc_server java dsdl_service_client
run_pyc_pair pyc_cl_08 classic java cl_svc_server pyc cl_svc_client
run_pyc_pair pyc_cl_09 classic java preempt_rx pyc cl_preempt_tx
run_pyc_pair pyc_cl_10 classic pyc cl_xsub_preempt_rx java cl_xsub_preempt_tx
run_pyc_pair pyc_cl_11 classic java cl_pyc_adversarial_rx pyc cl_adversarial_tx
run_pyc_pair pyc_cl_12 classic pyc cl_adversarial_rx java cl_adversarial_tx
run_pyc_pair pyc_fd_01 fd java fd_msg_rx pyc fd_msg_tx
run_pyc_pair pyc_fd_02 fd pyc fd_msg_rx java fd_msg_tx
run_pyc_pair pyc_fd_03 fd pyc fd_svc_server java fd_svc_client
run_pyc_pair pyc_fd_04 fd java fd_svc_server pyc fd_svc_client
run_pyc_pair pyc_fd_05 fd java fd_anon_rx pyc fd_anon_tx
run_pyc_pair pyc_fd_06 fd pyc fd_anon_rx java fd_anon_tx

echo "ALL PYCYPHAL V1.27.1 VCAN0 INTEROPERABILITY CASES PASSED"
