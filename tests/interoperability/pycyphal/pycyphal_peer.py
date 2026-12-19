#!/usr/bin/env python3
"""
Independent OpenCyphal PyCyphal (v1.27.1) peer over Linux SocketCAN (vcan0) for
Classic CAN and CAN FD interoperability testing against Cyphal-J's CyphalMessageNode.
"""
from __future__ import annotations

import asyncio
import struct
import sys
import warnings

import pycyphal
import pycyphal.transport as pt
import pycyphal.transport.can as ptc
from pycyphal.transport.can.media import DataFrame, Envelope, FrameFormat
from pycyphal.transport.can.media.socketcan import SocketCANMedia

assert pycyphal.__version__ == "1.27.1", f"Expected pycyphal 1.27.1, got {pycyphal.__version__}"


def pattern(length: int, seed: int, mult: int) -> bytes:
    return bytes(((seed * mult + i) & 0xFF) for i in range(length))


def check_padded(got: bytes, expected: bytes, label: str) -> None:
    if len(got) < len(expected):
        raise AssertionError(f"{label}: payload shorter {len(got)} < {len(expected)}")
    if got[: len(expected)] != expected:
        raise AssertionError(f"{label}: prefix mismatch at len={len(expected)}")
    for idx, b in enumerate(got[len(expected) :], start=len(expected)):
        if b != 0:
            raise AssertionError(f"{label}: non-zero CAN FD padding byte at {idx}: 0x{b:02X}")


def flat_payload(tr: pt.TransferFrom) -> bytes:
    return b"".join(bytes(mv) for mv in tr.fragmented_payload)


async def send_msg(transport: ptc.CANTransport, subject_id: int, prio: int, tid: int, data: bytes, extent: int = 256) -> None:
    out = transport.get_output_session(pt.OutputSessionSpecifier(pt.MessageDataSpecifier(subject_id), None), pt.PayloadMetadata(extent))
    deadline = asyncio.get_running_loop().time() + 5.0
    ok = await out.send(pt.Transfer(pt.Timestamp.now(), pt.Priority(prio), tid, [memoryview(data)]), deadline)
    if not ok:
        raise RuntimeError(f"PyCyphal send_msg failed on subject={subject_id} tid={tid}")


async def recv_one(session: pt.InputSession, timeout: float = 10.0) -> pt.TransferFrom:
    tr = await session.receive(asyncio.get_running_loop().time() + timeout)
    if tr is None:
        raise TimeoutError("Timed out waiting for PyCyphal RX transfer")
    return tr



async def encode_raw_frames(prio: int, subject_id: int, src_id: int, tid: int, payload: bytes) -> list[DataFrame]:
    captured: list[DataFrame] = []

    class CaptureMedia(pycyphal.transport.can.media.Media):
        @property
        def interface_name(self) -> str:
            return "capture"
        @property
        def mtu(self) -> int:
            return 8
        @property
        def number_of_acceptance_filters(self) -> int:
            return 1
        def start(self, handler, no_automatic_retransmission: bool = False, error_handler=None) -> None:
            pass
        def configure_acceptance_filters(self, configuration) -> None:
            pass
        async def send(self, frames, monotonic_deadline: float) -> int:
            n = 0
            for env in frames:
                captured.append(DataFrame(env.frame.format, env.frame.identifier, bytearray(env.frame.data)))
                n += 1
            return n
        def close(self) -> None:
            pass
        @staticmethod
        def list_available_interface_names():
            return []

    cm = CaptureMedia()
    tr = ptc.CANTransport(cm, src_id)
    try:
        out = tr.get_output_session(pt.OutputSessionSpecifier(pt.MessageDataSpecifier(subject_id), None), pt.PayloadMetadata(256))
        ok = await out.send(pt.Transfer(pt.Timestamp.now(), pt.Priority(prio), tid, [memoryview(payload)]), asyncio.get_running_loop().time() + 1.0)
        assert ok
    finally:
        tr.close()
    return captured


def _write_bits_le(dst: bytearray, bit_offset: int, width: int, value: int) -> None:
    for b in range(width):
        if (value >> b) & 1:
            pos = bit_offset + b
            dst[pos >> 3] |= 1 << (pos & 7)


