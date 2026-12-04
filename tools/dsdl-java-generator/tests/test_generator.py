"""Verification tests for the Cyphal-J build-time DSDL Java generator."""

from __future__ import annotations

import json
import math
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

GEN_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = GEN_DIR.parent.parent
DSDL_ROOT = GEN_DIR / "dsdl"
sys.path.insert(0, str(GEN_DIR))

import pydsdl  # noqa: E402
from generate import generate, load_types  # noqa: E402


def _read_all_types() -> dict[str, pydsdl.CompositeType]:
    result: dict[str, pydsdl.CompositeType] = {}
    ns_dirs = sorted(p for p in DSDL_ROOT.iterdir() if p.is_dir())
    for ns_dir in ns_dirs:
        peer_lookups = [str(p) for p in ns_dirs if p != ns_dir]
        for item in pydsdl.read_namespace(ns_dir, lookup_directories=peer_lookups):
            if isinstance(item, pydsdl.ServiceType):
                result[f"{item.short_name}Request"] = item.request_type
                result[f"{item.short_name}Response"] = item.response_type
            else:
                result[item.short_name] = item
    return result


class DsdlGeneratorTests(unittest.TestCase):
    def test_expanded_pydsdl_vectors_match(self) -> None:
        vectors = json.loads((GEN_DIR / "reference-vectors.json").read_text(encoding="utf-8"))
        types = _read_all_types()
        for name, vec in vectors.items():
            raw = bytes.fromhex(vec["hex"])
            self.assertEqual(pydsdl.serialize(types[name], vec["values"]), raw, name)
            self.assertEqual(pydsdl.deserialize(types[name], raw), vec["values"], name)

    def test_deterministic_regeneration(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            out1 = tmp / "run1"
            out2 = tmp / "run2"
            f1 = generate(DSDL_ROOT, out1)
            f2 = generate(DSDL_ROOT, out2)
            self.assertEqual([p.relative_to(out1) for p in f1], [p.relative_to(out2) for p in f2])
            for a, b in zip(f1, f2):
                self.assertEqual(a.read_bytes(), b.read_bytes())

    def test_compiles_with_java8_and_executes_against_dsdl_bit_codec(self) -> None:
        javac = shutil.which("javac")
        java = shutil.which("java")
        self.assertIsNotNone(javac)
        self.assertIsNotNone(java)

        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            gen_out = tmp / "gen"
            cls_out = tmp / "cls"
            cls_out.mkdir()
            generated = generate(DSDL_ROOT, gen_out)
            codec_src = REPO_ROOT / "src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java"
            verify_src = GEN_DIR / "tests/java/GeneratorVerification.java"

            comp = subprocess.run(
                [javac, "--release", "8", "-d", str(cls_out), str(codec_src), *(str(p) for p in generated), str(verify_src)],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(comp.returncode, 0, comp.stdout + comp.stderr)

            for cf in cls_out.rglob("*.class"):
                magic, _minor, major = struct.unpack(">IHH", cf.read_bytes()[:8])
                self.assertEqual(magic, 0xCAFEBABE)
                self.assertEqual(major, 52, f"Expected Java 8 class version 52 in {cf}")

            run = subprocess.run([java, "-cp", str(cls_out), "gen.GeneratorVerification"], check=False, capture_output=True, text=True)
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            self.assertIn("Generator Java verification passed.", run.stdout)

    def test_rejects_mangled_collisions_and_union_padding(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "bad"
            ns.mkdir()
            (ns / "Collide.1.0.dsdl").write_text("@sealed\nuint8 class\nuint8 class_\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types([Path(td)])

        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "bad"
            ns.mkdir()
            (ns / "UnionPad.1.0.dsdl").write_text("@union\n@sealed\nvoid4\nuint4 a\n", encoding="utf-8")
            with self.assertRaises((ValueError, pydsdl.InvalidDefinitionError)):
                load_types([Path(td)])


if __name__ == "__main__":
    unittest.main()
