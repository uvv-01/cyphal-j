# Phase 5.1 — Embedded Java Compatibility Assessment

- **Target Scope:** Production sources under `src/main/java` (`20` files across `io.github.cyphalj.transport.can` and `io.github.cyphalj.dsdl`), compiled with `--release 8` (classfile major v52) and depending solely on `java.base`.
- **Status:** **Static source-level & JDK 8/17 desktop JVM assessment only.** No physical MCU, Embedded JVM SDK (MicroEJ VEE, JamaicaVM, or Liberica Embedded MinimalVM ARM/RISC-V), or hardware WCET has been executed.

---

## 1. Verified Source-Level Facts (`src/main/java`)

Static inspection of every import and concurrency/allocation primitive across `src/main/java` establishes:
1. **Zero runtime reflection or dynamic loading:** No `Class.forName`, `java.lang.reflect`, `MethodHandles`, `Proxy`, `ServiceLoader`, or custom `ClassLoader` usage exists anywhere in `src/main/java` or generated DSDL classes.
2. **Zero library-managed threads:** No `new Thread`, `ExecutorService`, `ForkJoinPool`, `Timer`, or daemon threads exist in `src/main/java`. All receive callbacks and service handlers run synchronously on the caller thread inside `CyphalMessageNode.poll()` / `pollAvailable()`.
3. **Zero external dependencies:** `jdeps --print-module-deps` on `target/cyphal-j-0.1.0-SNAPSHOT.jar` requires `java.base` only.
4. **Java 8 API surface relied upon by `src/main/java`:**
   - Language/collections: `AutoCloseable`, `ArrayList`, `LinkedHashMap`, `ArrayDeque`, `Arrays`, `ByteArrayOutputStream`.
   - Java 8 libraries: `java.util.Optional` (`CanDriver`, `CyphalMessageNode`, `InMemoryCanDriver`), `java.util.function.{Consumer, LongSupplier}` (`CyphalMessageNode`), `java.util.concurrent.{CompletableFuture, Future, TimeUnit, ExecutionException, TimeoutException}`, `java.util.concurrent.atomic.AtomicInteger`.

---

## 2. Existing Compatible Design Choices

- **Pure polling execution model:** Caller-driven `poll()` / `pollAvailable()` eliminates hidden background thread stacks, scheduler contention, and lock inversion between application threads and interrupt/RTOS loops.
- **Transport-neutral `CanDriver` SPI (`ADR-012`):** Narrow, non-blocking 6-method contract (`open`, `close`, `isOpen`, `send`, `poll`, `getCapabilities`) cleanly decouples Cyphal protocol logic from native SocketCAN, JNI, or MicroEJ SNI adapters.
- **Zero-slice DSDL serialization/deserialization (`DsdlBitCodec`):** Bit-level primitive serialization works into caller-supplied byte buffers (`serializeTo(byte[], int)`) and deserializes directly via `read(byte[], int, int, int, boolean)` without `Arrays.copyOfRange` tail slicing.
- **Explicit resource bounds (`CyphalMessageNodeLimits`):** Fixed caps on receive sessions, in-flight assemblies, frames per transfer, payload size, service sessions, pending requests, and message TX sessions prevent unbounded session-table growth.

---

## 3. Potential Compatibility Problems (By Target Profile)

