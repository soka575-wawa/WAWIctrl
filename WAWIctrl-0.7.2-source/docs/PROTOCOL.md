# WAWIctrl UDP protocol

All multi-byte integers are big-endian. The 3DS sends one `3DCP` packet per input frame. The default destination port is UDP `4950`.

## Input packet: `3DCP` v1 (20 bytes)

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCP` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Bit 0: touchscreen active; other bits reserved |
| 6 | 2 | Sequence | Unsigned 16-bit sequence number, wraps at 65535 |
| 8 | 4 | Buttons | Unsigned 32-bit bit field |
| 12 | 2 | Circle Pad X | Signed 16-bit value |
| 14 | 2 | Circle Pad Y | Signed 16-bit value |
| 16 | 2 | Touch X | Unsigned 16-bit coordinate |
| 18 | 2 | Touch Y | Unsigned 16-bit coordinate |

### Button bit assignments

| Bit | 3DS control |
| ---: | --- |
| 0 | A |
| 1 | B |
| 2 | X |
| 3 | Y |
| 4 | L |
| 5 | R |
| 6 | Start |
| 7 | Select |
| 8 | D-pad Up |
| 9 | D-pad Down |
| 10 | D-pad Left |
| 11 | D-pad Right |

Bits 12–31 are reserved and currently sent as zero.

The Circle Pad range is nominally `-156..156`; Android clamps values to this interval and applies the user's deadzone/sensitivity settings. The Y axis is inverted when converted to the Android HID convention. Touch coordinates are passed through for display/telemetry.

## Receiver acknowledgement: `3DCA` v1 (8 bytes)

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Reserved | `0` |
| 6 | 2 | Sequence | Sequence of the accepted input packet |

The Android receiver responds to the UDP source address and source port of every valid, accepted `3DCP` datagram. The 3DS checks the acknowledgement's sender and sequence age before showing the receiver as connected.

## Network behavior

The sender and receiver must be able to communicate directly over the same local network. Guest network isolation and hotspot client isolation can prevent packet or acknowledgement delivery. No cloud relay or Internet service is part of this protocol. Android filters duplicate and out-of-order sequence values per sender endpoint (source IPv4 address and UDP source port). A changed endpoint starts a new sender session immediately; if the same endpoint is reused after more than 1.8 seconds without an accepted packet, Android also resets the sequence window. This allows the receiver to recover when the 3DS homebrew restarts and its UDP source port changes.
