#!/usr/bin/env python3
"""
Generates independent PyCyphal (1.27.1) + Nunavut (2.3.1) + PyDSDL (1.25.0)
golden DSDL wire-byte parity vectors in TSV format.

Usage:
  /path/to/pycyphal-venv/bin/python tools/dsdl-java-generator/tests/generate_dsdl_parity_vectors.py
"""
from __future__ import annotations

import json
import sys
import tempfile
from pathlib import Path

import pycyphal
import pycyphal.dsdl
import nunavut
import pydsdl

REPO_ROOT = Path(__file__).resolve().parents[3]
DSDL_NS = REPO_ROOT / "src/test/dsdl/telemetry"
OUT_TSV = REPO_ROOT / "src/test/resources/spec-vectors/dsdl-pycyphal-nunavut-vectors.tsv"


def ser_hex(obj: object) -> str:
    return b"".join(bytes(mv) for mv in pycyphal.dsdl.serialize(obj)).hex().upper()


def main() -> int:
    with tempfile.TemporaryDirectory() as td:
        pycyphal.dsdl.compile(DSDL_NS, output_directory=td)
        sys.path.insert(0, td)
        import telemetry.ParityBitsInts_1_0 as PBI
        import telemetry.ParityExtentChild_1_0 as PEC
        import telemetry.ParitySealedUnion_1_0 as PSU
        import telemetry.ParityExtentUnion_1_0 as PEU
        import telemetry.ParityExtentParent_1_0 as PEP

        rows: list[tuple[str, str, str, str, str, str]] = []
        # Columns: id, type, mode (PARITY | DESER_ONLY | REJECT | PYC_LENIENT_JAVA_REJECT), outcome, spec_json, wire_hex

        # 1. ParityBitsInts: extremes 1
        b1_vals = dict(
            u1=1, i2=-2, i5=-16,
            flags9=[True, False, True, False, True, True, False, False, True],
            i7=-64, i13=-4096,
            u5_arr=[0, 17, 31],
            i9_arr=[-256, 0, 255],
            u8=255, i8=-128,
            u32=0xFFFFFFFF, i32=-2147483648,
            u64=0xFFFFFFFFFFFFFFFF, i64=-9223372036854775808,
            u16_vla=[1, 65535, 1024],
            i13_vla=[-4096, 4095],
            bool_vla=[True, False, True, True, False, False, True, False, True, True],
        )
        b1_obj = PBI(**b1_vals)
        b1_hex = ser_hex(b1_obj)
        assert pycyphal.dsdl.deserialize(PBI, [memoryview(bytes.fromhex(b1_hex))]) is not None
        rows.append(("DSDL-BITS-MINMAX-1", "ParityBitsInts", "PARITY", "ACCEPT", json.dumps(b1_vals, separators=(",", ":")), b1_hex))

        # 2. ParityBitsInts: extremes 2 + empty VLAs
        b2_vals = dict(
            u1=0, i2=1, i5=15,
            flags9=[False, True, False, True, False, False, True, True, False],
            i7=63, i13=4095,
            u5_arr=[31, 0, 16],
            i9_arr=[255, -1, -256],
            u8=0, i8=127,
            u32=0, i32=2147483647,
            u64=0x0123456789ABCDEF, i64=9223372036854775807,
            u16_vla=[], i13_vla=[], bool_vla=[],
        )
        b2_obj = PBI(**b2_vals)
        b2_hex = ser_hex(b2_obj)
        assert pycyphal.dsdl.deserialize(PBI, [memoryview(bytes.fromhex(b2_hex))]) is not None
        rows.append(("DSDL-BITS-MINMAX-2", "ParityBitsInts", "PARITY", "ACCEPT", json.dumps(b2_vals, separators=(",", ":")), b2_hex))

        # 3. ParityBitsInts: full max VLA capacity
        b3_vals = dict(
            u1=1, i2=-1, i5=0,
            flags9=[True] * 9,
            i7=0, i13=-1,
            u5_arr=[1, 2, 3],
            i9_arr=[-128, 128, -1],
            u8=0xA5, i8=-42,
            u32=0x89ABCDEF, i32=-1000000,
            u64=0x8000000000000001, i64=-1,
            u16_vla=[0, 1, 32768, 65535],
            i13_vla=[-4096, 0, 4095],
            bool_vla=[True, True, False, True, False, False, True, False, True, False],
        )
        b3_hex = ser_hex(PBI(**b3_vals))
        assert pycyphal.dsdl.deserialize(PBI, [memoryview(bytes.fromhex(b3_hex))]) is not None
        rows.append(("DSDL-BITS-MAXVLA", "ParityBitsInts", "PARITY", "ACCEPT", json.dumps(b3_vals, separators=(",", ":")), b3_hex))

        # 4. ParityBitsInts: invalid VLA count (> capacity 4)
        bad_vla = bytearray.fromhex(b2_hex)
        # Empty VLAs in b2 means the last 3 bytes are u16_vla_len(0), i13_vla_len(0), bool_vla_len(0)
        assert bad_vla[-3:] == b"\x00\x00\x00"
        bad_vla[-3] = 5  # exceeds u16[<=4]
        assert pycyphal.dsdl.deserialize(PBI, [memoryview(bytes(bad_vla))]) is None
        rows.append(("DSDL-BITS-REJ-VLA", "ParityBitsInts", "REJECT", "REJECT_VLA_LEN", "{}", bytes(bad_vla).hex().upper()))

        # 5. ParitySealedUnion all 5 variants
        for vid, variant_dict, obj in [
            ("DSDL-SUNION-T0-TRUE", {"variant": "flag", "value": True}, PSU(flag=True)),
            ("DSDL-SUNION-T0-FALSE", {"variant": "flag", "value": False}, PSU(flag=False)),
            ("DSDL-SUNION-T1-MIN", {"variant": "signed_val", "value": -4096}, PSU(signed_val=-4096)),
            ("DSDL-SUNION-T2-PACKED", {"variant": "packed_u5", "value": [31, 0, 15]}, PSU(packed_u5=[31, 0, 15])),
            ("DSDL-SUNION-T3-CHILD", {"variant": "child", "value": {"seq_no": 77, "delta": -123}}, PSU(child=PEC(seq_no=77, delta=-123))),
            ("DSDL-SUNION-T4-VLA", {"variant": "items", "value": [0x1234, 0xABCD, 0xFFFF]}, PSU(items=[0x1234, 0xABCD, 0xFFFF])),
        ]:
            hx = ser_hex(obj)
            assert pycyphal.dsdl.deserialize(PSU, [memoryview(bytes.fromhex(hx))]) is not None
            rows.append((vid, "ParitySealedUnion", "PARITY", "ACCEPT", json.dumps(variant_dict, separators=(",", ":")), hx))

        # 6. ParitySealedUnion invalid tag (5)
        assert pycyphal.dsdl.deserialize(PSU, [memoryview(b"\x05\x00")]) is None
        rows.append(("DSDL-SUNION-REJ-TAG", "ParitySealedUnion", "REJECT", "REJECT_TAG", "{}", "0500"))

        # 7. ParityExtentUnion all 4 variants + invalid tag
        for vid, variant_dict, obj in [
            ("DSDL-EUNION-T0-U8", {"variant": "u8_val", "value": 254}, PEU(u8_val=254)),
            ("DSDL-EUNION-T1-U64", {"variant": "u64_val", "value": 0xFEDCBA9876543210}, PEU(u64_val=0xFEDCBA9876543210)),
            ("DSDL-EUNION-T2-FLAGS9", {"variant": "flags9", "value": [True, False, True, True, False, True, False, False, True]}, PEU(flags9=[True, False, True, True, False, True, False, False, True])),
            ("DSDL-EUNION-T3-VLA16", {"variant": "vla16", "value": [10, 200, 3000, 40000]}, PEU(vla16=[10, 200, 3000, 40000])),
        ]:
            hx = ser_hex(obj)
            assert pycyphal.dsdl.deserialize(PEU, [memoryview(bytes.fromhex(hx))]) is not None
            rows.append((vid, "ParityExtentUnion", "PARITY", "ACCEPT", json.dumps(variant_dict, separators=(",", ":")), hx))
        assert pycyphal.dsdl.deserialize(PEU, [memoryview(b"\x04\x00")]) is None
        rows.append(("DSDL-EUNION-REJ-TAG", "ParityExtentUnion", "REJECT", "REJECT_TAG", "{}", "0400"))

        # 8. ParityExtentChild normal + implicit zero-extension (2B and 0B)
        c_full = ser_hex(PEC(seq_no=0xABCD, delta=-1024))
        rows.append(("DSDL-CHILD-FULL", "ParityExtentChild", "PARITY", "ACCEPT", '{"seq_no":43981,"delta":-1024}', c_full))
        for vid, short_hex, exp_seq, exp_delta in [
            ("DSDL-CHILD-ZEXT-2B", "CDAB", 0xABCD, 0),
            ("DSDL-CHILD-ZEXT-0B", "", 0, 0),
        ]:
            dec = pycyphal.dsdl.deserialize(PEC, [memoryview(bytes.fromhex(short_hex))])
            assert int(dec.seq_no) == exp_seq and int(dec.delta) == exp_delta
            rows.append((vid, "ParityExtentChild", "DESER_ONLY", "ACCEPT", json.dumps({"seq_no": exp_seq, "delta": exp_delta}, separators=(",", ":")), short_hex or "-"))

        # 9. ParityExtentParent: full, evolved delimited fields, short delimited child zext, and bad delimited length
        par_obj = PEP(
            header=0x5A,
            nested_child=PEC(seq_no=100, delta=-1),
            nested_union=PEU(u64_val=0x0123456789ABCDEF),
            child_vla=[PEC(seq_no=1, delta=-2048), PEC(seq_no=2, delta=2047)],
        )
        par_hex = ser_hex(par_obj)
        par_spec = {
            "header": 0x5A,
            "nested_child": {"seq_no": 100, "delta": -1},
            "nested_union": {"variant": "u64_val", "value": 0x0123456789ABCDEF},
            "child_vla": [{"seq_no": 1, "delta": -2048}, {"seq_no": 2, "delta": 2047}],
        }
        rows.append(("DSDL-PARENT-FULL", "ParityExtentParent", "PARITY", "ACCEPT", json.dumps(par_spec, separators=(",", ":")), par_hex))

        # Evolved parent: nested_child delimiter len 8 (4B + DEADBEEF), nested_union delimiter len 13 (9B + 01020304)
        ev_bytes = (
            bytes([0x5A])
            + (8).to_bytes(4, "little") + bytes.fromhex(ser_hex(PEC(seq_no=999, delta=-500))) + bytes.fromhex("DEADBEEF")
            + (13).to_bytes(4, "little") + bytes.fromhex(ser_hex(PEU(u64_val=0x0123456789ABCDEF))) + bytes.fromhex("01020304")
            + bytes([1])
            + (4).to_bytes(4, "little") + bytes.fromhex(ser_hex(PEC(seq_no=55, delta=10)))
        )
        ev_dec = pycyphal.dsdl.deserialize(PEP, [memoryview(ev_bytes)])
        assert int(ev_dec.header) == 0x5A and int(ev_dec.nested_child.seq_no) == 999 and int(ev_dec.nested_child.delta) == -500
        assert int(ev_dec.nested_union.u64_val) == 0x0123456789ABCDEF and len(ev_dec.child_vla) == 1
        ev_spec = {
            "header": 0x5A,
            "nested_child": {"seq_no": 999, "delta": -500},
            "nested_union": {"variant": "u64_val", "value": 0x0123456789ABCDEF},
            "child_vla": [{"seq_no": 55, "delta": 10}],
        }
        rows.append(("DSDL-PARENT-EVOLVED", "ParityExtentParent", "DESER_ONLY", "ACCEPT", json.dumps(ev_spec, separators=(",", ":")), ev_bytes.hex().upper()))

        # Short child delimited (2B) -> implicit zero extension on delta while preserving alignment of nested_union!
        short_child_parent = (
            bytes([0x7E])
            + (2).to_bytes(4, "little") + bytes.fromhex("E703")  # seq_no=999, delta=0 (implicit zext)
            + (2).to_bytes(4, "little") + bytes.fromhex("0042")  # u8_val=0x42
            + bytes([0])
        )
        sc_dec = pycyphal.dsdl.deserialize(PEP, [memoryview(short_child_parent)])
        assert int(sc_dec.nested_child.seq_no) == 999 and int(sc_dec.nested_child.delta) == 0 and int(sc_dec.nested_union.u8_val) == 0x42
        sc_spec = {
            "header": 0x7E,
            "nested_child": {"seq_no": 999, "delta": 0},
            "nested_union": {"variant": "u8_val", "value": 0x42},
            "child_vla": [],
        }
        rows.append(("DSDL-PARENT-CHILD-ZEXT", "ParityExtentParent", "DESER_ONLY", "ACCEPT", json.dumps(sc_spec, separators=(",", ":")), short_child_parent.hex().upper()))

        # Delimiter header exceeds remaining bytes -> rejected in BOTH PyCyphal (returns None) and Cyphal-J (throws)
        bad_delim_trunc = bytes([0x5A, 20, 0, 0, 0]) + bytes(10)
        assert pycyphal.dsdl.deserialize(PEP, [memoryview(bad_delim_trunc)]) is None
        rows.append(("DSDL-PARENT-REJ-DELIM-TRUNC", "ParityExtentParent", "REJECT", "REJECT_DELIM_TRUNC", "{}", bad_delim_trunc.hex().upper()))

        header = (
            f"# Generated independently with pycyphal=={pycyphal.__version__}, "
            f"nunavut=={nunavut.__version__}, pydsdl=={pydsdl.__version__}\n"
            "id\ttype\tmode\toutcome\tspec_json\twire_hex\n"
        )
        lines = [header] + ["\t".join(r) + "\n" for r in rows]
        OUT_TSV.write_text("".join(lines), encoding="utf-8")
        print(f"WROTE {len(rows)} DSDL parity vectors to {OUT_TSV}")
        return 0


if __name__ == "__main__":
    raise SystemExit(main())

