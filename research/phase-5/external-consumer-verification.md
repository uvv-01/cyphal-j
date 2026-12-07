# External Consumer Verification Record (`AUD-03`)

- **Consumer Project:** `examples/external-consumer/` (`com.example:cyphal-j-external-consumer:1.0.0`)
- **Consumed Library Artifact:** `io.github.uvv-01:cyphal-j:0.1.0-rc.1` (plus `:zip:dsdl-generator`)
- **Isolation Guarantees:** Separate standalone `pom.xml` (not a Maven submodule of the root POM), zero references to root `src/`, `target/`, `tools/`, or internal test classes, resolved exclusively against an isolated `-Dmaven.repo.local` directory.
- **Test Environment:** Ubuntu `24.04` `x86_64`, Maven `3.9.16`, OpenJDK `17.0.21.1` (build toolchain, `--release 8`), BellSoft Liberica JDK `1.8.0_514-b05` (runtime check), Python `3.12.3` (`pydsdl==1.25.0`, `Jinja2==3.1.6`).
- **Executed Commands:**
  ```bash
  ./mvnw -B -ntp clean install -DskipTests -Dmaven.repo.local=/tmp/p55-iso-m2
  (cd examples/external-consumer &&     mvn -B -ntp clean test -Dmaven.repo.local=/tmp/p55-iso-m2 -Ddsdl.python=.../python &&     mvn -B -ntp test -Dmaven.repo.local=/tmp/p55-iso-m2 -Ddsdl.python=.../python -Djvm=/home/cyphal/tools/runtimes/jdk8u514-lite/bin/java &&     mvn -B -ntp exec:java -Dexec.mainClass=com.example.consumer.ExternalConsumerApp -Dmaven.repo.local=/tmp/p55-iso-m2 -Ddsdl.python=.../python)
  ```
- **Observed Results:**
  - Unpacked `io.github.uvv-01:cyphal-j:dsdl-generator:0.1.0-rc.1:zip` and generated `acme/SensorReading.java`, `acme/GetScaleRequest.java`, `acme/GetScaleResponse.java`.
  - OpenJDK 17 (`--release 8`): `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).
  - Liberica JDK 8 (`1.8.0_514-b05`): `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).
  - `ExternalConsumerApp`: `EXTERNAL_CONSUMER_OK sensor_id=7 temp=24.5 scale_found=true scale_gain=2.5 closed_driver=true post_close=true timeout=true`.
- **What This Proves & Explicit Limitations:**
  - Proves clean Maven resolution, build-time DSDL generation from `:dsdl-generator` ZIP, Java 8 compatibility, public pub/sub & RPC APIs, polling, reception timestamps, closed-driver/timeout error handling, and `AutoCloseable` cleanup using `InMemoryCanBus`.
  - Does **not** prove physical CAN/CAN-FD transceivers, physical bus timing/arbitration, Embedded JVMs, or native `CanDriver` adapters.
