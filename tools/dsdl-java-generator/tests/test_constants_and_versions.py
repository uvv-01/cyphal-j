"""Phase 4 verification for DSDL constants and simultaneous minor versions."""

from __future__ import annotations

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
sys.path.insert(0, str(GEN_DIR))

import pydsdl  # noqa: E402
from generate import generate, load_types  # noqa: E402


class DsdlConstantsAndVersioningTests(unittest.TestCase):
    def test_constants_uavcan_heartbeat_and_simultaneous_minor_versions(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            dsdl_root = Path(td) / "dsdl"
            uavcan_node = dsdl_root / "uavcan" / "node"
            uavcan_node.mkdir(parents=True)

            # Standard Cyphal v1.0 uavcan.node.Health / Mode / Heartbeat definitions
            (uavcan_node / "Health.1.0.dsdl").write_text(
                "uint8 NOMINAL = 0\n"
                "uint8 ADVISORY = 1\n"
                "uint8 CAUTION = 2\n"
                "uint8 WARNING = 3\n"
                "uint2 value\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (uavcan_node / "Mode.1.0.dsdl").write_text(
                "uint8 OPERATIONAL = 0\n"
                "uint8 INITIALIZATION = 1\n"
                "uint8 MAINTENANCE = 2\n"
                "uint8 SOFTWARE_UPDATE = 3\n"
                "uint8 OFFLINE = 7\n"
                "uint3 value\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (uavcan_node / "Heartbeat.1.0.dsdl").write_text(
                "uint16 MAX_PUBLICATION_PERIOD = 1\n"
                "uint16 OFFLINE_TIMEOUT = 3\n"
                "uint32 uptime\n"
                "Health.1.0 health\n"
                "Mode.1.0 mode\n"
                "uint8 vendor_specific_status_code\n"
                "@extent 12 * 8\n",
                encoding="utf-8",
            )

            ver_ns = dsdl_root / "vertest"
            ver_ns.mkdir()
            (ver_ns / "ConstAll.1.0.dsdl").write_text(
                "bool BOOL_TRUE = true\n"
                "bool BOOL_FALSE = false\n"
                "uint8 ASCII_A = 'A'\n"
                "uint8 ASCII_LF = '\\n'\n"
                "uint64 U64_MAX = 18446744073709551615\n"
                "int64 I64_MIN = -9223372036854775808\n"
                "int64 I64_MAX = 9223372036854775807\n"
                "float16 F16_VAL = 12.5\n"
                "float32 F32_VAL = -3.25\n"
                "float32 F32_THIRD = 1.0 / 3.0\n"
                "float64 F64_VAL = 1.0e-9\n"
                "uint8 val\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (ver_ns / "UnionConst.1.0.dsdl").write_text(
                "@union\n"
                "uint8 MODE_A = 10\n"
                "bool FLAG = true\n"
                "uint8 a\n"
                "uint16 b\n"
                "@sealed\n",
                encoding="utf-8",
            )
            # Simultaneous compatible minor versions + cross-references + services
            (ver_ns / "Foo.1.0.dsdl").write_text(
                "uint8 VER = 10\n"
                "uint8 a\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            (ver_ns / "Foo.1.1.dsdl").write_text(
                "uint8 VER = 11\n"
                "uint8 a\n"
                "uint16 b\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            (ver_ns / "Wrapper.1.0.dsdl").write_text(
                "Foo.1.0 item\n"
                "@extent 128\n",
                encoding="utf-8",
            )
            (ver_ns / "Wrapper.1.1.dsdl").write_text(
                "Foo.1.1 item\n"
                "uint8 extra\n"
                "@extent 128\n",
                encoding="utf-8",
            )
            (ver_ns / "MixedConsumer.1.0.dsdl").write_text(
                "Foo.1.0 old_foo\n"
                "Foo.1.1 new_foo\n"
                "@sealed\n",
                encoding="utf-8",
            )
            (ver_ns / "Svc.1.0.dsdl").write_text(
                "uint8 VER = 10\n"
                "Foo.1.0 req\n"
                "@extent 128\n"
                "---\n"
                "uint8 ok\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            (ver_ns / "Svc.1.1.dsdl").write_text(
                "uint8 VER = 11\n"
                "Foo.1.1 req\n"
                "@extent 128\n"
                "---\n"
                "uint8 ok\n"
                "uint8 code\n"
                "@extent 64\n",
                encoding="utf-8",
            )

            # Verify PyDSDL constants count & values directly
            parsed = pydsdl.read_namespace(ver_ns, lookup_directories=[])
            const_all = next(t for t in parsed if t.short_name == "ConstAll")
            self.assertEqual(11, len(const_all.constants))
            by_cname = {c.name: c for c in const_all.constants}
            self.assertEqual(65, int(by_cname["ASCII_A"].value.native_value))
            self.assertEqual(10, int(by_cname["ASCII_LF"].value.native_value))
            self.assertEqual(0xFFFFFFFFFFFFFFFF, int(by_cname["U64_MAX"].value.native_value))
            expected_third = struct.unpack("<f", struct.pack("<f", 1.0 / 3.0))[0]
            self.assertFalse(math.isnan(expected_third))

            out_dir = Path(td) / "out"
            classes_dir = Path(td) / "classes"
            classes_dir.mkdir(parents=True)
            generated = generate([dsdl_root], out_dir)

            # Single-version regulated types preserve simple names
            self.assertTrue((out_dir / "uavcan" / "node" / "Heartbeat.java").is_file())
            self.assertTrue((out_dir / "uavcan" / "node" / "Health.java").is_file())
            self.assertTrue((out_dir / "uavcan" / "node" / "Mode.java").is_file())
            self.assertTrue((out_dir / "vertest" / "MixedConsumer.java").is_file())

            # Simultaneous minor versions get deterministic _<major>_<minor> suffix
            for expected_rel in [
                "vertest/Foo_1_0.java",
                "vertest/Foo_1_1.java",
                "vertest/Wrapper_1_0.java",
                "vertest/Wrapper_1_1.java",
                "vertest/Svc_1_0Request.java",
                "vertest/Svc_1_0Response.java",
                "vertest/Svc_1_1Request.java",
                "vertest/Svc_1_1Response.java",
            ]:
                self.assertTrue((out_dir / expected_rel).is_file(), f"Missing {expected_rel}")

            # Deterministic regeneration check
            out_dir2 = Path(td) / "out2"
            generated2 = generate([dsdl_root], out_dir2)
            self.assertEqual([p.relative_to(out_dir) for p in generated], [p.relative_to(out_dir2) for p in generated2])
            for p1, p2 in zip(generated, generated2):
                self.assertEqual(p1.read_text(encoding="utf-8"), p2.read_text(encoding="utf-8"))

            javac = shutil.which("javac")
            java_bin = shutil.which("java")
            self.assertIsNotNone(javac)
            self.assertIsNotNone(java_bin)

            codec_src = REPO_ROOT / "src" / "main" / "java" / "io" / "github" / "cyphalj" / "dsdl" / "DsdlBitCodec.java"
            verify_src = GEN_DIR / "tests" / "java" / "ConstantsAndVersionsVerification.java"
            srcs = [str(codec_src), str(verify_src)] + [str(p) for p in generated]

            subprocess.run([javac, "--release", "8", "-d", str(classes_dir), *srcs], check=True)
            res = subprocess.run(
                [java_bin, "-cp", str(classes_dir), "vertest.ConstantsAndVersionsVerification"],
                check=True,
                capture_output=True,
                text=True,
            )
            self.assertIn("Constants and minor versioning verification passed.", res.stdout)

    def test_rejects_constant_collisions_versioned_name_collisions_and_bad_constant_types(self) -> None:
        # 1. Constant colliding with built-in static SERIALIZED_SIZE
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "badc"
            ns.mkdir()
            (ns / "CollideStatic.1.0.dsdl").write_text(
                "uint8 SERIALIZED_SIZE = 1\n"
                "uint8 a\n"
                "@sealed\n",
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_types([Path(td)])

        # 2. Constant colliding with field name after Java keyword mangling
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "badf"
            ns.mkdir()
            (ns / "CollideField.1.0.dsdl").write_text(
                "uint8 class_ = 1\n"
                "uint8 class\n"
                "@sealed\n",
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_types([Path(td)])

        # 3. Unsupported non-scalar array constant rejected by PyDSDL / generator
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "badarrconst"
            ns.mkdir()
            (ns / "BadConst.1.0.dsdl").write_text(
                "uint8[<=4] STR = \"hi\"\n"
                "@sealed\n",
                encoding="utf-8",
            )
            with self.assertRaises((ValueError, pydsdl.InvalidDefinitionError)):
                load_types([Path(td)])

        # 3. Genuine Java class-name collision between Foo_1_0 and Foo.1.0/1.1
        with tempfile.TemporaryDirectory() as td:
            ns = Path(td) / "badv"
            ns.mkdir()
            (ns / "Foo.1.0.dsdl").write_text("uint8 a\n@extent 64\n", encoding="utf-8")
            (ns / "Foo.1.1.dsdl").write_text("uint16 a\n@extent 64\n", encoding="utf-8")
            (ns / "Foo_1_0.1.0.dsdl").write_text("uint8 x\n@sealed\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types([Path(td)])


if __name__ == "__main__":
    unittest.main()