async def run_mode(iface: str, mode: str) -> None:
    is_fd = mode.startswith("fd_")
    is_anon = mode == "fd_anon_tx" or mode == "cl_anon_tx"
    mtu = 64 if is_fd else 8
    local_id = None if is_anon else 17

    media = SocketCANMedia(iface, mtu)
    transport = ptc.CANTransport(media, local_id)
    try:
        if mode == "cl_boundary_tx":
            for i, sz in enumerate((0, 7, 8, 12, 63)):
                await send_msg(transport, 1234, 3, i, pattern(sz, i + 1, 31), extent=128)
                await asyncio.sleep(0.005)
            print("PYC_CL_BOUNDARY_TX_OK count=5")

        elif mode == "cl_boundary_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1234), 42), pt.PayloadMetadata(128))
            print("READY", flush=True)
            for i, sz in enumerate((0, 7, 8, 12, 63)):
                tr = await recv_one(inp)
                got = flat_payload(tr)
                exp = pattern(sz, i + 10, 31)
                if tr.transfer_id != i or got != exp:
                    raise AssertionError(f"cl_boundary_rx mismatch at {i}: tid={tr.transfer_id} len={len(got)}")
            print("PYC_CL_BOUNDARY_RX_OK count=5")

        elif mode == "cl_rollover_tx":
            for i in range(35):
                sz = 5 if (i % 2 == 0) else 10
                await send_msg(transport, 1235, 4, i & 31, pattern(sz, i, 31), extent=64)
                await asyncio.sleep(0.002)
            print("PYC_CL_ROLLOVER_TX_OK count=35")

        elif mode == "cl_rollover_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1235), 42), pt.PayloadMetadata(64))
            print("READY", flush=True)
            for i in range(35):
                tr = await recv_one(inp)
                sz = 5 if (i % 2 == 0) else 10
                got = flat_payload(tr)
                if tr.transfer_id != (i & 31) or got != pattern(sz, i, 31):
                    raise AssertionError(f"cl_rollover_rx mismatch at {i}: tid={tr.transfer_id} len={len(got)}")
            print("PYC_CL_ROLLOVER_RX_OK count=35")

        elif mode == "cl_anon_tx":
            await send_msg(transport, 1236, 2, 0, bytes.fromhex("A1B2C3D4E5"), extent=64)
            print("PYC_CL_ANON_TX_OK")

        elif mode == "cl_anon_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1236), None), pt.PayloadMetadata(64))
            print("READY", flush=True)
            tr = await recv_one(inp)
            got = flat_payload(tr)
            if tr.source_node_id is not None or got != bytes.fromhex("DEADBEEF"):
                raise AssertionError(f"cl_anon_rx mismatch: src={tr.source_node_id} got={got.hex()}")
            print("PYC_CL_ANON_RX_OK anon=True")

        elif mode == "fd_msg_tx":
            for i, sz in enumerate((10, 45, 63, 73, 150)):
                await send_msg(transport, 1400, 2, i, pattern(sz, i + 1, 37), extent=256)
                await asyncio.sleep(0.005)
            print("PYC_FD_MSG_TX_OK count=5")

        elif mode == "fd_msg_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1400), 42), pt.PayloadMetadata(256))
            print("READY", flush=True)
            for i, sz in enumerate((10, 45, 63, 73, 150)):
                tr = await recv_one(inp)
                got = flat_payload(tr)
                if tr.transfer_id != i:
                    raise AssertionError(f"fd_msg_rx tid mismatch at {i}: {tr.transfer_id}")
                check_padded(got, pattern(sz, i + 20, 37), f"fd_msg_rx[{i}]")
            print("PYC_FD_MSG_RX_OK count=5")

        elif mode == "fd_svc_server":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.ServiceDataSpecifier(250, pt.ServiceDataSpecifier.Role.REQUEST), 42), pt.PayloadMetadata(256))
            out = transport.get_output_session(pt.OutputSessionSpecifier(pt.ServiceDataSpecifier(250, pt.ServiceDataSpecifier.Role.RESPONSE), 42), pt.PayloadMetadata(256))
            print("READY", flush=True)
            req = await recv_one(inp)
            check_padded(flat_payload(req), pattern(100, 5, 37), "fd_svc_server_req")
            resp_data = pattern(80, 9, 37)
            deadline = asyncio.get_running_loop().time() + 5.0
            ok = await out.send(pt.Transfer(pt.Timestamp.now(), req.priority, req.transfer_id, [memoryview(resp_data)]), deadline)
            if not ok:
                raise RuntimeError("fd_svc_server response TX failed")
            print(f"PYC_FD_SVC_SERVER_OK tid={req.transfer_id}")

        elif mode == "fd_svc_client":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.ServiceDataSpecifier(251, pt.ServiceDataSpecifier.Role.RESPONSE), 42), pt.PayloadMetadata(256))
            out = transport.get_output_session(pt.OutputSessionSpecifier(pt.ServiceDataSpecifier(251, pt.ServiceDataSpecifier.Role.REQUEST), 42), pt.PayloadMetadata(256))
            deadline = asyncio.get_running_loop().time() + 5.0
            ok = await out.send(pt.Transfer(pt.Timestamp.now(), pt.Priority.NOMINAL, 6, [memoryview(pattern(90, 11, 37))]), deadline)
            if not ok:
                raise RuntimeError("fd_svc_client request TX failed")
            resp = await recv_one(inp)
            if resp.transfer_id != 6:
                raise AssertionError(f"fd_svc_client TID mismatch: {resp.transfer_id}")
            check_padded(flat_payload(resp), pattern(70, 15, 37), "fd_svc_client_resp")
            print("PYC_FD_SVC_CLIENT_OK tid=6")

        elif mode == "fd_anon_tx":
            await send_msg(transport, 1401, 2, 0, pattern(63, 31, 37), extent=64)
            print("PYC_FD_ANON_TX_OK len=63")

        elif mode == "fd_anon_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1401), None), pt.PayloadMetadata(64))
            print("READY", flush=True)
            tr = await recv_one(inp)
            got = flat_payload(tr)
            if tr.source_node_id is not None:
                raise AssertionError(f"Expected anonymous FD src=None, got {tr.source_node_id}")
            check_padded(got, pattern(63, 41, 37), "fd_anon_rx")
            print("PYC_FD_ANON_RX_OK anon=True len=63")

        elif mode == "cl_dsdl_svc_server":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.ServiceDataSpecifier(120, pt.ServiceDataSpecifier.Role.REQUEST), 42), pt.PayloadMetadata(128))
            out = transport.get_output_session(pt.OutputSessionSpecifier(pt.ServiceDataSpecifier(120, pt.ServiceDataSpecifier.Role.RESPONSE), 42), pt.PayloadMetadata(128))
            print("READY", flush=True)
            req = await recv_one(inp)
            pl = flat_payload(req)
            if len(pl) != 20:
                raise AssertionError(f"Expected 20B ConfigureTelemetryRequest, got {len(pl)}")
            cfg_mode, target_temp, period_ms, delim, sensor_id = struct.unpack("<BfIIH", pl[:15])
            if cfg_mode != 2 or abs(target_temp - 110.5) > 1e-4 or period_ms != 250 or delim != 7 or sensor_id != 99:
                raise AssertionError(f"DSDL request mismatch: {(cfg_mode, target_temp, period_ms, delim, sensor_id)}")
            resp = bytearray(6)
            _write_bits_le(resp, 0, 1, 1)
            _write_bits_le(resp, 1, 8, cfg_mode)
            clamped = 85.0 if target_temp > 85.0 else target_temp
            clamped_bits = struct.unpack("<I", struct.pack("<f", clamped))[0]
            _write_bits_le(resp, 9, 32, clamped_bits)
            deadline = asyncio.get_running_loop().time() + 5.0
            ok = await out.send(pt.Transfer(pt.Timestamp.now(), req.priority, req.transfer_id, [memoryview(resp)]), deadline)
            if not ok:
                raise RuntimeError("cl_dsdl_svc_server response TX failed")
            print(f"PYC_CL_DSDL_SVC_SERVER_OK tid={req.transfer_id} mode={cfg_mode}")

        elif mode == "cl_svc_client":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.ServiceDataSpecifier(251, pt.ServiceDataSpecifier.Role.RESPONSE), 42), pt.PayloadMetadata(128))
            out = transport.get_output_session(pt.OutputSessionSpecifier(pt.ServiceDataSpecifier(251, pt.ServiceDataSpecifier.Role.REQUEST), 42), pt.PayloadMetadata(128))
            deadline = asyncio.get_running_loop().time() + 5.0
            ok = await out.send(pt.Transfer(pt.Timestamp.now(), pt.Priority.NOMINAL, 6, [memoryview(pattern(25, 11, 31))]), deadline)
            if not ok:
                raise RuntimeError("cl_svc_client request TX failed")
            resp = await recv_one(inp)
            if resp.transfer_id != 6 or flat_payload(resp) != pattern(19, 15, 31):
                raise AssertionError(f"cl_svc_client resp mismatch: tid={resp.transfer_id} len={len(flat_payload(resp))}")
            print("PYC_CL_SVC_CLIENT_OK req=25 resp=19 tid=6")

        elif mode == "cl_preempt_tx":
            low_frames = await encode_raw_frames(6, 1237, 17, 0, pattern(16, 42, 31))
            high_frames = await encode_raw_frames(1, 1237, 17, 1, pattern(10, 99, 31))
            dl = asyncio.get_running_loop().time() + 5.0
            await media.send([Envelope(low_frames[0], loopback=False)], dl)
            await asyncio.sleep(0.005)
            for hf in high_frames:
                await media.send([Envelope(hf, loopback=False)], dl)
                await asyncio.sleep(0.002)
            await asyncio.sleep(0.005)
            for lf in low_frames[1:]:
                await media.send([Envelope(lf, loopback=False)], dl)
                await asyncio.sleep(0.002)
            print("PYC_CL_PREEMPT_TX_OK")

        elif mode == "cl_xsub_preempt_rx":
            inp_low = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1237), 42), pt.PayloadMetadata(128))
            inp_high = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1240), 42), pt.PayloadMetadata(128))
            print("READY", flush=True)
            th = await recv_one(inp_high)
            tl = await recv_one(inp_low)
            if th.transfer_id != 0 or flat_payload(th) != pattern(10, 99, 31):
                raise AssertionError(f"cl_xsub_preempt_rx high mismatch: tid={th.transfer_id}")
            if tl.transfer_id != 0 or flat_payload(tl) != pattern(16, 42, 31):
                raise AssertionError(f"cl_xsub_preempt_rx low mismatch: tid={tl.transfer_id}")
            print("PYC_CL_XSUB_PREEMPT_RX_OK high=1240(10B) low=1237(16B)")

        elif mode == "cl_preempt_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1237), 42), pt.PayloadMetadata(128))
            print("READY", flush=True)
            t1 = await recv_one(inp)
            t2 = await recv_one(inp)
            got = {t1.transfer_id: flat_payload(t1), t2.transfer_id: flat_payload(t2)}
            if got.get(0) != pattern(16, 42, 31) or got.get(1) != pattern(10, 99, 31):
                raise AssertionError(f"cl_preempt_rx mismatch: keys={list(got.keys())}")
            print(f"PYC_CL_PREEMPT_RX_OK order={t1.transfer_id},{t2.transfer_id}")

        elif mode == "cl_adversarial_tx":
            dl = asyncio.get_running_loop().time() + 5.0
            valid_id = (3 << 26) | (0x3 << 21) | (1238 << 8) | 17
            # 1. Empty 0B frame
            await media.send([Envelope(DataFrame(FrameFormat.EXTENDED, valid_id, bytearray()), loopback=False)], dl)
            # 2. Bad CRC multi-frame (tid=4)
            bad_crc = await encode_raw_frames(3, 1238, 17, 4, pattern(12, 5, 31))
            bad_crc[1].data[0] ^= 0xFF
            for f in bad_crc:
                await media.send([Envelope(f, loopback=False)], dl)
            # 3. SOF toggle=0 (tid=5)
            bad_tog = await encode_raw_frames(3, 1238, 17, 5, pattern(12, 6, 31))
            bad_tog[0].data[-1] &= ~0x20
            for f in bad_tog:
                await media.send([Envelope(f, loopback=False)], dl)
            # 4. Short non-EOT SOF (< 8B, tid=6)
            await media.send([Envelope(DataFrame(FrameFormat.EXTENDED, valid_id, bytearray([1, 2, 3, 4, 0xA6])), loopback=False)], dl)
            await asyncio.sleep(0.005)
            # 5. Valid duplicate TID=9 (7B, sent twice)
            dup9 = await encode_raw_frames(2, 1238, 17, 9, pattern(7, 77, 31))
            await media.send([Envelope(dup9[0], loopback=False)], dl)
            await asyncio.sleep(0.002)
            await media.send([Envelope(dup9[0], loopback=False)], dl)
            await asyncio.sleep(0.002)
            # 6. Valid multi-frame TID=10 (16B)
            good10 = await encode_raw_frames(2, 1238, 17, 10, pattern(16, 78, 31))
            for f in good10:
                await media.send([Envelope(f, loopback=False)], dl)
                await asyncio.sleep(0.002)
            print("PYC_CL_ADVERSARIAL_TX_OK")

        elif mode == "cl_adversarial_rx":
            inp = transport.get_input_session(pt.InputSessionSpecifier(pt.MessageDataSpecifier(1238), 42), pt.PayloadMetadata(128))
            print("READY", flush=True)
            t1 = await recv_one(inp)
            t2 = await recv_one(inp)
            if t1.transfer_id != 9 or flat_payload(t1) != pattern(5, 77, 31):
                raise AssertionError(f"cl_adversarial_rx mismatch t1: tid={t1.transfer_id}")
            if t2.transfer_id != 10 or flat_payload(t2) != pattern(16, 78, 31):
                raise AssertionError(f"cl_adversarial_rx mismatch t2: tid={t2.transfer_id}")
            extra = await inp.receive(asyncio.get_running_loop().time() + 0.3)
            if extra is not None:
                raise AssertionError(f"Unexpected extra/duplicate transfer: tid={extra.transfer_id}")
            print("PYC_CL_ADVERSARIAL_RX_OK recovered=9,10 duplicates_dropped=1")

        else:
            raise ValueError(f"Unknown mode: {mode}")
    finally:
        transport.close()


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit(f"Usage: {sys.argv[0]} <iface> <mode>")
    warnings.filterwarnings("ignore", category=DeprecationWarning)
    asyncio.run(run_mode(sys.argv[1], sys.argv[2]))


if __name__ == "__main__":
    main()
