"""Regression tests and quantified allocation measurements for Fix 8 zero-slice DSDL ser/deser."""

from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

GEN_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = GEN_DIR.parent.parent
sys.path.insert(0, str(GEN_DIR))

from generate import generate  # noqa: E402


class DsdlZeroSliceAllocationTests(unittest.TestCase):
    def test_zero_copy_of_range_and_delimited_truncation_and_allocation_budget(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            dsdl_root = root / "dsdl" / "perf"
            dsdl_root.mkdir(parents=True)

            (dsdl_root / "Item.1.0.dsdl").write_text(
                "uint16 id\n"
                "uint32 value\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (dsdl_root / "DelimItem.1.0.dsdl").write_text(
                "uint16 id\n"
                "uint32 value\n"
                "@extent 128\n",
                encoding="utf-8",
            )
            (dsdl_root / "Batch.1.0.dsdl").write_text(
                "Item.1.0[<=64] sealed_items\n"
                "DelimItem.1.0[<=64] delim_items\n"
                "uint16 tail_marker\n"
                "@sealed\n",
                encoding="utf-8",
            )

            gen_out = root / "gen"
            cls_out = root / "cls"
            cls_out.mkdir()
            generated = generate([root / "dsdl"], gen_out)

            # Confirm generated composite ser/deser uses offset/length without Arrays.copyOfRange.
            batch_src = (gen_out / "perf" / "Batch.java").read_text(encoding="utf-8")
            deser_section = batch_src.split("public static Batch deserialize(", 1)[1]
            self.assertNotIn("Arrays.copyOfRange", deser_section)
            ser_section = batch_src.split("public int serializeTo(", 1)[1].split("public static Batch deserialize(", 1)[0]
            self.assertNotIn(".serialize()", ser_section)

            harness = root / "AllocBench.java"
            harness.write_text(
                """package perf;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.ByteBuffer;

public final class AllocBench {
    private static long allocBytes(Runnable work, int iters) {
        for (int i = 0; i < 200; i++) work.run();
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < iters; i++) work.run();
        long after = bean.getThreadAllocatedBytes(tid);
        return Math.max(0L, after - before) / iters;
    }

    public static void main(String[] args) {
        Item[] items = new Item[64];
        DelimItem[] ditems = new DelimItem[64];
        for (int i = 0; i < 64; i++) {
            items[i] = new Item(i, i * 100L);
            ditems[i] = new DelimItem(i + 1000L, i * 200L);
        }
        Batch batch = new Batch(items, ditems, 0xABCDL);
        final byte[] wire = batch.serialize();

        // Check delimited child boundary isolation: truncated delim length=2 must zero-extend Item.value to 0,
        // without bleeding into subsequent outer tail_marker (0x1234).
        byte[] truncWire = new byte[1 + 4 + 2 + 2];
        truncWire[0] = 0; // sealed_items len=0 (Wait: 1 byte length? Let's encode Batch(0 sealed, 1 delim with len=2, marker=0x1234))
        Batch oneDelim = new Batch(new Item[0], new DelimItem[] {new DelimItem(0x55AA, 0xDEADBEEFL)}, 0x1234L);
        byte[] raw = oneDelim.serialize();
        // raw layout: sealed len (1B:0), delim len (1B:1), delim hdr (4B:6 -> overwrite to 2), 6B payload -> zero-trunc + marker
        // Build exact buffer with delimiter=2 for the 1 delim element followed immediately by tail_marker=0x1234.
        byte[] isolated = new byte[] {
                0, // sealed_items.length = 0
                1, // delim_items.length = 1
                2, 0, 0, 0, // delimited header = 2 bytes (Item.id only; Item.value omitted)
                0x34, 0x12, // Item.id = 0x1234
                0x78, 0x56  // outer tail_marker = 0x5678
        };
        Batch decIso = Batch.deserialize(isolated);
        if (decIso.delim_items().length != 1 || decIso.delim_items()[0].id != 0x1234L
                || decIso.delim_items()[0].value != 0L || decIso.tail_marker != 0x5678L) {
            throw new AssertionError("Delimited boundary isolation failed!");
        }

        final byte[] destBuf = new byte[batch.serializedSize()];
        final Object[] sink = new Object[1];
        long serAllocPerOp = allocBytes(() -> {
            batch.serializeTo(destBuf, 0);
        }, 1000);
        long deserAllocPerOp = allocBytes(() -> {
            sink[0] = Batch.deserialize(wire);
        }, 1000);
        System.out.println("ZERO_SLICE_OK wireBytes=" + wire.length
                + " serAllocBytesPerOp=" + serAllocPerOp
                + " deserAllocBytesPerOp=" + deserAllocPerOp);
        if (serAllocPerOp > 256) {
            throw new AssertionError("Expected <=256 B/op during serializeTo into preallocated buffer, got " + serAllocPerOp);
        }
    }
}
""",
                encoding="utf-8",
            )
            javac = shutil.which("javac")
            java = shutil.which("java")
            codec = REPO_ROOT / "src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java"
            subprocess.run(
                [javac, "--release", "8", "-d", str(cls_out), str(codec), *(str(p) for p in generated), str(harness)],
                check=True,
            )
            res = subprocess.run([java, "-cp", str(cls_out), "perf.AllocBench"], check=True, capture_output=True, text=True)
            self.assertIn("ZERO_SLICE_OK", res.stdout)
            print("\n[FIX8_ALLOC] " + res.stdout.strip())


if __name__ == "__main__":
    unittest.main()
