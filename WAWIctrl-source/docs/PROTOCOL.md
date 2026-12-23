# WAWIctrl 3DCP protocol

All multi-byte integers are big-endian. The Nintendo 3DS sender transmits the current 3DCP v4 packet when controller state changes. Relative touchpad movement and clicks are sent as events; unchanged state is kept alive periodically. The default destination port is UDP `4950`.

## Packet versions

| Version | Size | Compatibility |
|---|---:|---|
| v1 | 20 bytes | Original buttons, Circle Pad and touchscreen coordinates |
| v2 | 26 bytes | Adds right-stick axes and analog/digital L2/R2 |
| v3 | 44 bytes | Legacy extension; receivers accept it but ignore its final 12 bytes |
| v4 | 32 bytes | Current format; source flags and relative touchpad data, with no motion-sensor payload |

Receivers continue to accept v1 and v2. They also accept legacy v3 datagrams for compatibility. New senders emit v4 only.

## 3DCP v4 layout

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCP` |
| 4 | 1 | Version | `4` |
| 5 | 1 | Flags | Bit 0: touchscreen active; bit 1: L2 digital mode; bit 2: R2 digital mode; bit 3: L2 pressed; bit 4: R2 pressed; bits 5–7 reserved |
| 6 | 2 | Sequence | Unsigned 16-bit sequence number |
| 8 | 4 | Buttons | Unsigned 32-bit controller-button bitmask |
| 12 | 2 | Circle Pad X | Signed 16-bit axis |
| 14 | 2 | Circle Pad Y | Signed 16-bit axis |
| 16 | 2 | Touch X | Unsigned 16-bit touchscreen coordinate |
| 18 | 2 | Touch Y | Unsigned 16-bit touchscreen coordinate |
| 20 | 2 | Right stick X | Signed 16-bit axis; New 3DS C-stick is sent here |
| 22 | 2 | Right stick Y | Signed 16-bit axis; New 3DS C-stick is sent here |
| 24 | 1 | L2 | Unsigned analog value, 0–255 |
| 25 | 1 | R2 | Unsigned analog value, 0–255 |
| 26 | 1 | Source flags | Bit 2: physical controls enabled; bit 3: touchscreen controls enabled; bit 4: New 3DS controls enabled; other bits reserved |
| 27 | 1 | Touchpad flags | Bit 0: touchpad contact; bit 1: left click; bit 2: right click; other bits reserved |
| 28 | 2 | Mouse delta X | Signed 16-bit relative movement |
| 30 | 2 | Mouse delta Y | Signed 16-bit relative movement |

The 3DS touchscreen layout can provide a virtual right stick and trigger values. On New Nintendo 3DS hardware, the physical C-stick supplies the right-stick axes when active. The additional ZL and ZR buttons are independent remappable physical sources; their factory mappings are digital L2 and R2. The New 3DS input-source switch enables or disables the C-stick and ZL/ZR together without disabling the regular physical controls or touchscreen controls.

The receiver maps the right-stick axes and trigger values through the same controller paths used by the virtual touchscreen controls. Desktop gamepad backends expose these as the right stick and L2/R2; Android HID exposes the corresponding standard gamepad axes and buttons. Relative touchpad movement is delivered through a separate mouse device and scaled by the user's touchpad-sensitivity setting.

## Button bit assignments

| Bit | Input |
|---:|---|
| 0–7 | A, B, X, Y, L, R, Start, Select |
| 8–11 | Up, Down, Left, Right |
| 12–13 | L3, R3 |
| 14–17 | Macro 1–4 |
| 18 | Guide/Home |

Physical button remapping can direct a source to the standard button bits, L3/R3, a macro, Guide/Home, or digital L2/R2. The 3DS saves remaps to its configuration file. Existing version-1 remap files are migrated by preserving their original twelve mappings and adding the default New 3DS trigger mappings.

## ACK 3DCA v1

The receiver replies to a valid packet with an eight-byte ACK:

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Reserved, zero |
| 6 | 2 | Sequence | Sequence number being acknowledged |

The sender validates the ACK magic, version, sender address, sender port and sequence window before marking the receiver connected.
