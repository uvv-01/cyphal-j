"""F1/F2/F3 generator and serialization checks. Author: Yuvraj Singh."""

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
        types = {item.type_name: item for item in load_types(DEFAULT_DSDL)}
        self.assertEqual(set(types), {"FixedPrimitives", "NonAligned", "FixedArrays"})
        self.assertTrue(all(all(field.bit_length <= 32 for field in item.fields) for item in types.values()))
        fixed_arrays = types["FixedArrays"]
        self.assertEqual(fixed_arrays.serialized_size, 24)
        self.assertEqual(
            [(field.name, field.array_length, field.bit_length, field.signed) for field in fixed_arrays.fields],
            [
                ("bits", 5, 1, False),
                ("small_unsigned", 3, 3, False),
                ("small_signed", 3, 5, True),
                ("crossing_unsigned", 2, 12, False),
                ("signed_words", 2, 16, True),
                ("wide_unsigned", 2, 32, False),
                ("single_signed_32", 1, 32, True),
                ("trailing", None, 8, False),
            ],
        )

    def test_f3_boundary_vectors_match_pydsdl_reference(self) -> None:
        fixed_arrays = parsed_types()["FixedArrays"]
        boundary_cases = [
            (
                {
                    "bits": [0, 0, 0, 0, 0],
                    "small_unsigned": [0, 0, 0],
                    "small_signed": [0, 0, 0],
                    "crossing_unsigned": [0, 0],
                    "signed_words": [0, 0],
                    "wide_unsigned": [0, 0],
                    "single_signed_32": [0],
                    "trailing": 0,
                },
                "000000000000000000000000000000000000000000000000",
            ),
            (
                {
                    "bits": [1, 1, 1, 1, 1],
                    "small_unsigned": [7, 7, 7],
                    "small_signed": [15, 15, 15],
                    "crossing_unsigned": [4095, 4095],
                    "signed_words": [32767, 32767],
                    "wide_unsigned": [4294967295, 4294967295],
                    "single_signed_32": [2147483647],
                    "trailing": 255,
                },
                "ffff7befffffffffefffefffffffffffffffffffffffef1f",
            ),
            (
                {
                    "bits": [0, 0, 0, 0, 0],
                    "small_unsigned": [0, 0, 0],
                    "small_signed": [-16, -16, -16],
                    "crossing_unsigned": [0, 0],
                    "signed_words": [-32768, -32768],
                    "wide_unsigned": [0, 0],
                    "single_signed_32": [-2147483648],
                    "trailing": 0,
                },
                "000084100000000010001000000000000000000000001000",
            ),
        ]
        for values, expected_hex in boundary_cases:
            expected = bytes.fromhex(expected_hex)
            self.assertEqual(pydsdl.serialize(fixed_arrays, values), expected)
            self.assertEqual(pydsdl.deserialize(fixed_arrays, expected), values)

    def test_unsupported_array_and_dsdl_constructs_are_rejected(self) -> None:
        invalid_definitions = {
            "var_array": "@sealed\nuint8[<=4] items\n",
            "bool_array": "@sealed\nbool[4] flags\n",
            "float_array": "@sealed\nfloat32[2] values\n",
            "uint64_array": "@sealed\nuint64[2] wide\n",
            "int64_array": "@sealed\nint64[2] wide_signed\n",
            "void_padding": "@sealed\nvoid4\nuint4 value\n",
            "union_type": "@union\n@sealed\nuint8 a\nint8 b\n",
            "delimited_type": "uint8[2] items\n@extent 64\n",
            "reserved_field_name": "@sealed\nuint8[2] class\n",
            "method_collision": "@sealed\nuint8[2] serialize\n",
        }
        for label, content in invalid_definitions.items():
            with self.subTest(case=label), tempfile.TemporaryDirectory() as temporary:
                ns_dir = Path(temporary) / "bad"
                ns_dir.mkdir()
                (ns_dir / "Sample.1.0.dsdl").write_text(content, encoding="utf-8")
                with self.assertRaises(ValueError):
                    load_types(ns_dir)

        with self.subTest(case="nested_composite_array"), tempfile.TemporaryDirectory() as temporary:
            ns_dir = Path(temporary) / "bad"
            ns_dir.mkdir()
            (ns_dir / "Child.1.0.dsdl").write_text("@sealed\nuint8 x\n", encoding="utf-8")
            (ns_dir / "Parent.1.0.dsdl").write_text("@sealed\nChild.1.0[2] items\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types(ns_dir)

        with self.subTest(case="service_type"), tempfile.TemporaryDirectory() as temporary:
            ns_dir = Path(temporary) / "bad"
            ns_dir.mkdir()
            (ns_dir / "Ping.1.0.dsdl").write_text("@sealed\nuint8 x\n---\n@sealed\nuint8 y\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types(ns_dir)


if __name__ == "__main__":
    unittest.main()
