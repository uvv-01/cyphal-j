"""Regression tests for DSDL Java identifier, keyword, parameter, and local variable collisions."""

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


class DsdlFieldCollisionTests(unittest.TestCase):
    def test_parameter_local_and_keyword_field_names_compile_and_roundtrip_java8(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            dsdl = root / "dsdl" / "coll"
            dsdl.mkdir(parents=True)

            (dsdl / "Inner.1.0.dsdl").write_text(
                "uint8 value\n"
                "uint8 result\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (dsdl / "AllCollisions.1.0.dsdl").write_text(
                "uint8 source\n"
                "uint16 bitOffset\n"
                "uint32 destination\n"
                "int16 offset\n"
                "uint8 length\n"
                "uint8 value\n"
                "uint16 result\n"
                "uint8[<=4] buffer\n"
                "uint8 class\n"
                "uint8 switch\n"
                "uint8 default\n"
                "uint8 _cj_source\n"
                "Inner.1.0 inner\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (dsdl / "UnionCollisions.1.0.dsdl").write_text(
                "@union\n"
                "uint8 source\n"
                "uint8[<=4] buffer\n"
                "uint16 bitOffset\n"
                "uint8 destination\n"
                "uint8 class\n"
                "@sealed\n",
                encoding="utf-8",
            )

            gen_out = root / "gen"
            cls_out = root / "cls"
            cls_out.mkdir()
            generated = generate([root / "dsdl"], gen_out)

            verify_java = root / "VerifyCollisions.java"
            verify_java.write_text(
                """package coll;

import java.util.Arrays;

public final class VerifyCollisions {
    public static void main(String[] args) {
        AllCollisions msg = new AllCollisions(
                1L, 2L, 3L, -4L, 5L, 6L, 7L,
                new long[] {8L, 9L}, 10L, 11L, 12L, 13L,
                new Inner(14L, 15L));
        AllCollisions dec = AllCollisions.deserialize(msg.serialize());
        if (dec.source != 1L || dec.bitOffset != 2L || dec.destination != 3L
                || dec.offset != -4L || dec.length != 5L || dec.value != 6L
                || dec.result != 7L || !Arrays.equals(dec.buffer(), new long[] {8L, 9L})
                || dec.class_ != 10L || dec.switch_ != 11L || dec.default_ != 12L
                || dec._cj_source_ != 13L || dec.inner.value != 14L || dec.inner.result != 15L) {
            throw new AssertionError("AllCollisions round-trip mismatch");
        }
        UnionCollisions u1 = UnionCollisions.ofBuffer(new long[] {1L, 2L, 3L});
        UnionCollisions u1Dec = UnionCollisions.deserialize(u1.serialize());
        if (!u1Dec.isBuffer() || !Arrays.equals(u1Dec.buffer(), new long[] {1L, 2L, 3L})) {
            throw new AssertionError("Union buffer round-trip mismatch");
        }
        UnionCollisions u2 = UnionCollisions.ofClass_(99L);
        UnionCollisions u2Dec = UnionCollisions.deserialize(u2.serialize());
        if (!u2Dec.isClass_() || u2Dec.class_() != 99L) {
            throw new AssertionError("Union keyword round-trip mismatch");
        }
        System.out.println("COLLISIONS_OK");
    }
}
""",
                encoding="utf-8",
            )

            javac = shutil.which("javac")
            java = shutil.which("java")
            codec = REPO_ROOT / "src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java"
            subprocess.run(
                [javac, "--release", "8", "-d", str(cls_out), str(codec), *(str(p) for p in generated), str(verify_java)],
                check=True,
            )
            res = subprocess.run(
                [java, "-cp", str(cls_out), "coll.VerifyCollisions"],
                check=True,
                capture_output=True,
                text=True,
            )
            self.assertIn("COLLISIONS_OK", res.stdout)


if __name__ == "__main__":
    unittest.main()
