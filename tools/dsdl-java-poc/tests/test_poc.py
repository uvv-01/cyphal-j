"""F1/F2 generator and serialization checks. Author: Yuvraj Singh."""

from __future__ import annotations

import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import pydsdl

POC_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(POC_DIR))

from generate import DEFAULT_DSDL, describe_type, generate, load_types  # noqa: E402


def vectors() -> dict:
    return json.loads((POC_DIR / "reference-vectors.json").read_text(encoding="utf-8"))


def parsed_types() -> dict[str, pydsdl.CompositeType]:
    return {item.short_name: item for item in pydsdl.read_namespace(DEFAULT_DSDL)}


class GeneratorPocTests(unittest.TestCase):
    def test_f1_f2_vectors_match_pydsdl_reference(self) -> None:
        cases = vectors()
        types = parsed_types()
        self.assertEqual(set(types), set(cases))
        for name, case in cases.items():
            dsdl_type = types[name]
            expected = bytes.fromhex(case["hex"])
            self.assertEqual(pydsdl.serialize(dsdl_type, case["values"]), expected)
            self.assertEqual(pydsdl.deserialize(dsdl_type, expected), case["values"])

    def test_generator_is_reproducible_and_matches_checked_in_sources(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            tmp_path = Path(temporary)
            first = tmp_path / "first"
            second = tmp_path / "second"
            first_files = generate(DEFAULT_DSDL, first)
            second_files = generate(DEFAULT_DSDL, second)
            self.assertEqual(
                [p.relative_to(first) for p in first_files],
                [p.relative_to(second) for p in second_files],
            )
            for first_file, second_file in zip(first_files, second_files):
                self.assertEqual(first_file.read_bytes(), second_file.read_bytes())
                checked_in = POC_DIR / "generated" / "java" / first_file.relative_to(first)
                self.assertEqual(first_file.read_bytes(), checked_in.read_bytes())

    def test_generated_java_compiles_and_passes_independent_vectors(self) -> None:
        javac = shutil.which("javac")
        java = shutil.which("java")
        self.assertIsNotNone(javac, "javac is required for this proof of concept")
        self.assertIsNotNone(java, "java is required for this proof of concept")

        with tempfile.TemporaryDirectory() as temporary:
            tmp_path = Path(temporary)
            generated = generate(DEFAULT_DSDL, tmp_path / "generated")
            classes = tmp_path / "classes"
            classes.mkdir()
            command = [
                javac,
                "--release",
                "17",
                "-d",
                str(classes),
                str(POC_DIR / "src/main/java/poc/BitCodec.java"),
                *(str(path) for path in generated),
                str(POC_DIR / "tests/java/PocVerification.java"),
            ]
            compiled = subprocess.run(command, check=False, capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)

            executed = subprocess.run(
                [java, "-cp", str(classes), "poc.PocVerification"],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(executed.returncode, 0, executed.stdout + executed.stderr)
            self.assertIn("Java PoC verification passed.", executed.stdout)

    def test_supported_type_mapping_is_explicit(self) -> None:
        types = load_types(DEFAULT_DSDL)
        self.assertEqual({item.type_name for item in types}, {"FixedPrimitives", "NonAligned"})
        self.assertTrue(all(all(field.bit_length <= 32 for field in item.fields) for item in types))


if __name__ == "__main__":
    unittest.main()
