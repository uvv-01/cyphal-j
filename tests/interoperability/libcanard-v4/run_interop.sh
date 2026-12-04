#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
LIBCANARD_DIR="${LIBCANARD_DIR:-}"
IFACE="${VCAN_IFACE:-vcan0}"
BUILD_DIR="$SCRIPT_DIR/build"
TRACES_DIR="$SCRIPT_DIR/traces"
RESULTS_DIR="$SCRIPT_DIR/results"

REQ_CASE="${1:-all}"
case "$REQ_CASE" in
  A|B|C|D|all) ;;
  *)
    echo "Usage: $0 [A|B|C|D|all]" >&2
    exit 2
    ;;
esac

PINNED_LIBCANARD_SHA="d362f195c074f37056dfe5aef33e4558da3cd53a"
if [ -z "$LIBCANARD_DIR" ]; then
  if [ -f "$REPO_ROOT/../libcanard/libcanard/canard.c" ]; then
    LIBCANARD_DIR="$(cd "$REPO_ROOT/../libcanard" && pwd)"
  else
    LIBCANARD_DIR="$BUILD_DIR/libcanard"
    if [ ! -f "$LIBCANARD_DIR/libcanard/canard.c" ]; then
      mkdir -p "$BUILD_DIR"
      echo "Cloning pinned libcanard v4.0.0 into $LIBCANARD_DIR..."
      git clone https://github.com/OpenCyphal/libcanard.git "$LIBCANARD_DIR"
      git -C "$LIBCANARD_DIR" checkout --detach "$PINNED_LIBCANARD_SHA"
    fi
  fi
fi

if [ ! -f "$LIBCANARD_DIR/libcanard/canard.c" ]; then
  echo "ERROR: libcanard v4.0.0 source not found at $LIBCANARD_DIR" >&2
  exit 1
fi
ACTUAL_SHA="$(git -C "$LIBCANARD_DIR" rev-parse HEAD)"
if [ "$ACTUAL_SHA" != "d362f195c074f37056dfe5aef33e4558da3cd53a" ]; then
  echo "ERROR: Unexpected libcanard commit $ACTUAL_SHA (expected d362f195c074f37056dfe5aef33e4558da3cd53a)" >&2
  exit 1
fi

ip link show "$IFACE" >/dev/null 2>&1 || {
  echo "ERROR: $IFACE does not exist. Create it with: sudo modprobe vcan && sudo ip link add dev $IFACE type vcan && sudo ip link set up $IFACE" >&2
  exit 1
}

mkdir -p "$BUILD_DIR/classes" "$TRACES_DIR" "$RESULTS_DIR"

echo "=== Building Cyphal-J production classes (Maven) ==="
cd "$REPO_ROOT"
./mvnw --batch-mode --no-transfer-progress -DskipTests test-compile >/dev/null

echo "=== Building test-only SocketCAN bridge and libcanard v4.0.0 peer ==="
gcc -std=c11 -Wall -Wextra -Werror -O2 \
  "$SCRIPT_DIR/c/socketcan_bridge.c" \
  -o "$BUILD_DIR/socketcan_bridge"

gcc -std=c11 -Wall -Wextra -Werror -O2 \
  -I"$LIBCANARD_DIR/libcanard" \
  -I"$LIBCANARD_DIR/lib/cavl2" \
  "$LIBCANARD_DIR/libcanard/canard.c" \
  "$SCRIPT_DIR/c/libcanard_peer.c" \
  -o "$BUILD_DIR/libcanard_peer"

echo "=== Compiling Java 8 compatible interop harness ==="
javac --release 8 \
  -cp "$REPO_ROOT/target/classes" \
  -d "$BUILD_DIR/classes" \
  "$SCRIPT_DIR/java/io/github/cyphalj/interop/SocketCanDriver.java" \
  "$SCRIPT_DIR/java/io/github/cyphalj/interop/InteroperabilityRunner.java"

wait_ready() {
  local log_file="$1"
  local i=0
  while [ "$i" -lt 100 ]; do
    if grep -q "^READY$" "$log_file" 2>/dev/null; then
      return 0
    fi
    sleep 0.1
    i=$((i + 1))
  done
  echo "ERROR: Receiver did not emit READY within 10s. Log:" >&2
  cat "$log_file" >&2 || true
  return 1
}