| Target Runtime Profile | Verified / Researched Compatibility Posture | Concrete Friction Points in Current Code |
| --- | --- | --- |
| **Java 8+ Full/Minimal Embedded SE** *(e.g. Liberica Embedded MinimalVM on Embedded Linux ARM/RISC-V)* | **High compatibility** *(Java SE `java.base` subset)* | `Cyphal-J` already executes its 107-test suite on x86_64 Liberica JDK 8 (`jdk8u514-lite`) and JDK 17; per-poll heap allocations (`ArrayList`, `Arrays.copyOf`, `ByteArrayOutputStream`) still create minor GC churn requiring on-target pause/RSS measurement. |
| **JamaicaVM (aicas Real-Time / Safety-Critical Java)** *(research assessment)* | **Moderate compatibility** *(supports Java 8 SE libraries + deterministic GC / RTSJ options)* | Uses standard `java.base` APIs with no reflection/dynamic proxies. However, defensive `Arrays.copyOf`, `ByteArrayOutputStream`, and per-`poll()` `ArrayList` allocations are non-trivial for strict `NoHeapRealtimeThread` or deterministic WCET budgets without buffer pooling. |
| **MicroEJ (VEE / EDC / MicroAI)** *(research assessment)* | **Low/Medium compatibility without abstraction** *(resource-constrained MCU runtimes target EDC-1.x core subsets)* | `java.util.concurrent.CompletableFuture`, `ExecutionException`, `TimeoutException`, `java.util.Optional`, and `java.util.function.*` are not part of standard minimal EDC profiles unless supplied by extra MicroEJ compatibility libraries/SDK packs; `CyphalMessageNode` maps/lambdas and defensive byte-array copying also exceed ultra-small (<256 KB RAM) MCU budgets. |

---

## 4. APIs That May Need Abstraction for Constrained Embedded Targets

1. **`CompletableFuture` in `ServiceCall` / `CyphalMessageNode`:** Cyphal-J only uses synchronous `.complete()`, `.completeExceptionally()`, `.isDone()`, `.cancel()`, and `.get()`. Replacing or shielding `CompletableFuture` behind a small internal `Future` / state object or callback API (`onComplete`) removes `ForkJoinPool`/`CompletableFuture` class-library weight on EDC-like targets.
2. **`Optional<CanFrame>` in `CanDriver.poll()`:** Returning `null` (or a caller-supplied `CanFrame` / mutable receive holder) avoids `Optional` wrapper allocation per poll on hot loops.
3. **`Arrays.copyOf` & `ByteArrayOutputStream` hot-path allocations:** `CanFrame`, `CyphalMessage`, `ServiceRequest`, `ServiceResponse`, and `CanTransferCodec.decode` allocate fresh `byte[]` copies on every frame/transfer for immutability safety; embedded zero-allocation profiles would benefit from optional slice/buffer-reuse APIs (`read(byte[], offset, len)`).

---

## 5. Driver Architecture & Memory/Threading Requirements

- **Driver boundary (`CanDriver`):** Current `CanSendResult` exposes `{SENT, DRIVER_CLOSED, UNSUPPORTED_FRAME}`. Real physical controllers/buses (`ADR-012`) will likely need explicit non-blocking backpressure/error states (`TX_QUEUE_FULL`, `BUS_OFF`, `IO_ERROR`) and hardware timestamp propagation via `CanFrame.getTimestampNanos()`.
- **Native integration:** JNI (Embedded Linux SocketCAN) and MicroEJ SNI (C driver HAL) fit naturally under `CanDriver` because `CyphalMessageNode` serializes `send(...)` under `transmitLock` and `poll()` under `pollLock`.
- **Memory & Threading:** Single-thread polling loops with pre-sized `CyphalMessageNodeLimits` minimize synchronization overhead; avoid calling `ServiceCall.getResponse().get()` from the polling thread itself, as `CyphalMessageNode` spawns zero worker threads.

---

## 6. Recommended Future Validation Targets

1. **Near-term realistic target:** Embedded Linux ARM32/ARM64 board running BellSoft Liberica Embedded (MinimalVM, Java 8/17) with a JNI SocketCAN `CanDriver` + physical CAN/CAN-FD transceiver (`Step 3.10` / `Gate D`).
2. **Real-time target:** JamaicaVM on Embedded Linux / RTOS to characterize GC pause tails and `poll()` WCET under deterministic CAN loads.
3. **Constrained MCU exploratory target:** MicroEJ VEE SDK check to verify exact EDC library availability (`Optional`, `CompletableFuture`, `Function`) before deciding whether an internal abstraction is worthwhile.
