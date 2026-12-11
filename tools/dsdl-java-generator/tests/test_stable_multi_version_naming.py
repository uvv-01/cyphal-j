"""Regression tests for Fix 6: stable multi-version DSDL naming policy."""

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

from generate import generate, load_types  # noqa: E402


class StableMultiVersionNamingTests(unittest.TestCase):
    def test_adding_minor_version_preserves_existing_unversioned_class_and_api(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            v10_only = root / "only10" / "audit"
            v10_only.mkdir(parents=True)
            (v10_only / "AuditSample.1.0.dsdl").write_text(
                "uint8 REV = 1\n"
                "uint16 seq\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            out_single = root / "out_single"
            single_files = generate([root / "only10"], out_single)
            self.assertEqual(["AuditSample.java"], [p.name for p in single_files])
            single_source = (out_single / "audit" / "AuditSample.java").read_text(encoding="utf-8")

            # Add 1.1 and a cross-version consumer referencing both 1.0 and 1.1.
            both = root / "both" / "audit"
            both.mkdir(parents=True)
            (both / "AuditSample.1.0.dsdl").write_text(
                "uint8 REV = 1\n"
                "uint16 seq\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            (both / "AuditSample.1.1.dsdl").write_text(
                "uint8 REV = 2\n"
                "uint16 seq\n"
                "uint8 flags\n"
                "@extent 64\n",
                encoding="utf-8",
            )
            (both / "CrossConsumer.1.0.dsdl").write_text(
                "AuditSample.1.0 prev\n"
                "AuditSample.1.1 curr\n"
                "@sealed\n",
                encoding="utf-8",
            )

            out_multi = root / "out_multi"
            multi_files = generate([root / "both"], out_multi)
            self.assertEqual(
                sorted(["AuditSample.java", "AuditSample_1_1.java", "CrossConsumer.java"]),
                sorted(p.name for p in multi_files),
            )
            # Adding 1.1 must preserve exact AuditSample.java class name and source API.
            multi_10_source = (out_multi / "audit" / "AuditSample.java").read_text(encoding="utf-8")
            self.assertEqual(single_source, multi_10_source)

            # Compile and verify cross-version runtime behavior under Java 8.
            cls_out = root / "cls"
            cls_out.mkdir()
            verify = root / "VerifyStableVersions.java"
            verify.write_text(
                """package audit;

public final class VerifyStableVersions {
    public static void main(String[] args) {
        AuditSample s10 = new AuditSample(42L);
        AuditSample_1_1 s11 = new AuditSample_1_1(43L, 7L);
        CrossConsumer cc = new CrossConsumer(s10, s11);
        CrossConsumer dec = CrossConsumer.deserialize(cc.serialize());
        if (AuditSample.REV != 1L || AuditSample_1_1.REV != 2L
                || dec.prev.seq != 42L || dec.curr.seq != 43L || dec.curr.flags != 7L) {
            throw new AssertionError("Cross-version mismatch");
        }
        System.out.println("STABLE_VERSIONS_OK");
    }
}
""",
                encoding="utf-8",
            )
            javac = shutil.which("javac")
            java = shutil.which("java")
            codec = REPO_ROOT / "src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java"
            subprocess.run(
                [javac, "--release", "8", "-d", str(cls_out), str(codec), *(str(p) for p in multi_files), str(verify)],
                check=True,
            )
            res = subprocess.run([java, "-cp", str(cls_out), "audit.VerifyStableVersions"], check=True, capture_output=True, text=True)
            self.assertIn("STABLE_VERSIONS_OK", res.stdout)

    def test_deterministic_regardless_of_root_order_and_rejects_duplicates(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            r_a = root / "root_a" / "alpha"
            r_b = root / "root_b" / "beta"
            r_a.mkdir(parents=True)
            r_b.mkdir(parents=True)
            (r_a / "Sample.1.0.dsdl").write_text("uint8 a\n@extent 64\n", encoding="utf-8")
            (r_a / "Sample.1.1.dsdl").write_text("uint16 a\n@extent 64\n", encoding="utf-8")
            (r_b / "Consumer.1.0.dsdl").write_text("alpha.Sample.1.1 x\n@sealed\n", encoding="utf-8")

            out1 = root / "out1"
            out2 = root / "out2"
            f1 = generate([root / "root_a", root / "root_b"], out1)
            f2 = generate([root / "root_b", root / "root_a"], out2)
            self.assertEqual([p.relative_to(out1) for p in f1], [p.relative_to(out2) for p in f2])
            for a, b in zip(f1, f2):
                self.assertEqual(a.read_bytes(), b.read_bytes())

            # Duplicate version definition across two roots must fail explicitly.
            r_dup = root / "root_dup" / "alpha"
            r_dup.mkdir(parents=True)
            (r_dup / "Sample.1.0.dsdl").write_text("uint8 a\n@extent 64\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                load_types([root / "root_a", root / "root_dup"])


if __name__ == "__main__":
    unittest.main()
