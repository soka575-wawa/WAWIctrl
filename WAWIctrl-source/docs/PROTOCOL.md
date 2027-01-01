# WAWIctrl 3DCP protocol

All multi-byte integers are big-endian. The Nintendo 3DS sender transmits the current 3DCP v5 packet when controller state changes. Relative touchpad movement and clicks are sent as events; unchanged state is kept alive periodically. The default destination port is UDP `4950`.

## Packet versions

| Version | Size | Compatibility |
|---|---:|---|
| v1 | 20 bytes | Original buttons, Circle Pad and touchscreen coordinates |
| v2 | 26 bytes | Adds right-stick axes and analog/digital L2/R2 |
| v4 | 32 bytes | Legacy touchpad and input-source format |
| v5 | 37 bytes | Current format; v4 fields plus raw New 3DS C-stick and ZL/ZR state. No motion-sensor fields. |

Receivers support v1, v2 and v4 as well as the current v5 format. New senders emit v5; v4 remains accepted for older builds.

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
| 20 | 2 | Right stick X | Signed 16-bit effective axis; New 3DS C-stick is used when active |
| 22 | 2 | Right stick Y | Signed 16-bit effective axis; New 3DS C-stick is used when active |
| 24 | 1 | L2 | Unsigned analog value, 0–255 |
| 25 | 1 | R2 | Unsigned analog value, 0–255 |
| 26 | 1 | Source flags | Bit 2: physical controls enabled; bit 3: touchscreen controls enabled; bit 4: New 3DS controls enabled; other bits reserved |
| 27 | 1 | Touchpad flags | Bit 0: touchpad contact; bit 1: left click; bit 2: right click; bits 3–7 reserved in v4 |
| 28 | 2 | Mouse delta X | Signed 16-bit relative movement |
| 30 | 2 | Mouse delta Y | Signed 16-bit relative movement |

The 3DS touchscreen layout can provide a virtual right stick and trigger values. On New Nintendo 3DS hardware, the physical C-stick supplies the right-stick axes when active. The additional ZL and ZR buttons are independent remappable physical sources; their factory mappings are digital L2 and R2. The New 3DS input-source switch enables or disables the C-stick and ZL/ZR together without disabling the regular physical controls or touchscreen controls.

The receiver maps the right-stick axes and trigger values through the same controller paths used by the virtual touchscreen controls. Desktop gamepad backends expose these as the right stick and L2/R2; Android HID exposes the corresponding standard gamepad axes and buttons. Relative touchpad movement is delivered through a separate mouse device and scaled by the user's touchpad-sensitivity setting.

## 3DCP v5 extension

The first 32 bytes retain the v4 layout and meanings. The final five bytes report the New 3DS physical source independently of the effective right-stick and remapped button outputs.

In v5, touchpad flag bit 3 means the left mouse button is held and bit 4 means the right mouse button is held. These flags remain reserved in v4. A receiver keeps the corresponding OS mouse button down while the flag is set and releases it when the flag clears; a quick second tap still produces the existing double-click pulse. Relative touchpad movement is delivered through a separate mouse device and scaled by the user's touchpad-sensitivity setting. A second tap held or moved starts tap-drag; a quick second tap remains a double-click pulse.

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 32 | 2 | New 3DS C-stick X | Signed 16-bit raw physical C-stick value; zero when unavailable or disabled |
| 34 | 2 | New 3DS C-stick Y | Signed 16-bit raw physical C-stick value; zero when unavailable or disabled |
| 36 | 1 | New 3DS button flags | Bit 0: physical ZL pressed; bit 1: physical ZR pressed; bits 2–7 reserved |

The receiver can display the physical C-stick and ZL/ZR state while the standard right-stick and button mask continue to carry effective, possibly remapped controller controls. A software compatibility override on an original 3DS exposes the New 3DS source and remapping configuration, but cannot provide physical controls that the hardware does not contain.

## Button bit assignments

| Bit | Input |
|---:|---|
| 0–7 | A, B, X, Y, L, R, Start, Select |
| 8–11 | Up, Down, Left, Right |
| 12–13 | L3, R3 |
| 14–17 | Macro 1–4 |
| 18 | Guide/Home |

Physical button remapping can direct a source to the standard button bits, L3/R3, a macro, Guide/Home, or digital L2/R2. The 3DS saves remaps to its configuration file. Existing version-1 remap files are migrated by preserving their original twelve mappings and adding the default New 3DS trigger mappings.

## Receiver discovery 3DCD/3DCR v1

