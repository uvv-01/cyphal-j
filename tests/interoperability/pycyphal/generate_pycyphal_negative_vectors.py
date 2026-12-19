#!/usr/bin/env python3
"""
Empirically verifies negative/malformed Cyphal/CAN v1.0 frames against PyCyphal 1.27.1
and emits src/test/resources/spec-vectors/pycyphal-v1-can-negative-vectors.tsv.
"""
from __future__ import annotations

import asyncio
from pathlib import Path
from typing import Iterable, Sequence

import pycyphal
import pycyphal.transport as pt
import pycyphal.transport.can as ptc
from pycyphal.transport.can.media import DataFrame, Envelope, FrameFormat, Media

assert pycyphal.__version__ == "1.27.1"

REPO_ROOT = Path(__file__).resolve().parents[3]
OUT_TSV = REPO_ROOT / "src/test/resources/spec-vectors/pycyphal-v1-can-negative-vectors.tsv"


class LoopbackTestMedia(Media):
    def __init__(self, mtu: int) -> None:
        super().__init__()
        self._mtu = mtu
        self._rx_cb = None
        self._closed = False

    @property
    def interface_name(self) -> str:
        return "test_loopback"

    @property
    def mtu(self) -> int:
        return self._mtu

    @property
    def number_of_acceptance_filters(self) -> int:
        return 1

    def start(self, handler, no_automatic_retransmission: bool = False, error_handler=None) -> None:
        self._rx_cb = handler

    def configure_acceptance_filters(self, configuration) -> None:
        pass

    async def send(self, frames: Iterable[Envelope], monotonic_deadline: float) -> int:
        return sum(1 for _ in frames)

    def close(self) -> None:
        self._closed = True

    @staticmethod
    def list_available_interface_names():
        return []

    def inject(self, frames: Sequence[tuple[int, FrameFormat, bytes]]) -> None:
        assert self._rx_cb is not None
        ts = pt.Timestamp.now()
        envelopes = [
            (ts, Envelope(DataFrame(fmt, can_id, bytearray(data)), loopback=False))
            for can_id, fmt, data in frames
        ]
        self._rx_cb(envelopes)


async def encode_pycyphal_frames(
    format_kind: str, kind: str, prio: int, port_id: int, src_node: int, dst_node: int,
    role: str, tid: int, payload: bytes
) -> list[tuple[int, FrameFormat, bytes]]:
    sent: list[tuple[int, FrameFormat, bytes]] = []

    class CaptureMedia(LoopbackTestMedia):
        async def send(self, frames: Iterable[Envelope], monotonic_deadline: float) -> int:
            n = 0
            for env in frames:
                sent.append((env.frame.identifier, env.frame.format, bytes(env.frame.data)))
                n += 1
            return n

    mtu = 64 if format_kind == "FD" else 8
    media = CaptureMedia(mtu)
    tr = ptc.CANTransport(media, src_node)
    try:
        if kind == "MESSAGE":
            out = tr.get_output_session(pt.OutputSessionSpecifier(pt.MessageDataSpecifier(port_id), None), pt.PayloadMetadata(1024))
        else:
            r = pt.ServiceDataSpecifier.Role.REQUEST if role == "REQUEST" else pt.ServiceDataSpecifier.Role.RESPONSE
            out = tr.get_output_session(pt.OutputSessionSpecifier(pt.ServiceDataSpecifier(port_id, r), dst_node), pt.PayloadMetadata(1024))
        ok = await out.send(pt.Transfer(pt.Timestamp.now(), pt.Priority(prio), tid, [memoryview(payload)]), asyncio.get_running_loop().time() + 1.0)
        assert ok
    finally:
        tr.close()
    return sent


async def verify_pycyphal_drops(
    mtu: int, local_node: int, port_id: int, src_node: int, kind: str,
    frames: Sequence[tuple[int, FrameFormat, bytes]], expect_count: int = 0
) -> list[pt.TransferFrom]:
    media = LoopbackTestMedia(mtu)
    tr = ptc.CANTransport(media, local_node)
    try:
        if kind == "MESSAGE":
            spec = pt.InputSessionSpecifier(pt.MessageDataSpecifier(port_id), src_node if src_node >= 0 else None)
        else:
            spec = pt.InputSessionSpecifier(pt.ServiceDataSpecifier(port_id, pt.ServiceDataSpecifier.Role.REQUEST), src_node)
        inp = tr.get_input_session(spec, pt.PayloadMetadata(1024))
        media.inject(frames)
        await asyncio.sleep(0.01)
        got: list[pt.TransferFrom] = []
        while True:
            x = await inp.receive(asyncio.get_running_loop().time() + 0.005)
            if x is None:
                break
            got.append(x)
        assert len(got) == expect_count, f"Expected {expect_count} transfers from PyCyphal, got {len(got)}: {got}"
        return got
    finally:
        tr.close()


