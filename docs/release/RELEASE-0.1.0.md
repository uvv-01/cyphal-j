# Cyphal-J 0.1.0 — Published Release

- **Maven coordinates:** `io.github.uvv-01:cyphal-j:0.1.0`
- **Publication status:** Published on Maven Central (maintainer-confirmed Sonatype Portal status: **PUBLISHED**).
- **Maven Central:** https://central.sonatype.com/artifact/io.github.uvv-01/cyphal-j
- **Git tag:** [`v0.1.0`](https://github.com/uvv-01/cyphal-j/tree/v0.1.0)
- **Release branch:** `research/step-3.9-virtual-can`
- **Tagged commit:** `006aa17f2ccb3913b88796a64378bc4fde373331`

## Maven dependency

```xml
<dependency>
    <groupId>io.github.uvv-01</groupId>
    <artifactId>cyphal-j</artifactId>
    <version>0.1.0</version>
</dependency>
```

## What the release contains

Cyphal-J 0.1.0 is an independently authored Java 8 Cyphal/CAN v1.0 transport library and build-time PyDSDL-to-Java generator. The Java runtime artifact targets Java 8 bytecode and depends on `java.base` only. The published distribution includes the main JAR, sources, Javadoc, and the DSDL generator ZIP.

The release verification record reports 113/113 tests under the DSDL code-generation profile, independent external-consumer checks on JDK 8 and JDK 17, and local Linux SocketCAN `vcan0` interoperability checks against the pinned libcanard v4.0.0 test peer. These are bounded verification results, not a claim of complete Cyphal conformance.

## Explicit limitations

- No production physical CAN/CAN FD hardware driver ships in the artifact; applications must provide a `CanDriver`.
- No execution on physical CAN hardware or embedded target board is claimed.
- MicroEJ, JamaicaVM, and other Embedded JVM compatibility remains unverified by execution.
- No hardware WCET or hard real-time guarantee is claimed.
- The release implements a bounded Cyphal/CAN v1.0 scope; it does not implement redundant transports, PnP Node-ID allocation, or a Cyphal v1.1 wire path.

## Historical tag note

The `v0.1.0` tag is immutable. Its README and release checklist were captured before Maven Central publication and therefore retain historical pre-publication wording. This file is the current correction on `main`; the tag was not rewritten and the published artifact was not modified.

## Follow-up

The GitHub repository visibility and a GitHub Releases page are separate from Maven Central publication. They must be completed by the repository owner after the repository-wide history/security review.