Discovery is initiated by the 3DS from the Network settings page. It uses the same configured UDP port as 3DCP (default `4950`), so receivers do not need an additional listening port or firewall rule. The 3DS enumerates the usable host addresses in its local IPv4 subnet and sends the 14-byte request to each address as a unicast UDP datagram. It skips its own address and uses a temporary UDP socket separate from the controller/ACK socket, bound to a dedicated fixed local UDP port (starting at `4951`; up to eight consecutive ports are tried if occupied). The fixed source port is intentional: some 3DS SOC environments do not reliably deliver replies to sockets using an automatically assigned ephemeral port. The first pass uses unicast probes, so Desktop can receive discovery while bound to one selected local interface. If the unicast scan returns no receivers, the 3DS retries with one directed subnet-broadcast pass (`SO_BROADCAST`) as a fallback; access points may suppress that fallback. Both passes use the same receiver UDP port and fixed 3DS source port.

The automatic scan is deliberately bounded to subnets with no more than 1022 usable host addresses (up to a /22). Invalid netmasks and larger subnets are not scanned; the manual IP/port fields remain available. Probing a closed UDP port can produce ICMP errors, which the 3DS treats as an expected response from a non-receiver rather than aborting the scan.

**Request (14 bytes):**

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCD` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Reserved, zero |
| 6 | 8 | Nonce | Opaque request token echoed by the response |

**Response (48 bytes):**

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCR` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Platform | `1` Android, `2` Windows, `3` Linux |
| 6 | 2 | UDP port | Receiver's active 3DCP listening port, unsigned big-endian |
| 8 | 8 | Nonce | Must exactly match the request |
| 16 | 32 | Name | ASCII receiver label, null-padded; max 31 characters |

A receiver replies by unicast to the source IP and fixed local UDP port of the request, using its active UDP socket. The 3DS accepts only a response with the expected size, magic, version, supported platform, matching nonce, and source UDP port equal to the advertised receiver port. Duplicate IP/port pairs are collapsed. One result is selected automatically; multiple results are shown for explicit selection. The manual IP/port controls remain available. Android listens on all IPv4 interfaces; Desktop responds on the selected interface when the probe targets that interface's address. Selecting **All interfaces (0.0.0.0)** is optional and also allows controller packets on every IPv4 interface. Access-point client isolation or firewall rules can still block peer-to-peer UDP traffic; a failed scan does not prove that direct-IP connectivity is unavailable.

## Motion stream 3DMS v1

Motion samples use a separate UDP datagram with magic `3DMS`; they are not appended to 3DCP v5. The 3DS batches up to 12 timestamped accelerometer/gyroscope samples per datagram and sends the stream to the configured receiver on the local UDP controller port (default `4950`). Sequence numbers are independent 16-bit values and wrap at 65535.

All multi-byte fields are unsigned or signed big-endian as shown below. The fixed header is 14 bytes; each sample is 15 bytes. The total datagram length must equal `14 + count × 15` (maximum 194 bytes).

**Header (14 bytes):**

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DMS` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Sample count | 1–12 samples |
| 6 | 2 | Sequence | Unsigned 16-bit motion sequence |
| 8 | 2 | Flags | Bit 0: accelerometer enabled; bit 1: gyroscope enabled; bit 2: gyroscope calibrated; bit 3: accelerometer calibrated; bits 4–15 reserved and must be zero |
| 10 | 2 | Accelerometer scale | `accel_raw_per_g`: raw counts per g; must be nonzero |
| 12 | 2 | Gyroscope scale | `gyro_raw_per_dps_x1000`: raw counts per degree/second, multiplied by 1000; must be nonzero |

**Each sample (15 bytes):**

| Sample offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 8 | Timestamp | Unsigned monotonic timestamp in microseconds from the 3DS system clock |
| 8 | 1 | Sensor type | `1` accelerometer; `2` gyroscope |
| 9 | 2 | X | Signed 16-bit raw sample |
| 11 | 2 | Y | Signed 16-bit raw sample |
| 13 | 2 | Z | Signed 16-bit raw sample |

Consumers convert calibrated samples using `acceleration_g = raw / accel_raw_per_g` and `angular_velocity_dps = raw × 1000 / gyro_raw_per_dps_x1000`. Accelerometer and gyro flags are independent. A calibrated flag cannot be set unless its sensor is enabled. Every sample type in the batch must be enabled and calibrated; unknown types, reserved flag bits, zero scales, invalid counts or incorrect datagram lengths are rejected.

3DMS is a plain local UDP stream, not encryption or authentication. Android and Desktop can map the decoded data to ordinary controller, D-pad, mouse or configured accessibility-touch inputs. On Android, the companion-app broadcast is a separate application contract; 3DMS does not register global Android `SensorManager` sensors.

## ACK 3DCA v1

The receiver replies to a valid packet with an eight-byte ACK:

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Reserved, zero |
| 6 | 2 | Sequence | Sequence number being acknowledged |

The sender validates the ACK magic, version, sender address, sender port and sequence window before marking the receiver connected.
