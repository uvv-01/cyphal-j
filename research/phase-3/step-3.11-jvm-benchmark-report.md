# Step 3.11 â€” JVM Microbenchmark and Allocation Profile (VirtualBox VM Baseline)

## 1. Scope & Non-Claims

> [!IMPORTANT]
> These measurements were captured exclusively inside the Ubuntu 24.04 x86_64 VirtualBox VM on OpenJDK 17 HotSpot (`InMemoryCanBus`).
> They **do not** represent Worst-Case Execution Time (WCET), hard real-time jitter bounds, SocketCAN kernel latency, or performance on embedded ARM Linux, MicroEJ, or JamaicaVM targets.

## 2. Environment & Benchmark Configuration

- **Host CPU / Guest VM:** 4 vCPUs on `13th Gen Intel(R) Core(TM) i5-13420H` (`x86_64`)
- **Guest OS & Kernel:** Ubuntu 24.04 (`Linux cyphal-j-ubuntu 7.0.0-44-generic`)
- **JDK:** OpenJDK `17.0.21.1` (`build 17.0.21.1+2-1-24.04.1-Ubuntu`, 64-Bit Server VM)
- **JVM Options:** `-Xms256m -Xmx256m -XX:+UseG1GC`
- **JMH Version:** `1.37` (`<scope>test</scope>`; `jdeps` on production artifact confirms `java.base` only)
- **Throughput + GC Pass:** `-bm thrpt -tu s -f 1 -wi 2 -i 4 -w 1s -r 1s -prof gc`
- **Latency Percentile Pass:** `-bm sample -tu us -f 1 -wi 2 -i 3 -w 1s -r 1s`
- **Benchmark Source:** [`CyphalJmhBenchmark.java`](../../src/test/java/io/github/cyphalj/bench/CyphalJmhBenchmark.java)
- **Raw Output Log:** [`jmh-vm-results.txt`](benchmarks/jmh-vm-results.txt)

## 3. JMH Results Summary

### 3.1 Throughput and Normalized Heap Allocation (`-prof gc`)

| Benchmark | Throughput (ops/s) | Â± Error (99.9%) | Alloc Rate (MB/s) | Normalized Alloc (B/op) | GC Count | GC Time (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `dsdlBitCodecRoundTrip` | 270,899.96 | 338,369.46 | 0.006 | 0.022 | ~0 | 0 |
| `canTransferCodecSingleFrame7B` | 2,823,687.28 | 5,085,152.57 | 706.938 | 264.002 | 18 | 384 |
| `canTransferCodecMultiFrame64B` | 209,024.25 | 230,134.28 | 385.697 | 1,944.024 | 14 | 300 |
| `nodePubSubSingleFrame7B` | 186,665.00 | 665,133.35 | 211.227 | 1,192.039 | 7 | 82 |
| `nodePubSubMultiFrame32B` | 77,099.06 | 255,378.29 | 243.964 | 3,355.883 | 11 | 240 |
| `nodeServiceRoundTrip` | 71,358.72 | 413,189.45 | 148.893 | 2,226.062 | 4 | 75 |

### 3.2 Sample Latency Distribution (microseconds/op)

| Benchmark | Samples (`N`) | Mean (us) | p50 (us) | p95 (us) | p99 (us) | Max `p100` (us) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `dsdlBitCodecRoundTrip` | 100,268 | 3.709 | 1.726 | 1.998 | 2.852 | 6,987.776 |
| `canTransferCodecSingleFrame7B` | 92,217 | 1.413 | 0.244 | 0.300 | 0.529 | 8,028.160 |
| `canTransferCodecMultiFrame64B` | 77,144 | 13.097 | 4.576 | 14.812 | 74.182 | 39,387.136 |
| `nodePubSubSingleFrame7B` | 78,678 | 5.554 | 2.556 | 2.744 | 14.656 | 34,996.224 |
| `nodePubSubMultiFrame32B` | 65,207 | 24.422 | 9.920 | 40.448 | 185.088 | 31,555.584 |
| `nodeServiceRoundTrip` | 82,220 | 16.294 | 4.568 | 5.064 | 114.479 | 19,136.512 |

*(Note: Full per-iteration JMH statistics including means for every case are retained verbatim in [`jmh-vm-results.txt`](benchmarks/jmh-vm-results.txt).)*

### 3.3 Sustained 100,000-Transfer Heap Retention Check

Executed `--heap-check 100000` (100,000 32-byte multi-frame pub/sub transfers interleaved with 25,000 service round-trips after 5,000 warmup transfers):

- `beforeGcBytes = 1,829,584`
- `midUsedBytes = 82,636,432`
- `afterGcBytes = 1,367,376`
- `retainedDeltaBytes = -462,208`
- `pending = 0`

## 4. Observations Relevant to Phase 4 Embedded Evaluation

1. `DsdlBitCodec` primitive round-trips allocate ~0 B/op when reusing caller-owned byte arrays, keeping steady-state serialization virtually zero-allocation.
2. Transport frame segmentation/reassembly and defensive copies inside `CanFrame`, `CanTransferCodec`, and `CyphalMessageNode` allocate ~264 B/op (single-frame codec) up to ~3,356 B/op (multi-frame 32B node pub/sub). Under G1GC on this VM, young-generation GC pauses and hypervisor preemption push `p100` tail latencies into the 7â€“39 ms range even though `p50` remains sub-10 us.
3. No long-lived session or pending-request heap growth was observed across 100,000 sustained transfers (`retainedDeltaBytes = -462,208`, `pending = 0`).
4. Any real-time embedded target (or RTSJ / JamaicaVM / MicroEJ runtime evaluation in Step 3.10 / Phase 4) should benchmark directly on target hardware and evaluate pooled frame buffers only if measured target GC pause or allocation budgets require it.
