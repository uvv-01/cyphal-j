#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
BUILD_DIR="$SCRIPT_DIR/build/bench"
IFACE="${VCAN_IFACE:-vcan0}"
JAVA_BIN="${BENCH_JAVA:-java}"

for cmd in gcc "$JAVA_BIN" javac ip; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "ERROR: Required tool '$cmd' not found." >&2
    exit 1
  fi
done

ip link show "$IFACE" >/dev/null 2>&1 || {
  echo "ERROR: SocketCAN interface '$IFACE' not found." >&2
  exit 1
}

mkdir -p "$BUILD_DIR/classes"
cd "$REPO_ROOT"
./mvnw --batch-mode --no-transfer-progress -DskipTests compile >/dev/null

gcc -std=c11 -Wall -Wextra -Werror -O2 \
  "$REPO_ROOT/tests/interoperability/libcanard-v4/c/socketcan_bridge.c" \
  -o "$BUILD_DIR/socketcan_bridge"

gcc -std=c11 -Wall -Wextra -Werror -O2 \
  "$SCRIPT_DIR/c/canfd_bridge.c" \
  -o "$BUILD_DIR/canfd_bridge"

javac --release 8 \
  -cp "$REPO_ROOT/target/classes" \
  -d "$BUILD_DIR/classes" \
  "$SCRIPT_DIR/java/io/github/cyphalj/conformance/bench/VcanSocketCanDriver.java" \
  "$SCRIPT_DIR/java/io/github/cyphalj/conformance/bench/Phase5VcanBenchmarkRunner.java"

"$JAVA_BIN" -Xms256m -Xmx256m -XX:+UseG1GC \
  -cp "$REPO_ROOT/target/classes:$BUILD_DIR/classes" \
  io.github.cyphalj.conformance.bench.Phase5VcanBenchmarkRunner \
  "$IFACE" \
  "$BUILD_DIR/socketcan_bridge" \
  "$BUILD_DIR/canfd_bridge"