def fmt_frames(frames: Sequence[tuple[int, FrameFormat, bytes]], is_fd: bool = False) -> str:
    parts = []
    sep = "##" if is_fd else "#"
    for cid, _fmt, data in frames:
        parts.append(f"{cid:08X}{sep}{data.hex().upper()}")
    return ";".join(parts)


async def main_async() -> None:
    rows: list[tuple[str, str, str, str, int, int, int, int, str, str, int, str]] = []
    # Columns: id, oracle, kind, format, prio, port_id, src_node, dst_node, role, expected_counter, expected_accepted, frames_csv

    # 1. Classic Empty 0-byte frame (no tail byte)
    cid_msg = (4 << 26) | (0x3 << 21) | (2100 << 8) | 17
    f_empty = [(cid_msg, FrameFormat.EXTENDED, b"")]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", f_empty, 0)
    rows.append(("PYC-REJ-EMPTY-FRAME", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(f_empty)))

    # 2. Classic SOF with toggle=0 (spec requires SOT=1 => TOGGLE=1)
    good_mf = await encode_pycyphal_frames("CLASSIC", "MESSAGE", 4, 2100, 17, -1, "-", 3, bytes(range(12)))
    bad_sof_tog = [(good_mf[0][0], good_mf[0][1], good_mf[0][2][:-1] + bytes([good_mf[0][2][-1] & ~0x20])), good_mf[1]]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", bad_sof_tog, 0)
    rows.append(("PYC-REJ-SOF-TOGGLE0", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(bad_sof_tog)))

    # 3. Classic Multi-frame bad CRC-16
    bad_crc = [good_mf[0], (good_mf[1][0], good_mf[1][1], bytes([good_mf[1][2][0] ^ 0xFF]) + good_mf[1][2][1:])]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", bad_crc, 0)
    rows.append(("PYC-REJ-CL-BAD-CRC", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(bad_crc)))

    # 4. Classic Multi-frame wrong toggle on frame 1 (toggle stays 1 instead of flipping to 0)
    bad_mid_tog = [good_mf[0], (good_mf[1][0], good_mf[1][1], good_mf[1][2][:-1] + bytes([good_mf[1][2][-1] | 0x20]))]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", bad_mid_tog, 0)
    rows.append(("PYC-REJ-CL-BAD-TOGGLE", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(bad_mid_tog)))

    # 5. Classic Multi-frame TID mismatch between frame 0 and frame 1
    bad_tid_mix = [good_mf[0], (good_mf[1][0], good_mf[1][1], good_mf[1][2][:-1] + bytes([(good_mf[1][2][-1] & ~0x1F) | 4]))]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", bad_tid_mix, 0)
    rows.append(("PYC-REJ-CL-TID-MIX", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(bad_tid_mix)))

    # 6. Classic short non-EOT start frame (length 5 < MTU 8)
    short_sof = [(good_mf[0][0], good_mf[0][1], good_mf[0][2][:4] + bytes([good_mf[0][2][-1]])), good_mf[1]]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", short_sof, 0)
    rows.append(("PYC-REJ-SHORT-SOF", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(short_sof)))

    # 7. Anonymous multi-frame attempt (Spec S4.2.1.1 forbids; PyCyphal 1.27.1 leniently yields 2 anonymous frames without checking SOT/EOT, Cyphal-J strictly rejects as MALFORMED)
    cid_anon = (2 << 26) | (1 << 24) | (0x3 << 21) | (2100 << 8) | 55
    f_anon_mf = [(cid_anon, FrameFormat.EXTENDED, good_mf[0][2]), (cid_anon, FrameFormat.EXTENDED, good_mf[1][2])]
    got_anon = await verify_pycyphal_drops(8, 90, 2100, -1, "MESSAGE", f_anon_mf, 2)
    assert len(got_anon) == 2
    rows.append(("PYC-DIFF-ANON-MULTIFRAME", "pycyphal-1.27.1-accepts-lenient", "MESSAGE", "CLASSIC", 2, 2100, 55, -1, "-", "MALFORMED", 0, fmt_frames(f_anon_mf)))

    # 8. Reserved CAN ID bit 23=1 on message frame
    cid_res23 = cid_msg | (1 << 23)
    f_res23 = [(cid_res23, FrameFormat.EXTENDED, b"\x01\xE0")]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", f_res23, 0)
    rows.append(("PYC-REJ-RESERVED-BIT23", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(f_res23)))

    # 8b. Reserved CAN ID bit 7=1 on message frame (Spec S4.1.1: bit 7 must be 0 on message CAN IDs)
    cid_res7 = cid_msg | (1 << 7)
    f_res7 = [(cid_res7, FrameFormat.EXTENDED, b"\x01\xE0")]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", f_res7, 0)
    rows.append(("PYC-REJ-RESERVED-BIT7", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(f_res7)))

    # 9. Duplicate transfer (same TID=5 sent twice immediately -> 1 accepted, 1 duplicate dropped)
    dup_f = await encode_pycyphal_frames("CLASSIC", "MESSAGE", 4, 2100, 17, -1, "-", 5, b"\xAA\xBB\xCC")
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", dup_f + dup_f, 1)
    rows.append(("PYC-REJ-DUPLICATE-TID", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "DUPLICATE", 1, fmt_frames(dup_f + dup_f)))

    # 10. CAN FD bad CRC-16 in multi-frame transfer (80 bytes = 2 FD frames)
    good_fd = await encode_pycyphal_frames("FD", "MESSAGE", 3, 2200, 17, -1, "-", 7, bytes(range(80)))
    bad_fd_crc = [good_fd[0], (good_fd[1][0], FrameFormat.EXTENDED, bytes([good_fd[1][2][0] ^ 0x01]) + good_fd[1][2][1:])]
    await verify_pycyphal_drops(64, 90, 2200, 17, "MESSAGE", bad_fd_crc, 0)
    rows.append(("PYC-REJ-FD-BAD-CRC", "pycyphal-1.27.1", "MESSAGE", "FD", 3, 2200, 17, -1, "-", "MALFORMED", 0, fmt_frames(bad_fd_crc, is_fd=True)))

    # 11. Service request bad CRC-16 (Classic)
    good_svc = await encode_pycyphal_frames("CLASSIC", "SERVICE", 3, 120, 17, 42, "REQUEST", 2, bytes(range(12)))
    bad_svc_crc = [good_svc[0], (good_svc[1][0], good_svc[1][1], bytes([good_svc[1][2][0] ^ 0x80]) + good_svc[1][2][1:])]
    await verify_pycyphal_drops(8, 42, 120, 17, "SERVICE", bad_svc_crc, 0)
    rows.append(("PYC-REJ-SVC-BAD-CRC", "pycyphal-1.27.1", "SERVICE", "CLASSIC", 3, 120, 17, 42, "REQUEST", "MALFORMED", 0, fmt_frames(bad_svc_crc)))

    # 12. Service frame with reserved bit 23=1 (Spec S4.1.1: bit 23 must be 0 on service CAN IDs)
    cid_bad_svc_bit23 = (3 << 26) | (1 << 25) | (1 << 24) | (1 << 23) | (120 << 14) | (42 << 7) | 17
    f_bad_svc = [(cid_bad_svc_bit23, FrameFormat.EXTENDED, b"\x11\xE0")]
    await verify_pycyphal_drops(8, 42, 120, 17, "SERVICE", f_bad_svc, 0)
    rows.append(("PYC-REJ-SVC-RESERVED-BIT23", "pycyphal-1.27.1", "SERVICE", "CLASSIC", 3, 120, 17, 42, "REQUEST", "MALFORMED", 0, fmt_frames(f_bad_svc)))

    # 13. Classic EOF toggle mismatch on single-frame (SOT=1, EOT=1, TOGGLE=0; Spec S4.2.1 requires TOGGLE=1)
    f_sf_tog0 = [(cid_msg, FrameFormat.EXTENDED, b"\x11\xC0")]
    await verify_pycyphal_drops(8, 90, 2100, 17, "MESSAGE", f_sf_tog0, 0)
    rows.append(("PYC-REJ-SF-TOGGLE0", "pycyphal-1.27.1", "MESSAGE", "CLASSIC", 4, 2100, 17, -1, "-", "MALFORMED", 0, fmt_frames(f_sf_tog0)))

    header = (
        f"# Independent negative/rejection Cyphal/CAN v1.0 vectors verified against pycyphal=={pycyphal.__version__}\n"
        "id\toracle\tkind\tformat\tprio\tport_id\tsrc_node\tdst_node\trole\texpected_counter\texpected_accepted\tframes_csv\n"
    )
    OUT_TSV.write_text(header + "\n".join("\t".join(str(x) for x in r) for r in rows) + "\n", encoding="utf-8")
    print(f"WROTE {len(rows)} PyCyphal-verified negative vectors to {OUT_TSV}")


if __name__ == "__main__":
    asyncio.run(main_async())

