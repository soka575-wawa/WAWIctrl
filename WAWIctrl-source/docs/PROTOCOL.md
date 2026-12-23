# WAWIctrl UDP protocol

All multi-byte integers are big-endian. The Nintendo 3DS sender emits a `3DCP` v3 packet immediately when the controller state changes, including sampled analog, touchpad and motion changes (up to about 60 packets per second during continuous movement). When the state remains unchanged, it sends a keepalive every 250 ms. The default destination port is UDP `4950`.

Android and Desktop receivers accept v1, v2 and v3 input packets for backward compatibility. The current 3DS implementation sends v3. A receiver that only supports v1/v2 rejects v3 because the protocol version and datagram length must match.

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

## Input packet: `3DCP` v3 (44 bytes)

Version 3 preserves the complete v2 payload at offsets 0–25 and appends the input-source state, relative mouse data, gyroscope and accelerometer samples.

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0–25 | 26 | v2 base | Same fields and meanings as `3DCP` v2, including the button bit assignments above |
| 26 | 1 | Source flags | Bit 0: a valid gyroscope sample is available in this packet; bit 1: a valid accelerometer sample is available in this packet; bit 2: physical buttons/Circle Pad forwarding enabled; bit 3: touchscreen-control forwarding enabled; bits 4–7 reserved |
| 27 | 1 | Touchpad flags | Bit 0: touchpad contact; bit 1: left-click pulse; bit 2: right-click pulse; bits 3–7 reserved |
| 28 | 2 | Mouse delta X | Signed 16-bit relative movement since the previous sample |
| 30 | 2 | Mouse delta Y | Signed 16-bit relative movement since the previous sample |
| 32 | 2 | Gyroscope X | Signed 16-bit raw sensor value |
| 34 | 2 | Gyroscope Y | Signed 16-bit raw sensor value |
| 36 | 2 | Gyroscope Z | Signed 16-bit raw sensor value |
| 38 | 2 | Accelerometer X | Signed 16-bit raw sensor value |
| 40 | 2 | Accelerometer Y | Signed 16-bit raw sensor value |
| 42 | 2 | Accelerometer Z | Signed 16-bit raw sensor value |

The six motion values are raw signed samples returned by libctru and remain unchanged in the UDP packet. Android converts acceleration from 512 counts/g to milli-g (10^-3 g) and gyroscope samples from 14.375 raw counts per degree/second to deci-degrees/second (10^-1 degree/s) before constructing the HID reports. A clear gyro/accelerometer source flag means that the sensor is disabled or that no valid sample was available for that packet; its three payload values are zero. The flag is set only when a complete sample was read successfully.

The physical-input source flag controls forwarding of the physical buttons and Circle Pad. The touchscreen source flag controls forwarding of touchscreen virtual controls, including the touchpad. These switches do not disable the 3DS touchscreen or buttons for WAWIctrl's own settings/editor interface.

The touchpad sends relative deltas, not absolute screen coordinates. A short tap produces a left-click pulse; two taps of the same click zone within the double-tap interval produce two distinct pulses. The bottom strip of the touchpad produces right-click pulses. There is no dedicated double-click bit in the wire format: the receiver receives two click pulses. The touchpad's left- and right-click functions can be enabled or disabled independently in the 3DS editor.

Android's Shizuku HID path registers a separate relative mouse and a separate HID Sensor Hub with accelerometer and gyrometer collections; the gamepad is not overloaded with motion axes. Android exposes these virtual devices through SensorManager only if the device firmware includes and enables the dynamic HID sensor HAL, provides access to the HID raw device, and has the corresponding SELinux permissions. Linux IIO/HID-SENSOR sysfs nodes are not required by this Android path. WAWIctrl diagnostics therefore reports both the optional kernel/IIO probe and the actual presence of the named accelerometer and gyroscope in SensorManager. A gamepad appearing in InputManager does not prove that Android published the motion sensors. Windows exposes the samples through the virtual DualShock 4 extended motion report. Linux exposes them through the virtual controller's dedicated motion-sensor interface when the installed vgamepad/evdev stack supports it; the touchpad uses a separate uinput mouse. These are device-level inputs, not a universal sensor API: a game or application must support the relevant controller or sensor interface to consume motion data. In particular, XInput-only games do not automatically gain gyro support.

## Legacy input packet: `3DCP` v1 (20 bytes)

Android and Desktop continue to accept the earlier v1 format:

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

In v1, right stick and trigger values are treated as neutral by Android. The current 3DS sender emits v3, not v1.

## Receiver acknowledgement: `3DCA` v1 (8 bytes)

The acknowledgement format is unchanged for v1, v2 and v3 input packets.

| Offset | Size | Field | Description |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `3DCA` |
| 4 | 1 | Version | `1` |
| 5 | 1 | Reserved | `0` |
| 6 | 2 | Sequence | Sequence of the accepted input packet |

The Android receiver responds to the UDP source address and source port of every valid, accepted `3DCP` datagram. The 3DS checks the acknowledgement's sender and sequence age before showing the receiver as connected.

## Network behavior and security

The sender and receiver must be able to communicate directly over the same local network. Guest network isolation and hotspot client isolation can prevent packet or acknowledgement delivery. No cloud relay or Internet service is part of this protocol.

Android and Desktop filter duplicate and out-of-order sequence values per sender endpoint (source IPv4 address and UDP source port). A changed endpoint starts a new sender session immediately; if the same endpoint is reused after more than 1.8 seconds without an accepted packet, Android also resets the sequence window. This allows the receiver to recover when the 3DS homebrew restarts and its UDP source port changes.

Packets are not encrypted or authenticated. Another device able to reach the UDP receiver could forge controller input. Use WAWIctrl only on a trusted local network.
