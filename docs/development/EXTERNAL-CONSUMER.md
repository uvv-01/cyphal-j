# Cyphal-J Installation & External Consumer Guide

This guide explains how to consume `io.github.uvv-01:cyphal-j` from an independent Java 8+ Maven project (see the runnable standalone project in [`examples/external-consumer/`](../../examples/external-consumer/)), generate Java classes from custom `.dsdl` schemas without cloning the Cyphal-J repository, and verify message/service communication over `InMemoryCanBus`.

## 1. Prerequisites

- **JDK 17+** for Maven execution (compiles your application and generated types for `--release 8` or higher)
- **Maven 3.9.6+**
- **Python >= 3.9** with build-time DSDL dependencies installed from `requirements.lock` (`pydsdl==1.25.0`, `Jinja2==3.1.6`)

`io.github.uvv-01:cyphal-j:0.1.0` is published on Maven Central, and `0.2.0` is the current source release baseline. To test local source builds (such as `0.2.0`) against an isolated Maven repository, install from a source checkout first:

```bash
./mvnw --batch-mode --no-transfer-progress install -DskipTests
```

## 2. Consumer `pom.xml` Configuration

Add `cyphal-j` as a runtime dependency, unpack the `:dsdl-generator` zip classifier during `generate-sources`, execute `generate.py` on `src/main/dsdl`, and register `${project.build.directory}/generated-sources/dsdl`:

```xml
<properties>
    <maven.compiler.release>8</maven.compiler.release>
    <cyphalj.version>0.2.0</cyphalj.version>
    <dsdl.python>python3</dsdl.python>
</properties>

<dependencies>
    <dependency>
        <groupId>io.github.uvv-01</groupId>
        <artifactId>cyphal-j</artifactId>
        <version>${cyphalj.version}</version>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-dependency-plugin</artifactId>
            <version>3.8.1</version>
            <executions>
                <execution>
                    <id>unpack-dsdl-generator</id>
                    <phase>generate-sources</phase>
                    <goals><goal>unpack</goal></goals>
                    <configuration>
                        <artifactItems>
                            <artifactItem>
                                <groupId>io.github.uvv-01</groupId>
                                <artifactId>cyphal-j</artifactId>
                                <version>${cyphalj.version}</version>
                                <type>zip</type>
                                <classifier>dsdl-generator</classifier>
                                <outputDirectory>${project.build.directory}/dsdl-generator</outputDirectory>
                            </artifactItem>
                        </artifactItems>
                    </configuration>
                </execution>
            </executions>
        </plugin>
        <plugin>
            <groupId>org.codehaus.mojo</groupId>
            <artifactId>exec-maven-plugin</artifactId>
            <version>3.5.0</version>
            <executions>
                <execution>
                    <id>generate-dsdl-java</id>
                    <phase>generate-sources</phase>
                    <goals><goal>exec</goal></goals>
                    <configuration>
                        <executable>${dsdl.python}</executable>
                        <arguments>
                            <argument>${project.build.directory}/dsdl-generator/generate.py</argument>
                            <argument>--dsdl</argument>
                            <argument>${project.basedir}/src/main/dsdl</argument>
                            <argument>--out</argument>
                            <argument>${project.build.directory}/generated-sources/dsdl</argument>
                        </arguments>
                    </configuration>
                </execution>
            </executions>
        </plugin>
        <plugin>
            <groupId>org.codehaus.mojo</groupId>
            <artifactId>build-helper-maven-plugin</artifactId>
            <version>3.6.0</version>
            <executions>
                <execution>
                    <id>add-generated-dsdl-sources</id>
                    <phase>generate-sources</phase>
                    <goals><goal>add-source</goal></goals>
                    <configuration>
                        <sources>
                            <source>${project.build.directory}/generated-sources/dsdl</source>
                        </sources>
                    </configuration>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

Install the generator's Python requirements once using `target/dsdl-generator/requirements.lock`:

```bash
python3 -m pip install -r target/dsdl-generator/requirements.lock
```

## 3. Example DSDL Schemas

`src/main/dsdl/acme/SensorReading.1.0.dsdl`:
```text
uint16 PROTOCOL_VERSION = 1
uint16 sensor_id
float16 value_c
bool ok
@sealed
```

`src/main/dsdl/acme/GetScale.1.0.dsdl`:
```text
uint16 channel_id
@sealed
---
bool found
float32 gain
uint8[<=8] label
@sealed
```

## 4. Consumer Java Usage

```java
InMemoryCanBus bus = new InMemoryCanBus();
CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
InMemoryCanDriver driverA = bus.createDriver(caps, 64, false);
InMemoryCanDriver driverB = bus.createDriver(caps, 64, false);
driverA.open();
driverB.open();

CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
        .transferIdTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
        .incompleteTransferTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
        .maximumTransferPayloadBytes(4096)
        .build();

try (CyphalMessageNode nodeA = new CyphalMessageNode(driverA, 10, CanFrame.Format.CLASSIC, System::nanoTime, limits);
     CyphalMessageNode nodeB = new CyphalMessageNode(driverB, 20, CanFrame.Format.CLASSIC, System::nanoTime, limits);
     CyphalMessageNode.Subscription sub = nodeB.subscribe(1000, msg -> {
         SensorReading reading = SensorReading.deserialize(msg.getPayload());
         long rxNanos = msg.getReceptionTimestampNanos();
     });
     CyphalMessageNode.ServiceSubscription svc = nodeB.registerService(50, req -> {
         GetScaleRequest r = GetScaleRequest.deserialize(req.getPayload());
         return new GetScaleResponse(r.channel_id == 3, 2.5f, new long[] {'d', 'e', 'g', 'C'}).serialize();
     })) {

    // Publish DSDL message
    MessagePublishResult pub = nodeA.publishMessage(1000, 3, new SensorReading(7, 24.5f, true).serialize());
    nodeB.pollAvailable();

    // Service RPC with explicit polling loop (no background thread)
    ServiceCall call = nodeA.callService(20, 50, 2, new GetScaleRequest(3).serialize(), TimeUnit.SECONDS.toNanos(1));
    while (!call.getResponse().isDone()) {
        nodeB.pollAvailable();
        nodeA.pollAvailable();
    }
    GetScaleResponse resp = GetScaleResponse.deserialize(call.getResponse().get().getPayload());
} finally {
    driverB.close();
    driverA.close();
}
```

## 5. Moving from Desktop Simulation to Physical CAN

`InMemoryCanBus` / `InMemoryCanDriver` validate Cyphal framing, Transfer-IDs, CRC, sessions, and DSDL serialization in software. Using Cyphal-J on physical CAN 2.0B or CAN FD hardware requires supplying your own `CanDriver` implementation wrapping a platform SocketCAN/JNI or controller driver; physical hardware execution, Embedded JVMs, and hardware timing remain outside current release validation.