run_case() {
  local case_id="$1"
  local trace_file="$TRACES_DIR/case_${case_id,,}.candump"
  local log_file="$RESULTS_DIR/case_${case_id,,}.log"
  local rx_out="$BUILD_DIR/rx_${case_id}.out"
  local tx_out="$BUILD_DIR/tx_${case_id}.out"

  rm -f "$rx_out" "$tx_out" "$trace_file" "$log_file"

  echo "=== Running Case $case_id on $IFACE ==="
  candump -L "$IFACE" > "$trace_file" 2>&1 &
  local candump_pid=$!
  sleep 0.2

  local rx_pid=0
  local tx_rc=0
  local rx_rc=0

  case "$case_id" in
    A)
      java -cp "$REPO_ROOT/target/classes:$BUILD_DIR/classes" \
        io.github.cyphalj.interop.InteroperabilityRunner \
        --case A --iface "$IFACE" --bridge "$BUILD_DIR/socketcan_bridge" \
        > "$rx_out" 2>&1 &
      rx_pid=$!
      wait_ready "$rx_out"
      "$BUILD_DIR/libcanard_peer" \
        --mode tx --iface "$IFACE" --node-id 17 --subject 1234 \
        --priority 2 --transfer-id 0 --payload-hex 1122334455 \
        > "$tx_out" 2>&1 || tx_rc=$?
      ;;
    B)
      "$BUILD_DIR/libcanard_peer" \
        --mode rx --iface "$IFACE" --node-id 17 --subject 1234 \
        --expected-source 42 --priority 3 --transfer-id 0 \
        --payload-hex A1B2C3D4E5F607 --timeout-ms 10000 \
        > "$rx_out" 2>&1 &
      rx_pid=$!
      wait_ready "$rx_out"
      java -cp "$REPO_ROOT/target/classes:$BUILD_DIR/classes" \
        io.github.cyphalj.interop.InteroperabilityRunner \
        --case B --iface "$IFACE" --bridge "$BUILD_DIR/socketcan_bridge" \
        > "$tx_out" 2>&1 || tx_rc=$?
      ;;
    C)
      java -cp "$REPO_ROOT/target/classes:$BUILD_DIR/classes" \
        io.github.cyphalj.interop.InteroperabilityRunner \
        --case C --iface "$IFACE" --bridge "$BUILD_DIR/socketcan_bridge" \
        > "$rx_out" 2>&1 &
      rx_pid=$!
      wait_ready "$rx_out"
      "$BUILD_DIR/libcanard_peer" \
        --mode tx --iface "$IFACE" --node-id 17 --subject 1234 \
        --priority 4 --transfer-id 3 \
        --payload-hex 0102030405060708090A0B0C0D0E0F10111213 \
        > "$tx_out" 2>&1 || tx_rc=$?
      ;;
    D)
      "$BUILD_DIR/libcanard_peer" \
        --mode rx --iface "$IFACE" --node-id 17 --subject 1234 \
        --expected-source 42 --priority 5 --transfer-id 0 \
        --payload-hex 101112131415161718191A1B1C1D1E1F20212223 --timeout-ms 10000 \
        > "$rx_out" 2>&1 &
      rx_pid=$!
      wait_ready "$rx_out"
      java -cp "$REPO_ROOT/target/classes:$BUILD_DIR/classes" \
        io.github.cyphalj.interop.InteroperabilityRunner \
        --case D --iface "$IFACE" --bridge "$BUILD_DIR/socketcan_bridge" \
        > "$tx_out" 2>&1 || tx_rc=$?
      ;;
  esac

  wait "$rx_pid" || rx_rc=$?
  sleep 0.2
  kill "$candump_pid" 2>/dev/null || true
  wait "$candump_pid" 2>/dev/null || true

  {
    echo "Case $case_id (iface=$IFACE, tx_rc=$tx_rc, rx_rc=$rx_rc)"
    echo "--- TX output ---"
    cat "$tx_out"
    echo "--- RX output ---"
    cat "$rx_out"
    echo "--- Captured vcan0 frames ---"
    cat "$trace_file"
  } | tee "$log_file"

  if [ "$tx_rc" -ne 0 ] || [ "$rx_rc" -ne 0 ]; then
    echo "Case $case_id: FAIL" >&2
    return 1
  fi
  if [ ! -s "$trace_file" ]; then
    echo "Case $case_id: FAIL (no CAN frames captured in $trace_file)" >&2
    return 1
  fi
  echo "Case $case_id: PASS"
}

if [ "$REQ_CASE" = "all" ]; then
  run_case A
  run_case B
  run_case C
  run_case D
else
  run_case "$REQ_CASE"
fi
