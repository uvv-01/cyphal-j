# CAN Driver Contract

## Purpose

The CAN driver is a frame-I/O boundary. It is unaware of Cyphal node IDs, priority fields, subject/service identifiers, transfer tail bytes, Transfer-IDs, CRCs or DSDL types.

## Frame representation

CanFrame stores an identifier and standard/extended format, Classic CAN or CAN FD format, immutable payload, and optional adapter timestamp. Structural limits are validated by the frame model.

## Lifecycle and I/O

Implementations provide open/close, isOpen, non-blocking send, non-blocking poll, and immutable capabilities. The interface does not prescribe callback threads, blocking receive, device configuration, filters or native buffer ownership.

## Cyphal/CAN identifier mapping

CyphalCanId is a separate protocol-mapping value type layered above CanFrame. It encodes and decodes the Cyphal/CAN v1.0 29-bit extended identifier. The driver itself must remain unaware of these protocol fields. See CYPHAL-CAN-IDENTIFIERS.md.

## In-memory simulator

The simulator synchronously fans frames out to open compatible endpoints in registration order. Receive queue overflow drops the newest frame and increments its drop counter. It does not emulate arbitration, ACK, retransmission, bus-off, bit timing, hardware filters, interrupts or electrical faults.
