"""F1/F2/F3/F4 generator and serialization checks. Author: Yuvraj Singh."""

from __future__ import annotations

import json
import shutil
import struct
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
    expanded: dict[str, pydsdl.CompositeType] = {}
    for item in pydsdl.read_namespace(DEFAULT_DSDL):
        if isinstance(item, pydsdl.ServiceType):
            expanded[f"{item.short_name}Request"] = item.request_type
            expanded[f"{item.short_name}Response"] = item.response_type
        else:
            expanded[item.short_name] = item
    return expanded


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
                "8",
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
            for class_file in classes.rglob("*.class"):
                magic, _minor, major = struct.unpack(">IHH", class_file.read_bytes()[:8])
                self.assertEqual(magic, 0xCAFEBABE)
                self.assertEqual(major, 52, f"Expected Java 8 class version 52 in {class_file}")

    def test_f9_boolean_vectors_match_pydsdl_reference(self) -> None:
        all_types = parsed_types()
        bool_type = all_types["BooleanTypes"]
        vectors_f9 = [
            (
                "db062a",
                {"flag": True, "prefix": 5, "fixed_flags": [True, False, True, True, False], "var_flags": [True, False, True], "suffix": 2},
            ),
            (
                "000000",
                {"flag": False, "prefix": 0, "fixed_flags": [False] * 5, "var_flags": [], "suffix": 0},
            ),
            (
                "ff0dfe01",
                {"flag": True, "prefix": 7, "fixed_flags": [True] * 5, "var_flags": [True] * 6, "suffix": 3},
            ),
            (
                "a6092c",
                {"flag": False, "prefix": 3, "fixed_flags": [False, True, False, True, True], "var_flags": [False, True, True, False], "suffix": 1},
            ),
        ]
        for hex_str, expected_vals in vectors_f9:
            raw = bytes.fromhex(hex_str)
            self.assertEqual(pydsdl.serialize(bool_type, expected_vals), raw)
            self.assertEqual(pydsdl.deserialize(bool_type, raw), expected_vals)
        self.assertEqual(
            pydsdl.deserialize(bool_type, b""),
            {"flag": False, "prefix": 0, "fixed_flags": [False] * 5, "var_flags": [], "suffix": 0},
        )
        with self.assertRaises(pydsdl.SerDesError):
            pydsdl.deserialize(bool_type, bytes.fromhex("5b0e00"))

        # Verify bool fields also generate and compile cleanly with --release 8 inside unions and services.
        with tempfile.TemporaryDirectory() as temporary:
            tmp_path = Path(temporary)
            ns_dir = tmp_path / "poc"
            ns_dir.mkdir()
            (ns_dir / "BoolUnion.1.0.dsdl").write_text(
                "@union\n@sealed\nbool single\nbool[3] pair_plus\nbool[<=4] flags\n",
                encoding="utf-8",
            )
            (ns_dir / "BoolSvc.1.0.dsdl").write_text(
                "@sealed\nbool enable\nbool[<=2] mask\n---\nbool ok\nbool[2] status_bits\n@extent 64\n",
                encoding="utf-8",
            )
            generated = generate(ns_dir, tmp_path / "gen")
            classes = tmp_path / "cls"
            classes.mkdir()
            javac = shutil.which("javac")
            self.assertIsNotNone(javac)
            compiled = subprocess.run(
                [javac, "--release", "8", "-d", str(classes), str(POC_DIR / "src/main/java/poc/BitCodec.java"), *(str(p) for p in generated)],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)

    def test_supported_type_mapping_is_explicit(self) -> None:
        types = {item.type_name: item for item in load_types(DEFAULT_DSDL)}
        self.assertEqual(
            set(types),
            {
                "FixedPrimitives",
                "NonAligned",
                "FixedArrays",
                "VariableArrays",
                "NestedLeaf",
                "NestedComposite",
                "TaggedUnion",
                "DelimitedPayload",
                "DelimitedHolder",
                "ServiceEchoRequest",
                "ServiceEchoResponse",
                "BooleanTypes",
            },
        )
        self.assertTrue(
            all(
                all(field.bit_length is None or field.bit_length <= 32 for field in item.fields)
                for item in types.values()
            )
        )
        service_req = types["ServiceEchoRequest"]
        service_res = types["ServiceEchoResponse"]
        self.assertFalse(service_req.is_delimited)
        self.assertEqual((service_req.min_serialized_size, service_req.max_serialized_size), (5, 8))
        self.assertTrue(service_res.is_delimited)
        self.assertEqual(service_res.extent_bytes, 24)
        self.assertEqual((service_res.min_serialized_size, service_res.max_serialized_size), (5, 9))
        delimited_payload = types["DelimitedPayload"]
        self.assertTrue(delimited_payload.is_delimited)
        self.assertEqual(delimited_payload.extent_bytes, 16)
        self.assertEqual(delimited_payload.min_serialized_size, 2)
        self.assertEqual(delimited_payload.max_serialized_size, 6)
        delimited_holder = types["DelimitedHolder"]
        self.assertFalse(delimited_holder.is_delimited)
        self.assertEqual(delimited_holder.min_serialized_size, 6)
        self.assertEqual(delimited_holder.max_serialized_size, 22)
        tagged_union = types["TaggedUnion"]
        self.assertTrue(tagged_union.is_union)
        self.assertEqual(tagged_union.tag_bit_length, 8)
        self.assertEqual(tagged_union.min_serialized_size, 2)
        self.assertEqual(tagged_union.max_serialized_size, 5)
        nested_composite = types["NestedComposite"]
        self.assertTrue(nested_composite.has_variable_fields)
        self.assertTrue(nested_composite.has_composite_fields)
        self.assertEqual(nested_composite.min_serialized_size, 37)
        self.assertEqual(nested_composite.max_serialized_size, 88)
        fixed_arrays = types["FixedArrays"]
        self.assertFalse(fixed_arrays.has_variable_fields)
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
        variable_arrays = types["VariableArrays"]
        self.assertTrue(variable_arrays.has_variable_fields)
        self.assertEqual(variable_arrays.min_serialized_size, 7)
        self.assertEqual(variable_arrays.max_serialized_size, 58)
        self.assertEqual(
            [
                (field.name, field.max_length, field.length_bit_length, field.bit_length, field.signed)
                for field in variable_arrays.fields
            ],
            [
                ("head", None, None, 3, False),
                ("small_signed", 4, 8, 5, True),
                ("crossing_unsigned", 3, 8, 12, False),
                ("wide_unsigned", 2, 8, 32, False),
                ("single_signed_32", 1, 8, 32, True),
                ("many_bits", 256, 16, 1, False),
                ("tail", None, None, 4, False),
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

    def test_f4_boundary_vectors_match_pydsdl_reference(self) -> None:
        variable_arrays = parsed_types()["VariableArrays"]
        boundary_cases = [
            (
                {
                    "head": 0,
                    "small_signed": [],
                    "crossing_unsigned": [],
                    "wide_unsigned": [],
                    "single_signed_32": [],
                    "many_bits": [],
                    "tail": 0,
                },
                "00000000000000",
            ),
            (
                {
                    "head": 7,
                    "small_signed": [-16, -1, 7, 15],
                    "crossing_unsigned": [4095, 0, 1365],
                    "wide_unsigned": [0, 4294967295],
                    "single_signed_32": [2147483647],
                    "many_bits": [1 if (i % 2 == 0) else 0 for i in range(256)],
                    "tail": 15,
                },
                "2780ffbc81ff0780aa1200000000f8ffffff0ff8ffffff0308a8"
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa7a",
            ),
        ]
        for values, expected_hex in boundary_cases:
            expected = bytes.fromhex(expected_hex)
            self.assertEqual(pydsdl.serialize(variable_arrays, values), expected)
            self.assertEqual(pydsdl.deserialize(variable_arrays, expected), values)

        with self.assertRaises(pydsdl.SerDesError):
            pydsdl.deserialize(variable_arrays, bytes.fromhex("2d000000000000"))

        with tempfile.TemporaryDirectory() as temporary:
            temp_path = Path(temporary)
            ns_dir = temp_path / "poc"
            ns_dir.mkdir()
            (ns_dir / "WidePrefix.1.0.dsdl").write_text("@sealed\nuint1[<=65536] bits\n", encoding="utf-8")
            generated = generate(ns_dir, temp_path / "gen")
            self.assertEqual(len(generated), 1)
            wide_type = [t for t in pydsdl.read_namespace(str(ns_dir), []) if t.short_name == "WidePrefix"][0]
            self.assertEqual(wide_type.fields[0].data_type.length_field_type.bit_length, 32)
            sample = {"bits": [1, 0, 1, 1]}
            expected = pydsdl.serialize(wide_type, sample)

            javac = shutil.which("javac")
            java = shutil.which("java")
            self.assertIsNotNone(javac, "javac not found in PATH")
            self.assertIsNotNone(java, "java not found in PATH")
            driver = temp_path / "WidePrefixCheck.java"
            driver.write_text(
                "\n".join(
                    [
                        "package poc;",
                        "import java.util.Arrays;",
                        "public final class WidePrefixCheck {",
                        "    public static void main(String[] args) {",
                        "        WidePrefix msg = new WidePrefix(new long[] {1, 0, 1, 1});",
                        f"        byte[] actual = msg.serialize();",
                        f"        byte[] expected = new byte[] {{{', '.join(str(b if b < 128 else b - 256) for b in expected)}}};",
                        "        if (!Arrays.equals(actual, expected)) throw new AssertionError(\"32-bit prefix mismatch\");",
                        "        WidePrefix decoded = WidePrefix.deserialize(actual);",
                        "        if (!Arrays.equals(decoded.bits(), new long[] {1, 0, 1, 1})) throw new AssertionError(\"decode mismatch\");",
                        "    }",
                        "}",
                    ]
                ),
                encoding="utf-8",
            )
            classes = temp_path / "classes"
            classes.mkdir()
            compiled = subprocess.run(
                [javac, "--release", "17", "-d", str(classes), str(POC_DIR / "src/main/java/poc/BitCodec.java"), str(generated[0]), str(driver)],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            executed = subprocess.run([java, "-cp", str(classes), "poc.WidePrefixCheck"], check=False, capture_output=True, text=True)
            self.assertEqual(executed.returncode, 0, executed.stdout + executed.stderr)

    def test_f5_nested_fixed_structure_alignment_and_round_trip(self) -> None:
        nested_composite = parsed_types()["NestedComposite"]
        raw = bytes.fromhex(vectors()["NestedComposite"]["hex"])
        truncated = pydsdl.deserialize(nested_composite, raw[:2])
        self.assertEqual(truncated["tag"], 5)
        self.assertEqual(truncated["primary"], {"level": 19, "delta": 6, "samples": [0, 0]})
        self.assertEqual(truncated["dynamic"]["small_signed"], [])

        with tempfile.TemporaryDirectory() as temporary:
            temp_path = Path(temporary)
            ns_dir = temp_path / "poc"
            ns_dir.mkdir()
            (ns_dir / "Leaf.1.0.dsdl").write_text("@sealed\nuint5 a\nint11 b\n", encoding="utf-8")
            (ns_dir / "Holder.1.0.dsdl").write_text("@sealed\nuint3 tag\nLeaf.1.0 leaf\nuint4 tail\n", encoding="utf-8")
            generated = generate(ns_dir, temp_path / "gen")
            self.assertEqual(len(generated), 2)
            holder_type = [t for t in pydsdl.read_namespace(str(ns_dir), []) if t.short_name == "Holder"][0]
            sample = {"tag": 5, "leaf": {"a": 19, "b": -42}, "tail": 11}
            expected = pydsdl.serialize(holder_type, sample)

            javac = shutil.which("javac")
            java = shutil.which("java")
            self.assertIsNotNone(javac)
            self.assertIsNotNone(java)
            driver = temp_path / "HolderCheck.java"
            driver.write_text(
                "\n".join(
                    [
                        "package poc;",
                        "import java.util.Arrays;",
                        "public final class HolderCheck {",
                        "    public static void main(String[] args) {",
                        "        if (Holder.SERIALIZED_SIZE != 4) throw new AssertionError(\"size mismatch\");",
                        "        Holder msg = new Holder(5, new Leaf(19, -42), 11);",
                        "        byte[] actual = msg.serialize();",
                        f"        byte[] expected = new byte[] {{{', '.join(str(b if b < 128 else b - 256) for b in expected)}}};",
                        "        if (!Arrays.equals(actual, expected)) throw new AssertionError(\"bytes mismatch\");",
                        "        Holder decoded = Holder.deserialize(actual);",
                        "        if (decoded.tag != 5 || decoded.leaf.a != 19 || decoded.leaf.b != -42 || decoded.tail != 11) {",
                        "            throw new AssertionError(\"decode mismatch\");",
                        "        }",
                        "    }",
                        "}",
                    ]
                ),
                encoding="utf-8",
            )
            classes = temp_path / "classes"
            classes.mkdir()
            compiled = subprocess.run(
                [javac, "--release", "17", "-d", str(classes), str(POC_DIR / "src/main/java/poc/BitCodec.java"), *(str(p) for p in generated), str(driver)],
                check=False,
                capture_output=True,
                text=True,
            )
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            executed = subprocess.run([java, "-cp", str(classes), "poc.HolderCheck"], check=False, capture_output=True, text=True)
            self.assertEqual(executed.returncode, 0, executed.stdout + executed.stderr)

    def test_f6_union_alternatives_and_invalid_tags_match_pydsdl_reference(self) -> None:
        tagged_union = parsed_types()["TaggedUnion"]
        cases = [
            ({"small_bits": 0}, "0000"),
            ({"small_bits": 31}, "001f"),
            ({"signed_word": -32768}, "010080"),
            ({"signed_word": 32767}, "01ff7f"),
            ({"wide_value": 4294967295}, "02ffffffff"),
            ({"var_nibbles": []}, "0300"),
            ({"var_nibbles": [5, 10, 15]}, "0303a50f"),
            ({"nested_leaf": {"level": 19, "delta": -42, "samples": [5, 2]}}, "04d3fa15"),
        ]
        for values, expected_hex in cases:
            expected = bytes.fromhex(expected_hex)
            self.assertEqual(pydsdl.serialize(tagged_union, values), expected)
            self.assertEqual(pydsdl.deserialize(tagged_union, expected), values)

        self.assertEqual(
            pydsdl.deserialize(tagged_union, bytes.fromhex("04d3")),
            {"nested_leaf": {"level": 19, "delta": 6, "samples": [0, 0]}},
        )
        with self.assertRaises(pydsdl.SerDesError):
            pydsdl.deserialize(tagged_union, bytes.fromhex("050000"))

    def test_f7_delimited_top_level_vs_nested_and_extent_match_pydsdl_reference(self) -> None:
        all_types = parsed_types()
        delim_payload = all_types["DelimitedPayload"]
        delim_holder = all_types["DelimitedHolder"]

        top_empty = {"code": 7, "samples": []}
        top_normal = {"code": 18, "samples": [13398]}
        top_max = {"code": 255, "samples": [1, 65535]}
        self.assertEqual(pydsdl.serialize(delim_payload, top_empty), bytes.fromhex("0700"))
        self.assertEqual(pydsdl.serialize(delim_payload, top_normal), bytes.fromhex("12015634"))
        self.assertEqual(pydsdl.serialize(delim_payload, top_max), bytes.fromhex("ff020100ffff"))

        nested_normal = {"head": 5, "payload": top_normal, "tail": 9}
        nested_max = {"head": 7, "payload": top_max, "tail": 15}
        self.assertEqual(pydsdl.serialize(delim_holder, nested_normal), bytes.fromhex("05040000001201563409"))
        self.assertEqual(pydsdl.serialize(delim_holder, nested_max), bytes.fromhex("0706000000ff020100ffff0f"))
        self.assertEqual(
            pydsdl.deserialize(delim_holder, bytes.fromhex("050600000012015634aabb09ccdd")),
            nested_normal,
        )
        self.assertEqual(
            pydsdl.deserialize(delim_holder, bytes.fromhex("05010000001209")),
            {"head": 5, "payload": {"code": 18, "samples": []}, "tail": 9},
        )
        for bad_hex in ("0502", "05100000001201", "05ffffffff1201"):
            with self.assertRaises(pydsdl.SerDesError):
                pydsdl.deserialize(delim_holder, bytes.fromhex(bad_hex))

    def test_unsupported_array_and_dsdl_constructs_are_rejected(self) -> None:
        invalid_definitions = {
            "delimited_float": "float32 x\n@extent 64\n",
            "delimited_void": "void4\nuint4 value\n@extent 64\n",
            "union_float": "@union\n@sealed\nuint8 a\nfloat32 b\n",
            "union_reserved_variant": "@union\n@sealed\nuint8 variant\nuint16 ok\n",
            "union_ambiguous_pascal": "@union\n@sealed\nuint8 foo_bar\nuint16 fooBar\n",
            "float_array": "@sealed\nfloat32[2] values\n",
            "var_float_array": "@sealed\nfloat32[<=2] values\n",
            "uint64_array": "@sealed\nuint64[2] wide\n",
            "var_uint64_array": "@sealed\nuint64[<=2] wide\n",
            "int64_array": "@sealed\nint64[2] wide_signed\n",
            "var_int64_array": "@sealed\nint64[<=2] wide_signed\n",
            "void_padding": "@sealed\nvoid4\nuint4 value\n",
            "reserved_field_name": "@sealed\nuint8[2] class\n",
            "var_reserved_field_name": "@sealed\nuint8[<=2] class\n",
            "method_collision": "@sealed\nuint8[2] serialize\n",
            "var_serialized_size_collision": "@sealed\nuint8[<=2] serializedSize\n",
            "var_capacity_exceeds_int_max": "@sealed\nuint1[<=4294967296] huge\n",
            "service_unsupported_request": "@sealed\nfloat32 bad\n---\n@sealed\nuint8 ok\n",
            "service_unsupported_response": "@sealed\nuint8 ok\n---\n@sealed\nvoid4\nuint4 bad\n",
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

        with self.subTest(case="nested_composite_var_array"), tempfile.TemporaryDirectory() as temporary:
            ns_dir = Path(temporary) / "bad"
            ns_dir.mkdir()
            (ns_dir / "Child.1.0.dsdl").write_text("@sealed\nuint8 x\n", encoding="utf-8")
            (ns_dir / "Parent.1.0.dsdl").write_text("@sealed\nChild.1.0[<=2] items\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types(ns_dir)

        with self.subTest(case="service_class_name_collision"), tempfile.TemporaryDirectory() as temporary:
            ns_dir = Path(temporary) / "bad"
            ns_dir.mkdir()
            (ns_dir / "Ping.1.0.dsdl").write_text("@sealed\nuint8 x\n---\n@sealed\nuint8 y\n", encoding="utf-8")
            (ns_dir / "PingRequest.1.0.dsdl").write_text("@sealed\nuint8 clash\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types(ns_dir)

        with self.subTest(case="service_truncation_and_invalid_length") as _:
            all_types = parsed_types()
            req_t = all_types["ServiceEchoRequest"]
            res_t = all_types["ServiceEchoResponse"]
            self.assertEqual(
                pydsdl.deserialize(req_t, bytes.fromhex("15d3"))["arguments"],
                [],
            )
            self.assertEqual(
                pydsdl.deserialize(res_t, bytes.fromhex("c887"))["data"],
                [],
            )
            with self.assertRaises(pydsdl.SerDesError):
                pydsdl.deserialize(req_t, bytes.fromhex("15d3fa150300"))
            with self.assertRaises(pydsdl.SerDesError):
                pydsdl.deserialize(res_t, bytes.fromhex("c8870c310500"))


if __name__ == "__main__":
    unittest.main()
