package io.github.cyphalj.bench;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;
import telemetry.TelemetryBatch;
import telemetry.TelemetrySample;

/**
 * Generated-DSDL JMH benchmarks compiled under {@code -Pdsdl-codegen}.
 * Measures generated {@code serialize()}, zero-alloc {@code serializeTo()},
 * and {@code deserialize()} for fixed-size structs and variable delimited arrays.
 */
@State(Scope.Thread)
public class CyphalDsdlJmhBenchmark {
    private TelemetrySample sample;
    private TelemetryBatch batch;
    private byte[] scratchSample;
    private byte[] scratchBatch;
    private byte[] encodedSample;
    private byte[] encodedBatch;

    @Setup(Level.Trial)
    public void setup() {
        sample = new TelemetrySample(42L, 23.5f, 3300L, true);
        TelemetrySample s1 = new TelemetrySample(1L, -10.5f, -125L, false);
        TelemetrySample s2 = new TelemetrySample(2L, 0.25f, 3300L, true);
        TelemetrySample s3 = new TelemetrySample(3L, 45.75f, 5000L, true);
        TelemetrySample s4 = new TelemetrySample(4L, 12.125f, 1200L, false);
        batch = new TelemetryBatch(0x11223344L, new TelemetrySample[] {s1, s2, s3, s4}, true);

        scratchSample = new byte[TelemetrySample.SERIALIZED_SIZE];
        scratchBatch = new byte[TelemetryBatch.MAX_SERIALIZED_SIZE];
        encodedSample = sample.serialize();
        encodedBatch = batch.serialize();
    }

    @Benchmark
    public void dsdlSampleSerializeAllocating(Blackhole bh) {
        bh.consume(sample.serialize());
    }

    @Benchmark
    public int dsdlSampleSerializeToScratch() {
        return sample.serializeTo(scratchSample, 0);
    }

    @Benchmark
    public void dsdlSampleDeserialize(Blackhole bh) {
        bh.consume(TelemetrySample.deserialize(encodedSample));
    }

    @Benchmark
    public void dsdlBatchSerializeAllocating(Blackhole bh) {
        bh.consume(batch.serialize());
    }

    @Benchmark
    public int dsdlBatchSerializeToScratch() {
        return batch.serializeTo(scratchBatch, 0);
    }

    @Benchmark
    public void dsdlBatchDeserialize(Blackhole bh) {
        bh.consume(TelemetryBatch.deserialize(encodedBatch));
    }
}
