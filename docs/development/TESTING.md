# Testing Cyphal-J

## Test strategy

Tests should be layered and should make the source of expected behavior explicit.

### Unit tests

Use for pure logic with deterministic inputs and outputs:
- CAN frame validation and driver send/receive behavior;
- CAN identifier encoding/decoding;
- CRC and transfer-ID arithmetic;
- frame/tail-byte validation;
- serialization and deserialization;
- timeout and state-machine edge cases.

### Component tests

Use for interactions between related components:
- in-memory CAN driver and bounded receive queue;
- transfer engine and driver abstraction;
- multi-frame transfer assembly and reassembly;
- bounded queue behavior and backpressure;
- message publisher/subscriber lifecycle.

Use the deterministic in-memory driver where possible. Tests must not depend on physical CAN hardware.

### Integration tests

Use for end-to-end behavior across composed library components:
- two in-memory nodes exchanging messages;
- service request/response;
- transfer timeout, duplicate and out-of-order handling;
- resource cleanup and node shutdown.

### Specification vectors

Every normative vector should record:
- Cyphal specification version and section/table;
- relevant transport profile;
- source URL or source document identifier;
- expected bytes/fields;
- any adaptation performed to make the vector executable.

Do not copy vectors without recording their source and applicable license/terms.

### Independent interoperability

A round-trip test between two instances of Cyphal-J is not independent interoperability. For interoperability claims, identify the external implementation and version, exchange direction, transport configuration, test data, logs/captures and any known limitations.

### Hardware tests

Keep hardware test evidence separate from desktop simulation:
- board, MCU/CPU and CAN controller;
- runtime/JDK and version;
- driver/adapter version;
- bitrate and CAN/CAN-FD configuration;
- instrumentation and timing methodology;
- memory measurement method;
- test conditions and raw results.

Do not infer real-time determinism or bounded memory from ordinary desktop tests.

## Running tests

Run the full configured suite:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify
```

Run tests without cleaning:

```sh
./mvnw test
```

Test reports are written under `target/surefire-reports/`.

## Test naming and organization

Use descriptive test class names ending in `Test`. Keep tests under the same package as the unit under test where package-private access is necessary. Organize by behavior rather than by implementation class when that improves readability.

Actual repository test layout:

```text
src/test/java/
  build/                            # Java 8 classfile major-version (52) compatibility guard
  io/github/cyphalj/dsdl/           # DsdlBitCodec unit tests
  io/github/cyphalj/transport/can/    # IDs, CRC, Transfer-ID, framing, node pub/sub & RPC tests
src/test/resources/spec-vectors/      # Traceable Cyphal/CAN v1.0 wire vectors
src/dsdl-integration-test/java/       # Generated DSDL + node transport integration tests (-Pdsdl-codegen)
tools/dsdl-java-generator/tests/      # Python DSDL generator, collision, versioning & allocation suites
tools/dsdl-java-poc/tests/            # Historical DSDL PoC verification tests
examples/external-consumer/           # Standalone external Maven consumer verification project
tests/interoperability/libcanard-v4/  # Classic CAN Linux vcan0 interoperability harness vs libcanard v4.0.0
tests/conformance/                    # Phase 4 Classic CAN & CAN FD Linux vcan0 conformance harnesses
```

## Current coverage boundary

Software unit, component, integration, and spec-vector suites validate `CyphalCanId`, `Crc16CcittFalse`, `TransferIdCounter`, `CanTransferCodec` (Classic CAN and CAN FD), `CyphalMessageNode` (pub/sub, anonymous messages, unicast service RPC, session/resource bounds, and priority preemption), `DsdlBitCodec`, generated DSDL round trips, and `JavaCompatibilityTest` (major version `52`). Bidirectional `vcan0` interoperability against `OpenCyphal/libcanard` v4.0.0 is verified locally on Linux. Physical CAN/CAN-FD controller hardware, Embedded JVMs, and hardware WCET remain untested.
## DSDL Code Generation, Java 8 Execution, and Virtual-CAN Checks

Run build-time DSDL code generation and integration tests:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=python3
(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)
```

Execute the full compiled JUnit suite directly on a Java 8 runtime while using JDK 17+ for Maven itself:

```sh
./mvnw --batch-mode --no-transfer-progress test -Pdsdl-codegen -Ddsdl.python=python3 -Djvm=/path/to/jdk8/bin/java
```

Run Linux `vcan0` Classic CAN and CAN FD interoperability against pinned `OpenCyphal/libcanard` v4.0.0 (`d362f195`):

```sh
./tests/interoperability/libcanard-v4/run_interop.sh all
./tests/conformance/run_phase4_conformance.sh
./tests/conformance/run_phase4_canfd_conformance.sh
```

By default these scripts write transient logs and `candump` traces under each harness `build/` directory so committed evidence under `research/phase-4/evidence*` and `tests/interoperability/libcanard-v4/{results,traces}` is preserved; pass `--update-evidence` only when intentionally refreshing tracked evidence. Note that GitHub-hosted `ubuntu-latest` (Azure kernel) runners frequently omit the `vcan` kernel module, so `.github/workflows/vcan-interop.yml` is manual (`workflow_dispatch`) and live virtual-CAN checks run locally on Linux hosts/VMs with `vcan` enabled.
