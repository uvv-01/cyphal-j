# Testing Cyphal-J

## Test strategy

Tests should be layered and should make the source of expected behavior explicit.

### Unit tests

Use for pure logic with deterministic inputs and outputs:
- CAN frame validation and driver send/receive behavior;\n- CAN identifier encoding/decoding;
- CRC and transfer-ID arithmetic;
- frame/tail-byte validation;
- serialization and deserialization;
- timeout and state-machine edge cases.

### Component tests

Use for interactions between related components:
- in-memory CAN driver and bounded receive queue;\n- transfer engine and driver abstraction;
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

The planned test source layout is:

```text
src/test/java/<package-root>/
  unit/
  component/
  integration/
src/test/resources/
  spec-vectors/
  dsdl-fixtures/
  interoperability/
```

Avoid adding empty directories until the first relevant test or fixture exists.

## Current coverage boundary

At the current foundation stage, the configured JUnit dependency and Java 8 class-file guard validate the build setup. They do not test Cyphal behavior. Protocol-specific suites are added alongside the corresponding implementation steps, not fabricated before production code exists.
