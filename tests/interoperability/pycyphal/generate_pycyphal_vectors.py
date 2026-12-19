#!/usr/bin/env python3
"""
Generates independent Cyphal/CAN v1.0 wire vectors (Classic CAN and CAN FD) using
pinned OpenCyphal PyCyphal (pycyphal.transport.can).
"""
from __future__ import annotations

import pathlib
import pycyphal
from pycyphal.transport import Priority
from pycyphal.transport.can._identifier import MessageCANID, ServiceCANID
from pycyphal.transport.can._session._transfer_sender import serialize_transfer

assert pycyphal.__version__ == "1.27.1", f"Expected pycyphal 1.27.1, got {pycyphal.__version__}"


def pattern(length: int, seed: int) -> bytes:
    return bytes(((seed * 37 + i) & 0xFF) for i in range(length))


def fmt_frames(frames, fmt: str) -> str:
    sep = "##" if fmt == "FD" else "#"
    parts = []
    for f in frames:
        df = f.compile()
        parts.append(f"{df.identifier:08X}{sep}{bytes(df.data).hex().upper()}")
    return ";".join(parts)


def main() -> None:
    rows = [
        f"# Cyphal/CAN v1.0 independent vectors generated with pycyphal {pycyphal.__version__}",
        "id\tspec_ref\toracle\tkind\tformat\tprio\tport_id\tsrc_node\tdst_node\trole\tanon\ttid\tpayload_hex\tframes_csv",
    ]
    oracle = f"pycyphal-{pycyphal.__version__}"

    def add_msg(vid: str, ref: str, fmt: str, prio: int, subj: int, src: int | None, tid: int, pl: bytes) -> None:
        cid_obj = MessageCANID(priority=Priority(prio), subject_id=subj, source_node_id=src)
        mv = [memoryview(pl)]
        can_id = cid_obj.compile(mv)
        max_pl = 63 if fmt == "FD" else 7
        frames = list(serialize_transfer(can_id, tid, mv, max_pl))
        wire_src = can_id & 0x7F
        anon = 1 if src is None else 0
        pl_hex = pl.hex().upper() if pl else "-"
        rows.append(
            f"{vid}\t{ref}\t{oracle}\tMESSAGE\t{fmt}\t{prio}\t{subj}\t{wire_src}\t-1\t-\t{anon}\t{tid}\t{pl_hex}\t{fmt_frames(frames, fmt)}"
        )

    def add_svc(vid: str, ref: str, fmt: str, prio: int, svc: int, src: int, dst: int, req: bool, tid: int, pl: bytes) -> None:
        cid_obj = ServiceCANID(priority=Priority(prio), source_node_id=src, destination_node_id=dst, service_id=svc, request_not_response=req)
        mv = [memoryview(pl)]
        can_id = cid_obj.compile(mv)
        max_pl = 63 if fmt == "FD" else 7
        frames = list(serialize_transfer(can_id, tid, mv, max_pl))
        role = "REQUEST" if req else "RESPONSE"
        pl_hex = pl.hex().upper() if pl else "-"
        rows.append(
            f"{vid}\t{ref}\t{oracle}\tSERVICE\t{fmt}\t{prio}\t{svc}\t{src}\t{dst}\t{role}\t0\t{tid}\t{pl_hex}\t{fmt_frames(frames, fmt)}"
        )

    add_msg("PYC-CL-MSG-0B", "Cyphal-v1.0-S4.2.1", "CLASSIC", 0, 0, 0, 0, b"")
    add_msg("PYC-CL-MSG-7B", "Cyphal-v1.0-S4.2.1", "CLASSIC", 2, 1234, 42, 15, pattern(7, 1))
    add_msg("PYC-CL-MSG-8B", "Cyphal-v1.0-S4.2.2", "CLASSIC", 3, 1234, 42, 0, pattern(8, 2))
    add_msg("PYC-CL-MSG-63B", "Cyphal-v1.0-S4.2.2", "CLASSIC", 6, 8191, 127, 31, pattern(63, 3))
    add_msg("PYC-CL-ANON-4B", "Cyphal-v1.0-S4.1.1", "CLASSIC", 1, 7510, None, 0, bytes.fromhex("DEADBEEF"))
    add_svc("PYC-CL-SVC-REQ-3B", "Cyphal-v1.0-S4.1.1.5", "CLASSIC", 3, 234, 42, 17, True, 7, pattern(3, 4))
    add_svc("PYC-CL-SVC-RESP-19B", "Cyphal-v1.0-S4.2.2", "CLASSIC", 4, 511, 17, 42, False, 7, pattern(19, 5))

    for tid in (30, 31, 0, 1):
        add_msg(f"PYC-CL-ROLL-{tid}", "Cyphal-v1.0-S4.2.4", "CLASSIC", 4, 2100, 33, tid, pattern(10, tid))

    for n in (0, 7, 8, 9, 10, 12, 13, 45, 48, 62, 63, 64, 70, 150):
        add_msg(f"PYC-FD-MSG-{n}B", "Cyphal-v1.0-S4.2.1-S4.2.2", "FD", (n % 8), 1400, 42, (n % 32), pattern(n, n + 10))

    add_msg("PYC-FD-ANON-10B", "Cyphal-v1.0-S4.2.1.1", "FD", 2, 1401, None, 0, pattern(10, 81))
    add_msg("PYC-FD-ANON-63B", "Cyphal-v1.0-S4.2.1.1", "FD", 5, 1402, None, 0, pattern(63, 82))
    add_svc("PYC-FD-SVC-REQ-100B", "Cyphal-v1.0-S4.2.2", "FD", 3, 250, 42, 17, True, 19, pattern(100, 91))
    add_svc("PYC-FD-SVC-RESP-80B", "Cyphal-v1.0-S4.2.2", "FD", 3, 250, 17, 42, False, 19, pattern(80, 92))

    out_path = pathlib.Path(__file__).resolve().parents[3] / "src/test/resources/spec-vectors/pycyphal-v1-can-vectors.tsv"
    out_path.write_text("\n".join(rows) + "\n", encoding="utf-8")
    print(f"GENERATED {len(rows) - 2} PYCYPHAL VECTORS -> {out_path}")


if __name__ == "__main__":
    main()
