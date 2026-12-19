"""Cross-tool PyDSDL parity verification for packed int7[3] and Java 8 parity suite."""

from __future__ import annotations

import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

GEN_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = GEN_DIR.parent.parent
sys.path.insert(0, str(GEN_DIR))

import pydsdl  # noqa: E402
from generate import generate  # noqa: E402


JAVA_DRIVER = """
import telemetry.Int7PackTest;
import java.util.Arrays;

public class VerifyInt7Pack {
    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte v : b) sb.append(String.format("%02X", v & 0xFF));
        return sb.toString();
    }
    public static void main(String[] args) {
        Int7PackTest msg = new Int7PackTest(new long[] {-64L, 0L, 63L}, true);
        byte[] ser = msg.serialize();
        Int7PackTest dec = Int7PackTest.deserialize(ser);
        if (!Arrays.equals(new long[] {-64L, 0L, 63L}, dec.packed()) || !dec.tail_flag) {
            throw new AssertionError("Roundtrip mismatch");
        }
        System.out.println("HEX=" + toHex(ser));
    }
}
"""


class PydsdlParityAuditTests(unittest.TestCase):
    def test_bit_packed_int7_array_matches_pydsdl_and_java8(self) -> None:
        javac = shutil.which("javac")
        java = shutil.which("java")
        self.assertIsNotNone(javac)
        self.assertIsNotNone(java)

        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            ns = tmp / "telemetry"
            ns.mkdir(parents=True)
            (ns / "Int7PackTest.1.0.dsdl").write_text(
                "int7[3] packed\nbool tail_flag\n@sealed\n",
                encoding="utf-8",
            )
            types = pydsdl.read_namespace(ns, [])
            self.assertEqual(len(types), 1)
            expected = pydsdl.serialize(types[0], {"packed": [-64, 0, 63], "tail_flag": True})

            gen_out = tmp / "gen"
            cls_out = tmp / "cls"
            cls_out.mkdir()
            generated = generate(ns.parent, gen_out)
            codec_src = REPO_ROOT / "src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java"
            driver = tmp / "VerifyInt7Pack.java"
            driver.write_text(JAVA_DRIVER, encoding="utf-8")

            comp = subprocess.run(
                [javac, "--release", "8", "-d", str(cls_out), str(codec_src), *(str(p) for p in generated), str(driver)],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(comp.returncode, 0, comp.stdout + comp.stderr)
            for cf in cls_out.rglob("*.class"):
                magic, _minor, major = struct.unpack(">IHH", cf.read_bytes()[:8])
                self.assertEqual(magic, 0xCAFEBABE)
                self.assertEqual(major, 52)

            run = subprocess.run(
                [java, "-cp", str(cls_out), "VerifyInt7Pack"],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            self.assertEqual(run.stdout.strip(), f"HEX={expected.hex().upper()}")


if __name__ == "__main__":
    unittest.main()

