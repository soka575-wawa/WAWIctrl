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

Discovery is initiated by the 3DS from the Network settings page. It uses the same configured UDP port as 3DCP (default `4950`), so receivers do not need an additional listening port or firewall rule. The 3DS enumerates the usable host addresses in its local IPv4 subnet and sends the 14-byte request to each address as a unicast UDP datagram. It skips its own address and uses a temporary UDP socket separate from the controller/ACK socket, bound to a dedicated fixed local UDP port (starting at `4951`; up to eight consecutive ports are tried if occupied). The fixed source port is intentional: some 3DS SOC environments do not reliably deliver replies to sockets using an automatically assigned ephemeral port. This avoids the `SO_BROADCAST` socket option and means Desktop can receive discovery probes while bound to one specific local interface.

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

## ACK 3DCA v1

The receiver replies to a valid packet with an eight-byte ACK:

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Flags | Reserved, zero |
| 6 | 2 | Sequence | Sequence number being acknowledged |

The sender validates the ACK magic, version, sender address, sender port and sequence window before marking the receiver connected.

## Experimental motion stream 3DMS v1

The motion stream is an independent, best-effort UDP datagram. It uses the receiver's configured UDP port (normally 4950) and does not alter the existing 3DCP v5 controller packet or 3DCA acknowledgement. 3DMS datagrams are not acknowledged or retransmitted; the controller stream keeps priority.

All multibyte fields are unsigned or signed big-endian as specified.

**Header (14 bytes):**

| Offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 4 | Magic | ASCII `3DMS` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Sample count | Number of samples, 1–12 |
| 6 | 2 | Sequence | Per-datagram sequence counter |
| 8 | 2 | Flags | Sensor availability and calibration state |
| 10 | 2 | Accelerometer scale | Measured raw counts per g; provisional fallback until bit 3 is set |
| 12 | 2 | Gyroscope scale | Raw counts per degree/second, multiplied by 1000 |

**Flags:**

| Bit | Name | Meaning |
|---:|---|---|
| 0 | Accelerometer enabled | 3DS HID accelerometer was enabled |
| 1 | Gyroscope enabled | 3DS HID gyroscope was enabled |
| 2 | Gyroscope calibrated | Startup zero-rate bias calibration completed |
| 3 | Accelerometer calibrated | Startup raw-counts-per-g scale calibration completed |
| 4–15 | Reserved | Must be zero |

A sample is valid only when its sensor is enabled and its corresponding calibration flag is set. Receivers must reject samples without that calibration marker rather than interpreting provisional scales.

**Sample (15 bytes each):**

| Relative offset | Size | Field | Description |
|---:|---:|---|---|
| 0 | 8 | Timestamp | Monotonic 3DS sensor timestamp in microseconds |
| 8 | 1 | Sensor type | `1` accelerometer; `2` gyroscope |
| 9 | 2 | X | Signed raw axis value |
| 11 | 2 | Y | Signed raw axis value |
| 13 | 2 | Z | Signed raw axis value |

The packet length must equal `14 + 15 × sample_count`. The maximum datagram is 194 bytes. Samples are sorted by estimated sensor timestamp before batching. Timestamps derive from HID shared-memory sample indices and ARM11 system ticks; they are not wall-clock time.

**Units and startup calibration:**

- Accelerometer: raw integer counts; convert an axis to g with `raw / accel_raw_per_g`. Values include gravity. WAWIctrl estimates the scale from the magnitude `sqrt(x² + y² + z²)` over 100 plausible startup samples and accepts the window only when its coefficient of variation is at most 10%. Unstable windows are discarded and retried. Calibration samples are not transmitted.
- Gyroscope: raw integer counts; convert to degrees/second with `raw × 1000 / gyro_raw_per_dps_x1000`. The first 64 samples estimate the zero-rate bias while the console is held still; those samples are not transmitted.
- Keep the 3DS stationary during startup. Absolute orientation is not provided by the raw gyro/accelerometer pair; gyroscope integration drifts, and no magnetometer-based heading is claimed.

This protocol is experimental. Axis orientation/sign conventions, effective sample rates, jitter and end-to-end game compatibility must still be checked on physical 3DS hardware and each target receiver stack.
