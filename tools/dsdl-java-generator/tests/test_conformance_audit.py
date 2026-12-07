"""Phase 4 DSDL conformance audit against PyDSDL 1.25.0."""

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

import pydsdl  # noqa: E402
from generate import generate, load_types  # noqa: E402


class DsdlPhase4ConformanceAuditTests(unittest.TestCase):
    def test_empty_nested_subns_union_evolution_and_implicit_zero_extension(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            dsdl_root = Path(td) / "dsdl"
            sub_ns = dsdl_root / "subns" / "node"
            sub_ns.mkdir(parents=True)

            (sub_ns / "EmptySealed.1.0.dsdl").write_text("@sealed\n", encoding="utf-8")
            (sub_ns / "EmptyDelim.1.0.dsdl").write_text("@extent 64\n", encoding="utf-8")
            (sub_ns / "DelimChild.1.0.dsdl").write_text("uint16 id\nbool ok\n@extent 128\n", encoding="utf-8")
            (sub_ns / "RegulatedLike.1.0.dsdl").write_text(
                "uint8 HEALTH_NOMINAL = 0\nuint32 uptime\nuint2 health\nvoid6\n@assert _offset_ == {40}\n@extent 64\n",
                encoding="utf-8",
            )
            (sub_ns / "ComplexUnion.1.0.dsdl").write_text(
                "@union\nEmptySealed.1.0 empty_opt\nDelimChild.1.0 delim_opt\nbool[7] flags\n@sealed\n",
                encoding="utf-8",
            )
            (sub_ns / "AuditEnvelope.1.0.dsdl").write_text(
                "EmptyDelim.1.0 empty_delim\n"
                "DelimChild.1.0 child\n"
                "uint16 tail_marker\n"
                "bool[<=9] bits\n"
                "uint8[<=32] text_utf8\n"
                "ComplexUnion.1.0 choice\n"
                "@sealed\n",
                encoding="utf-8",
            )

            # Compare PyDSDL parsed model expectations before codegen
            parsed = pydsdl.read_namespace(dsdl_root / "subns", lookup_directories=[])
            by_name = {t.short_name: t for t in parsed}
            self.assertEqual(0, int(by_name["EmptySealed"].bit_length_set.max))
            self.assertEqual(32, int(by_name["EmptyDelim"].bit_length_set.min))
            self.assertEqual(1, len([a for a in by_name["RegulatedLike"].attributes if isinstance(a, pydsdl.Constant)]))

            out_dir = Path(td) / "out"
            classes_dir = Path(td) / "classes"
            classes_dir.mkdir(parents=True)
            generated = generate([dsdl_root], out_dir)
            self.assertEqual(6, len(generated))

            # Verify nested namespace maps to subns.node Java package and emits DSDL Constants
            self.assertTrue((out_dir / "subns" / "node" / "RegulatedLike.java").is_file())
            reg_java = (out_dir / "subns" / "node" / "RegulatedLike.java").read_text(encoding="utf-8")
            self.assertIn("public static final long HEALTH_NOMINAL = 0L;", reg_java)

            javac = shutil.which("javac")
            java_bin = shutil.which("java")
            self.assertIsNotNone(javac)
            self.assertIsNotNone(java_bin)

            codec_src = REPO_ROOT / "src" / "main" / "java" / "io" / "github" / "cyphalj" / "dsdl" / "DsdlBitCodec.java"
            verify_src = GEN_DIR / "tests" / "java" / "DsdlConformanceVerification.java"
            srcs = [str(codec_src), str(verify_src)] + [str(p) for p in generated]

            subprocess.run([javac, "--release", "8", "-d", str(classes_dir), *srcs], check=True)
            res = subprocess.run(
                [java_bin, "-cp", str(classes_dir), "subns.node.DsdlConformanceVerification"],
                check=True,
                capture_output=True,
                text=True,
            )
            self.assertIn("DSDL Phase 4 conformance verification passed.", res.stdout)

    def test_accepts_compatible_multi_version_types_and_rejects_unsupported_65bit_uint(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "goodver"
            ns.mkdir()
            (ns / "Versioned.1.0.dsdl").write_text("uint8 a\n@extent 64\n", encoding="utf-8")
            (ns / "Versioned.1.1.dsdl").write_text("uint16 a\n@extent 64\n", encoding="utf-8")
            types = load_types([Path(td)])
            self.assertEqual(["Versioned", "Versioned_1_1"], sorted(t.type_name for t in types))
            types_v = load_types([Path(td)], version_naming="versioned")
            self.assertEqual(["Versioned_1_0", "Versioned_1_1"], sorted(t.type_name for t in types_v))

        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "wide"
            ns.mkdir()
            (ns / "TooWide.1.0.dsdl").write_text("@sealed\nuint64 ok\n", encoding="utf-8")
            (ns / "Wide65.1.0.dsdl").write_text("@sealed\nuint64 a\nbool b\n", encoding="utf-8")
            # Wait: uint64 + bool is supported; test invalid uint65 directly rejected by pydsdl or load_types
            (ns / "Bad65.1.0.dsdl").write_text("@sealed\nuint65 too_big\n", encoding="utf-8")
            with self.assertRaises((ValueError, pydsdl.InvalidDefinitionError)):
                load_types([Path(td)])


if __name__ == "__main__":
    unittest.main()
