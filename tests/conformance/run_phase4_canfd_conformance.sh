#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
BUILD_DIR="$SCRIPT_DIR/build/canfd"
UPDATE_EVIDENCE=0
for arg in "$@"; do
  if [ "$arg" = "--update-evidence" ]; then UPDATE_EVIDENCE=1; fi
done
if [ "$UPDATE_EVIDENCE" -eq 1 ]; then
  EVIDENCE_DIR="${EVIDENCE_DIR:-$REPO_ROOT/research/phase-4/evidence-canfd}"
else
  EVIDENCE_DIR="${EVIDENCE_DIR:-$BUILD_DIR/evidence-canfd}"
fi
IFACE="${VCAN_IFACE:-vcan0}"
LIBCANARD_DIR="${LIBCANARD_DIR:-$REPO_ROOT/../libcanard}"

ACTUAL_SHA="$(git -C "$LIBCANARD_DIR" rev-parse HEAD)"
if [ "$ACTUAL_SHA" != "d362f195c074f37056dfe5aef33e4558da3cd53a" ]; then
  echo "ERROR: Unexpected libcanard commit $ACTUAL_SHA" >&2
  exit 1
fi
ip link show "$IFACE" >/dev/null 2>&1

mkdir -p "$BUILD_DIR/classes" "$EVIDENCE_DIR"
cd "$REPO_ROOT"
./mvnw --batch-mode --no-transfer-progress -DskipTests test-compile >/dev/null

gcc -std=c11 -Wall -Wextra -Werror -O2 \
  "$SCRIPT_DIR/c/canfd_bridge.c" \
  -o "$BUILD_DIR/canfd_bridge"

gcc -std=c11 -Wall -Wextra -Werror -O2 \
  -I"$LIBCANARD_DIR/libcanard" \
  -I"$LIBCANARD_DIR/lib/cavl2" \
  "$LIBCANARD_DIR/libcanard/canard.c" \
  "$SCRIPT_DIR/c/canfd_peer.c" \
  -o "$BUILD_DIR/canfd_peer"

javac --release 8 \
  -cp "$REPO_ROOT/target/classes" \
  -d "$BUILD_DIR/classes" \
  "$SCRIPT_DIR/java/io/github/cyphalj/conformance/fd/SocketCanFdDriver.java" \
  "$SCRIPT_DIR/java/io/github/cyphalj/conformance/fd/Phase4CanFdRunner.java"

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

run_fd_pair() {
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
    java -cp "$CP" io.github.cyphalj.conformance.fd.Phase4CanFdRunner "$IFACE" "$BUILD_DIR/canfd_bridge" "$rx_mode" > "$fifo" 2>&1 &
  else
    "$BUILD_DIR/canfd_peer" "$IFACE" "$rx_mode" > "$fifo" 2>&1 &
  fi
  local rx_pid=$!

  exec 3<"$fifo"
  wait_ready /dev/fd/3 "${case_id}_rx"
  cat <&3 > "$rx_out" &
  local drain_pid=$!

  local tx_rc=0
  if [ "$tx_side" = "java" ]; then
    java -cp "$CP" io.github.cyphalj.conformance.fd.Phase4CanFdRunner "$IFACE" "$BUILD_DIR/canfd_bridge" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
  else
    "$BUILD_DIR/canfd_peer" "$IFACE" "$tx_mode" > "$tx_out" 2>&1 || tx_rc=$?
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
    echo "$case_id (iface=$IFACE, format=CAN_FD, tx_rc=$tx_rc, rx_rc=$rx_rc)"
    echo "--- TX ($tx_side/$tx_mode) ---"
    cat "$tx_out"
    echo "--- RX ($rx_side/$rx_mode) ---"
    echo "READY"
    cat "$rx_out"
    echo "--- Frames captured ---"
    cat "$trace"
  } | tee "$log"

  if [ "$tx_rc" -ne 0 ] || [ "$rx_rc" -ne 0 ]; then
    echo "$case_id: FAIL" >&2
    exit 1
  fi
  echo "$case_id: PASS"
}

run_fd_pair p4_fd_case_01 java fd_msg_rx c fd_msg_tx
run_fd_pair p4_fd_case_02 c fd_msg_rx java fd_msg_tx
run_fd_pair p4_fd_case_03 c fd_svc_server java fd_svc_client
run_fd_pair p4_fd_case_04 java fd_svc_server c fd_svc_client

echo "ALL PHASE 4 CAN FD VCAN0 CASES PASSED"
