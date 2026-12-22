# WAWIctrl UDP protocol

All multi-byte integers are big-endian. The Nintendo 3DS sender emits a `3DCP` v2 packet immediately when the controller state changes, including every sampled analog-axis change (up to about 60 packets per second during continuous movement). When the state remains unchanged, it sends a keepalive every 250 ms. The default destination port is UDP `4950`.

Android accepts both v1 and v2 input packets for backward compatibility. The current 3DS implementation sends v2.

## Input packet: `3DCP` v2 (26 bytes)

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCP` |
| 4 | 1 | Version | `2` |
| 5 | 1 | Flags | Bit 0: touchscreen active; bit 1: L2 digital mode; bit 2: R2 digital mode; bit 3: L2 pressed; bit 4: R2 pressed; bits 5–7 reserved |
| 6 | 2 | Sequence | Unsigned 16-bit sequence number, wraps at 65535 |
| 8 | 4 | Buttons | Unsigned 32-bit bit field |
| 12 | 2 | Circle Pad X | Signed 16-bit value |
| 14 | 2 | Circle Pad Y | Signed 16-bit value |
| 16 | 2 | Touch X | Unsigned 16-bit coordinate |
| 18 | 2 | Touch Y | Unsigned 16-bit coordinate |
| 20 | 2 | Right Stick X | Signed 16-bit value |
| 22 | 2 | Right Stick Y | Signed 16-bit value |
| 24 | 1 | L2 pressure | Unsigned value from 0 (released) to 255 (fully pressed) |
| 25 | 1 | R2 pressure | Unsigned value from 0 (released) to 255 (fully pressed) |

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
| 12 | L3 (left stick click) |
| 13 | R3 (right stick click) |
| 14 | Macro M1 active |
| 15 | Macro M2 active |
| 16 | Macro M3 active |
| 17 | Macro M4 active |
| 18 | Guide/Home button |
| 19–31 | Reserved |

When a configured macro is active, its configured button mask is also ORed into the corresponding standard button bits (0–11). The macro-active bits (14–17) identify which macro region is pressed.

The Guide/Home bit (18) represents the HOME/Guide button on the virtual controller; it is not the physical 3DS HOME system button. The Circle Pad and right-stick ranges are nominally `-156..156`. The right-stick values are zero when no active right-stick touch is present. Android clamps axes and applies the configured deadzone/sensitivity during HID conversion. The Y axes are inverted when converted to the Android HID convention.

For L2/R2, analog mode uses the pressure bytes. Digital mode uses the corresponding mode and pressed flags. A digital-mode flag can remain set while its pressed flag is clear, indicating that the trigger is configured as digital but is currently released.

Touch coordinates are transported as telemetry; this does not inject Android touchscreen gestures. The 3DS touchscreen has a single touch point, so it activates at most one virtual control at a time.

## Legacy input packet: `3DCP` v1 (20 bytes)

Android continues to accept the earlier v1 format:

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCP` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Bit 0: touchscreen active; other bits reserved |
| 6 | 2 | Sequence | Unsigned 16-bit sequence number |
| 8 | 4 | Buttons | Unsigned 32-bit bit field; bits 12–31 are reserved in v1 |
| 12 | 2 | Circle Pad X | Signed 16-bit value |
| 14 | 2 | Circle Pad Y | Signed 16-bit value |
| 16 | 2 | Touch X | Unsigned 16-bit coordinate |
| 18 | 2 | Touch Y | Unsigned 16-bit coordinate |

In v1, right stick and trigger values are treated as neutral by Android. The current 3DS sender does not emit v1.

## Receiver acknowledgement: `3DCA` v1 (8 bytes)

The acknowledgement format is unchanged for both input packet versions.

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Reserved | `0` |
| 6 | 2 | Sequence | Sequence of the accepted input packet |

The Android receiver responds to the UDP source address and source port of every valid, accepted `3DCP` datagram. The 3DS checks the acknowledgement's sender and sequence age before showing the receiver as connected.

## Network behavior and security

The sender and receiver must be able to communicate directly over the same local network. Guest network isolation and hotspot client isolation can prevent packet or acknowledgement delivery. No cloud relay or Internet service is part of this protocol.

Android filters duplicate and out-of-order sequence values per sender endpoint (source IPv4 address and UDP source port). A changed endpoint starts a new sender session immediately; if the same endpoint is reused after more than 1.8 seconds without an accepted packet, Android also resets the sequence window. This allows the receiver to recover when the 3DS homebrew restarts and its UDP source port changes.

Packets are not encrypted or authenticated. Another device able to reach the UDP receiver could forge controller input. Use WAWIctrl only on a trusted local network.
