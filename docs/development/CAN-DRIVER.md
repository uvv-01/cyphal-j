# CAN Driver Contract

## Purpose

The CAN driver is a frame-I/O boundary. It is deliberately unaware of Cyphal node IDs, priority fields, subject/service identifiers, transfer tail bytes, Transfer-IDs, CRCs or DSDL types.

## Frame representation

`CanFrame` stores:
- identifier value and whether it is 11-bit standard or 29-bit extended;
- Classic CAN or CAN FD frame format;
- immutable payload (0–8 bytes for Classic; for FD, 0–8, 12, 16, 20, 24, 32, 48 or 64 bytes);
- optional adapter timestamp in nanoseconds (`-1` means unavailable).

The frame model validates structural limits. A driver separately validates whether it supports the frame format and identifier type.

## Lifecycle and I/O

Implementations provide:
- `open()` and `close()`;
- `isOpen()`;
- non-blocking `send(CanFrame)`;
- non-blocking `poll()`;
- immutable capability declaration.

The interface deliberately does not prescribe callback threads, blocking receive, device configuration, filters or native buffer ownership. A future adapter must document those properties and must not leak native resources beyond close.

## Send outcomes

- `SENT`: the driver accepted the frame for transmission.
- `DRIVER_CLOSED`: the driver is not open.
- `UNSUPPORTED_FRAME`: frame format or identifier type is unsupported.

A physical adapter may later require richer error/backpressure reporting (for example, transmit queue full, bus-off or I/O failure). Add those outcomes only when a concrete adapter and error mapping justify them.

## Cyphal/CAN identifier mapping

`CyphalCanId` is a separate protocol-mapping value type layered above `CanFrame`. It encodes and decodes the Cyphal/CAN v1.0 29-bit extended identifier; the driver itself remains unaware of protocol fields. See [Cyphal/CAN Identifier Encoding](CYPHAL-CAN-IDENTIFIERS.md).

## In-memory simulator

Create an `InMemoryCanBus`, then create drivers with declared capabilities, bounded receive queue capacity and an explicit loopback setting. Open each endpoint before sending.

The simulator synchronously fans frames out to open compatible endpoints in registration order. Receive queue overflow drops the newest frame at that endpoint and increments its drop counter. Incompatible frames are rejected and counted. Closing an endpoint unregisters it and clears its pending queue.

This simulator does not emulate arbitration, ACK, retransmission, error frames, bus-off, bit timing, hardware filters, interrupts or electrical faults. Passing its tests is not physical CAN interoperability evidence.

For broadcast messages, `CyphalMessageNode` honors the driver's loopback setting (`InMemoryCanDriver` defaults in tests use `loopback = false`, and SocketCAN `CAN_RAW` disables self-reception by default); when `loopback = true` is explicitly configured on a driver, own published messages are delivered normally, whereas invalid `src == localNodeId` unicast service frames are always ignored per Cyphal Specification v1.0 `§4.1.1.5`.
