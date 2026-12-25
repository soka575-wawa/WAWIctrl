#!/usr/bin/env python3
"""Diagnostic UDP receiver for WAWIctrl for 3DS (3DCP v1, v2, v4 and v5)."""

import argparse
import os
import platform
import socket
import struct
import sys
import time
from collections import Counter, deque
from datetime import datetime, timezone
from typing import NamedTuple

PACKET_V1 = struct.Struct(">4sBBHIhhHH")
PACKET_V2 = struct.Struct(">4sBBHIhhHHhhBB")
PACKET_V4 = struct.Struct(">4sBBHIhhHHhhBBBBhh")
PACKET_V5 = struct.Struct(">4sBBHIhhHHhhBBBBhhhhB")
ACK = struct.Struct(">4sBBH")
DISCOVERY_REQUEST = struct.Struct(">4sBB8s")
DISCOVERY_RESPONSE_MAGIC = b"3DCR"
PORT_DEFAULT = 4950

BUTTONS = [
    (0, "A"), (1, "B"), (2, "X"), (3, "Y"),
    (4, "L"), (5, "R"), (6, "START"), (7, "SELECT"),
    (8, "UP"), (9, "DOWN"), (10, "LEFT"), (11, "RIGHT"),
    (12, "L3"), (13, "R3"), (14, "M1"), (15, "M2"),
    (16, "M3"), (17, "M4"),
]


class DecodedPacket(NamedTuple):
    protocol_version: int
    sequence: int
    pressed: list[str]
    circle_x: int
    circle_y: int
    touch_active: bool
    touch_x: int
    touch_y: int
    right_stick_x: int
    right_stick_y: int
    left_trigger: int
    right_trigger: int
    left_trigger_digital: bool
    right_trigger_digital: bool
    left_trigger_pressed: bool
    right_trigger_pressed: bool
    new3ds_inputs_enabled: bool
    physical_enabled: bool
    touchscreen_enabled: bool
    touchpad_contact: bool
    mouse_dx: int
    mouse_dy: int
    mouse_left_click: bool
    mouse_right_click: bool
    new3ds_cstick_x: int = 0
    new3ds_cstick_y: int = 0
    new3ds_zl_pressed: bool = False
    new3ds_zr_pressed: bool = False
    mouse_left_held: bool = False
    mouse_right_held: bool = False
    mouse_left_held: bool = False
    mouse_right_held: bool = False


def encode_ack(sequence: int) -> bytes:
    """Build the 3DCA v1 acknowledgement used by the 3DS connection indicator."""
    return ACK.pack(b"3DCA", 1, 0, sequence & 0xFFFF)


def encode_discovery_response(data: bytes, port: int) -> bytes | None:
    """Reply to a valid 3DCD v1 request; otherwise return None."""
    if len(data) != DISCOVERY_REQUEST.size:
        return None
    magic, version, flags, nonce = DISCOVERY_REQUEST.unpack(data)
    if magic != b"3DCD" or version != 1 or flags != 0:
        return None
    name = b"WAWIctrl Python diagnostic"
    return struct.pack(">4sBBH8s32s", DISCOVERY_RESPONSE_MAGIC, 1, 3, port, nonce,
                       name[:31].ljust(32, bytes(1)))



def reply_to_discovery(sock: socket.socket, data: bytes, address, port: int) -> bool:
    """Reply to a discovery request using the active receiver socket."""
    response = encode_discovery_response(data, port)
    if response is None:
        return False
    sock.sendto(response, address)
    return True


def decode(data: bytes) -> DecodedPacket | None:
    """Decode 3DCP v1/v2/v4/v5 datagrams."""
    new3ds_cstick_x = new3ds_cstick_y = 0
    new3ds_zl_pressed = new3ds_zr_pressed = False
    if len(data) == PACKET_V1.size:
        magic, version, flags, sequence, buttons, cx, cy, tx, ty = PACKET_V1.unpack(data)
        if magic != b"3DCP" or version != 1:
            return None
        right_x = right_y = left_trigger = right_trigger = 0
        left_digital = right_digital = False
        left_pressed = right_pressed = False
    elif len(data) == PACKET_V2.size:
        (
            magic, version, flags, sequence, buttons, cx, cy, tx, ty,
            right_x, right_y, left_trigger, right_trigger,
        ) = PACKET_V2.unpack(data)
        if magic != b"3DCP" or version != 2:
            return None
        left_digital = bool(flags & (1 << 1))
        right_digital = bool(flags & (1 << 2))
        left_pressed = bool(flags & (1 << 3))
        right_pressed = bool(flags & (1 << 4))
    elif len(data) in (PACKET_V4.size, PACKET_V5.size):
        packet_struct = PACKET_V4 if len(data) == PACKET_V4.size else PACKET_V5
        values = packet_struct.unpack(data)
        (
            magic, version, flags, sequence, buttons, cx, cy, tx, ty,
            right_x, right_y, left_trigger, right_trigger,
            source_flags, touchpad_flags, mouse_dx, mouse_dy,
        ) = values[:17]
        expected_version = 4 if len(data) == PACKET_V4.size else 5
        if magic != b"3DCP" or version != expected_version:
            return None
        if version == 5:
            new3ds_cstick_x, new3ds_cstick_y, new3ds_button_flags = values[17:20]
            new3ds_zl_pressed = bool(new3ds_button_flags & 1)
            new3ds_zr_pressed = bool(new3ds_button_flags & 2)
        left_digital = bool(flags & (1 << 1))
        right_digital = bool(flags & (1 << 2))
        left_pressed = bool(flags & (1 << 3))
        right_pressed = bool(flags & (1 << 4))
        new3ds_inputs_enabled = version >= 4 and bool(source_flags & (1 << 4))
        physical_enabled = bool(source_flags & (1 << 2))
        touchscreen_enabled = bool(source_flags & (1 << 3))
        touchpad_contact = bool(touchpad_flags & 1)
        mouse_left_click = bool(touchpad_flags & 2)
        mouse_right_click = bool(touchpad_flags & 4)
        mouse_left_held = bool(touchpad_flags & 8)
        mouse_right_held = bool(touchpad_flags & 16)
        mouse_left_held = bool(touchpad_flags & 8)
        mouse_right_held = bool(touchpad_flags & 16)
    else:
        return None

    if version < 3:
        new3ds_inputs_enabled = False
        physical_enabled = touchscreen_enabled = True
        touchpad_contact = mouse_left_click = mouse_right_click = False
    mouse_left_held = mouse_right_held = False
        mouse_left_held = mouse_right_held = False
    mouse_left_held = mouse_right_held = False
        mouse_dx = mouse_dy = 0

    pressed = [name for bit, name in BUTTONS if buttons & (1 << bit)]
    return DecodedPacket(
        version,
        sequence,
        pressed,
        cx,
        cy,
        bool(flags & 1),
        tx,
        ty,
        right_x,
        right_y,
        left_trigger,
        right_trigger,
        left_digital,
        right_digital,
        left_pressed,
        right_pressed,
        new3ds_inputs_enabled, physical_enabled, touchscreen_enabled,
        touchpad_contact, mouse_dx, mouse_dy, mouse_left_click, mouse_right_click,
        new3ds_cstick_x, new3ds_cstick_y, new3ds_zl_pressed, new3ds_zr_pressed,
        mouse_left_held, mouse_right_held,
    )


def describe_trigger(analog_value: int, digital_mode: bool, digital_pressed: bool) -> str:
    if digital_mode:
        return "D:ON" if digital_pressed else "D:OFF"
    return f"A:{analog_value:03d}"


def invalid_datagram_reason(data: bytes) -> str:
    """Return a stable reason code for a datagram rejected by decode()."""
    if len(data) < 5:
        return "too_short"
    if data[:4] != b"3DCP":
        return "bad_magic"
    expected_sizes = {1: PACKET_V1.size, 2: PACKET_V2.size, 4: PACKET_V4.size, 5: PACKET_V5.size}
    expected = expected_sizes.get(data[4])
    if expected is None:
        return f"unsupported_version_{data[4]}"
    if len(data) != expected:
        return f"wrong_size_v{data[4]}"
    return "invalid_packet"


class ReceiverDiagnostics:
    """Accumulates receiver metrics; exported reports intentionally omit sender addresses."""

    CONNECTION_TIMEOUT_SECONDS = 1.8
    RATE_WINDOW_SECONDS = 1.0
    MAX_INTERVAL_SAMPLES = 64
    MAX_EVENTS = 12

    def __init__(self, port: int, bind_address: str = "0.0.0.0") -> None:
        self.port = int(port)
        self.bind_address = str(bind_address)
        self.started_at = time.monotonic()
        self.started_utc = datetime.now(timezone.utc).isoformat(timespec="seconds")
        self.listening = False
        self.socket_error: str | None = None
        self.received_datagrams = 0
        self.valid_packets = 0
        self.stale_packets = 0
        self.invalid_packets = 0
        self.invalid_reasons: Counter[str] = Counter()
        self.ack_sent = 0
        self.ack_errors = 0
        self.last_ack_error: str | None = None
        self.duplicate_sequences = 0
        self.out_of_order_sequences = 0
        self.estimated_lost_packets = 0
        self.sequence_progress_packets = 0
        self.sequence_sessions = 0
        self.state_changes = 0
        self.unchanged_packets = 0
        self.protocol_counts: Counter[int] = Counter()
        self.last_datagram_at: float | None = None
        self.last_packet_at: float | None = None
        self.last_sequence: int | None = None
        self._sequence_baseline: int | None = None
        self._last_sender: tuple[str, int] | None = None
        self._last_packet: DecodedPacket | None = None
        self._last_state: DecodedPacket | None = None
        self._packet_times: deque[float] = deque()
        self._intervals: deque[float] = deque(maxlen=self.MAX_INTERVAL_SAMPLES)
        self._events: deque[str] = deque(maxlen=self.MAX_EVENTS)

    def _event(self, message: str, now: float | None = None) -> None:
        elapsed = max(0, int((time.monotonic() if now is None else now) - self.started_at))
        self._events.append(f"+{elapsed}s | {message[:180]}")

    def record_socket_listening(self) -> None:
        self.listening = True
        self.socket_error = None
        self._event(f"UDP socket bound on {self.port}; bind address redacted")

    def record_socket_error(self, error: BaseException) -> None:
        self.listening = False
        self.socket_error = f"{type(error).__name__}: {error}".replace(self.bind_address, "[redacted]")[:240]
        self._event(f"UDP socket error: {self.socket_error}")

    def record_datagram(self, now: float) -> None:
        self.received_datagrams += 1
        self.last_datagram_at = now

    def record_invalid_packet(self, reason: str) -> None:
        self.invalid_packets += 1
        self.invalid_reasons[reason] += 1
        self._event(f"Rejected datagram: {reason}")

    def record_packet(self, packet: DecodedPacket, now: float, sender: tuple[str, int]) -> None:
        new_session = (
            self._last_sender != sender
            or self.last_packet_at is None
            or now - self.last_packet_at > self.CONNECTION_TIMEOUT_SECONDS
        )
        if new_session:
            self.sequence_sessions += 1
            self._sequence_baseline = packet.sequence
            self._intervals.clear()
            self._last_state = None
            self._event("New sender session; sequence and timing window reset", now)
            self.sequence_progress_packets += 1
        else:
            previous = self._sequence_baseline
            delta = (packet.sequence - previous) & 0xFFFF if previous is not None else 1
            if delta == 0:
                self.stale_packets += 1
                self.duplicate_sequences += 1
                self._event("Duplicate sequence received", now)
                return
            if delta >= 0x8000:
                self.stale_packets += 1
                self.out_of_order_sequences += 1
                self._event("Out-of-order sequence received", now)
                return

            self.estimated_lost_packets += max(0, delta - 1)
            self.sequence_progress_packets += 1
            if self.last_packet_at is not None:
                self._intervals.append(max(0.0, (now - self.last_packet_at) * 1000.0))
            self._sequence_baseline = packet.sequence

        self.valid_packets += 1
        self.protocol_counts[packet.protocol_version] += 1
        previous_state = self._last_state
        state = packet._replace(sequence=0)
        if previous_state is None or state != previous_state:
            self.state_changes += 1
        else:
            self.unchanged_packets += 1

        self._last_sender = sender
        self.last_sequence = packet.sequence
        self.last_packet_at = now
        self._last_packet = packet
        self._last_state = state
        self._packet_times.append(now)
        self._trim_packet_times(now)

    def record_ack_success(self) -> None:
        self.ack_sent += 1

    def record_ack_error(self, error: BaseException | str) -> None:
        self.ack_errors += 1
        self.last_ack_error = str(error)[:200]
        self._event(f"ACK send failed: {self.last_ack_error}")

    def _trim_packet_times(self, now: float) -> None:
        while self._packet_times and now - self._packet_times[0] > self.RATE_WINDOW_SECONDS:
            self._packet_times.popleft()

    def report(self, now: float | None = None) -> str:
        current = time.monotonic() if now is None else now
        self._trim_packet_times(current)
        uptime = max(0.0, current - self.started_at)
        datagram_age = None if self.last_datagram_at is None else max(0.0, current - self.last_datagram_at)
        packet_age = None if self.last_packet_at is None else max(0.0, current - self.last_packet_at)
        connected = self.listening and packet_age is not None and packet_age <= self.CONNECTION_TIMEOUT_SECONDS
        average = sum(self._intervals) / len(self._intervals) if self._intervals else 0.0
        jitter = (
            sum(abs(value - average) for value in self._intervals) / len(self._intervals)
            if self._intervals else 0.0
        )
        loss_denominator = self.sequence_progress_packets + self.estimated_lost_packets
        loss = (
            100.0 * self.estimated_lost_packets / loss_denominator
            if loss_denominator else 0.0
        )
        packet = self._last_packet
        invalid_reasons = ", ".join(
            f"{reason}={count}" for reason, count in sorted(self.invalid_reasons.items())
        ) or "none"
        if self.bind_address in ("0.0.0.0", ""):
            bind_scope = "all IPv4 interfaces (0.0.0.0)"
        elif self.bind_address == "127.0.0.1":
            bind_scope = "loopback only (127.0.0.1)"
        else:
            bind_scope = "specific local IPv4 interface (address redacted)"
        protocol_counts = ", ".join(
            f"v{version}={self.protocol_counts[version]}" for version in (1, 2, 4, 5)
        )
        if packet is None:
            input_rows = ["Last controller state: n/a (no valid packet received)"]
        else:
            left = describe_trigger(packet.left_trigger, packet.left_trigger_digital, packet.left_trigger_pressed)
            right = describe_trigger(packet.right_trigger, packet.right_trigger_digital, packet.right_trigger_pressed)
            touch = f"{packet.touch_x},{packet.touch_y}" if packet.touch_active else "inactive"
            input_rows = [
                f"Protocol version: {packet.protocol_version}",
                f"Last sequence: {packet.sequence}",
                f"Buttons: {','.join(packet.pressed) if packet.pressed else 'none'}",
                f"Circle Pad: {packet.circle_x},{packet.circle_y}",
                f"Right stick: {packet.right_stick_x},{packet.right_stick_y}",
                f"L2/R2: {left} / {right}",
                f"Input sources enabled: physical={packet.physical_enabled}, touchscreen={packet.touchscreen_enabled}, New3DS={packet.new3ds_inputs_enabled}",
                f"New 3DS C-stick: {packet.new3ds_cstick_x},{packet.new3ds_cstick_y}",
                f"New 3DS ZL/ZR: {packet.new3ds_zl_pressed}/{packet.new3ds_zr_pressed}",
                f"Touch: {packet.touch_active} ({touch})",
                f"Touchpad: contact={packet.touchpad_contact}, mouse_delta={packet.mouse_dx},{packet.mouse_dy}, clicks={packet.mouse_left_click}/{packet.mouse_right_click}",
            ]

        rows = [
            "WAWIctrl standalone UDP receiver diagnostics",
            f"Report time UTC: {datetime.now(timezone.utc).isoformat(timespec='seconds')}",
            f"Receiver start UTC: {self.started_utc}",
            f"Receiver uptime seconds: {uptime:.1f}",
            f"Host OS: {platform.platform()}",
            f"Machine architecture: {platform.machine() or 'unknown'}",
            f"Python version: {platform.python_version()}",
            f"UDP bind scope: {bind_scope}",
            f"UDP port: {self.port}",
            f"Socket listening: {self.listening}",
            f"Socket error: {self.socket_error or 'none'}",
            f"Connected (valid packet within {self.CONNECTION_TIMEOUT_SECONDS:.1f}s): {connected}",
            f"Age since last UDP datagram ms: {datagram_age * 1000:.0f}" if datagram_age is not None else "Age since last UDP datagram ms: n/a",
            f"Age since last valid sequence ms: {packet_age * 1000:.0f}" if packet_age is not None else "Age since last valid sequence ms: n/a",
            f"Datagrams received: {self.received_datagrams}",
            f"Valid 3DCP packets: {self.valid_packets}",
            f"Invalid datagrams: {self.invalid_packets}",
            f"Invalid reasons: {invalid_reasons}",
            f"Stale packets (duplicate/out-of-order): {self.stale_packets}",
            f"Protocol versions: {protocol_counts}",
            f"ACK packets sent: {self.ack_sent}",
            f"ACK send errors: {self.ack_errors}",
            f"Last ACK error: {self.last_ack_error or 'none'}",
            f"Duplicate sequences: {self.duplicate_sequences}",
            f"Out-of-order sequences: {self.out_of_order_sequences}",
            f"Estimated missing sequence numbers: {self.estimated_lost_packets} ({loss:.1f}%)",
            "Note: packet loss is estimated from forward 16-bit sequence gaps; it is not an RF/Wi-Fi layer measurement.",
            f"Packets per second (rolling 1s): {len(self._packet_times)}",
            f"Average packet interval ms (last {len(self._intervals)} samples): {average:.2f}",
            f"Interval jitter ms (mean absolute deviation): {jitter:.2f}",
            f"Sequence sessions: {self.sequence_sessions}",
            f"Controller state changes: {self.state_changes}",
            f"Unchanged controller packets: {self.unchanged_packets}",
            *input_rows,
            "Recent events:",
            *(list(self._events) or ["none"]),
            "RTT: unavailable; 3DCA v1 only echoes the packet sequence and carries no round-trip timestamp.",
            "Privacy: sender IP/UDP port, specific local IP, MAC address and Wi-Fi network name are omitted.",
        ]
        return "\n".join(rows)


def main():
    parser = argparse.ArgumentParser(description="Escucha paquetes de WAWIctrl for 3DS")
    parser.add_argument("--port", type=int, default=PORT_DEFAULT)
    parser.add_argument("--bind", default="0.0.0.0", help="Direccion local IPv4 (por defecto, todas las interfaces)")
    parser.add_argument("--report-file", help="Guarda el informe de diagnostico en esta ruta al salir")
    args = parser.parse_args()
    if not 1024 <= args.port <= 65535:
        parser.error("--port debe estar entre 1024 y 65535")
    if not args.bind:
        parser.error("--bind no puede estar vacio")

    diagnostics = ReceiverDiagnostics(args.port, args.bind)
    sock = None
    current_line = "Esperando paquetes UDP..."
    last_draw = 0.0

    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind((args.bind, args.port))
        sock.settimeout(0.25)
        diagnostics.record_socket_listening()

        print(f"Escuchando UDP en {args.bind}:{args.port}")
        print("Enciende WAWIctrl for 3DS en la consola. Ctrl+C para salir.")
        if args.report_file:
            print(f"El informe se guardara en: {args.report_file}")
        print()

        while True:
            try:
                data, address = sock.recvfrom(65535)
            except socket.timeout:
                now = time.monotonic()
                if diagnostics.last_datagram_at is None:
                    current_line = "Esperando paquetes UDP..."
                elif now - diagnostics.last_datagram_at > 1.0:
                    current_line = "SIN DATOS: no llegan datagramas UDP (IP, Wi-Fi o firewall)"
                elif diagnostics.last_packet_at is None and diagnostics.invalid_packets:
                    current_line = "UDP recibe datagramas, pero ninguno tiene un formato 3DCP valido"
            else:
                try:
                    if reply_to_discovery(sock, data, address, args.port):
                        continue
                except OSError as error:
                    diagnostics.record_ack_error(f"Discovery reply failed: {type(error).__name__}: {error}")
                    continue

                now = time.monotonic()
                diagnostics.record_datagram(now)
                decoded = decode(data)
                if decoded is None:
                    reason = invalid_datagram_reason(data)
                    diagnostics.record_invalid_packet(reason)
                    current_line = (
                        f"UDP:{diagnostics.received_datagrams} validos:{diagnostics.valid_packets} "
                        f"invalidos:{diagnostics.invalid_packets} ({reason})"
                    )
                else:
                    diagnostics.record_packet(decoded, now, address)
                    try:
                        sent = sock.sendto(encode_ack(decoded.sequence), address)
                        if sent == ACK.size:
                            diagnostics.record_ack_success()
                        else:
                            diagnostics.record_ack_error(f"ACK incompleto: {sent}/{ACK.size} bytes")
                    except OSError as error:
                        diagnostics.record_ack_error(f"{type(error).__name__}: {error}")

                    keys = ",".join(decoded.pressed) if decoded.pressed else "ninguno"
                    touch_text = f"{decoded.touch_x},{decoded.touch_y}" if decoded.touch_active else "no"
                    current_line = (
                        f"3DCP v{decoded.protocol_version} {address[0]} | "
                        f"UDP:{diagnostics.received_datagrams} validos:{diagnostics.valid_packets} "
                        f"seq:{decoded.sequence:5d} | botones:[{keys}] | "
                        f"pad:{decoded.circle_x:4d},{decoded.circle_y:4d} | touch:{touch_text}"
                    )
                    if decoded.protocol_version >= 2:
                        current_line += (
                            f" | RS:{decoded.right_stick_x:4d},{decoded.right_stick_y:4d}"
                            f" L2:{describe_trigger(decoded.left_trigger, decoded.left_trigger_digital, decoded.left_trigger_pressed)}"
                            f" R2:{describe_trigger(decoded.right_trigger, decoded.right_trigger_digital, decoded.right_trigger_pressed)}"
                        )
                    if decoded.protocol_version >= 4:
                        current_line += (
                            f" | MOUSE:{decoded.mouse_dx},{decoded.mouse_dy}"
                            f" CLICK:{int(decoded.mouse_left_click)}/{int(decoded.mouse_right_click)}"
                        )
                    if decoded.new3ds_inputs_enabled:
                        current_line += " | NEW 3DS INPUTS"
                    if decoded.protocol_version >= 5:
                        current_line += (
                            f" | C-STICK:{decoded.new3ds_cstick_x},{decoded.new3ds_cstick_y}"
                            f" ZL:{int(decoded.new3ds_zl_pressed)} ZR:{int(decoded.new3ds_zr_pressed)}"
                        )

            now = time.monotonic()
            if now - last_draw >= 0.15:
                sys.stdout.write("\r" + current_line[:150].ljust(150))
                sys.stdout.flush()
                last_draw = now

    except KeyboardInterrupt:
        print("\nReceptor cerrado por el usuario.")
    except OSError as error:
        diagnostics.record_socket_error(error)
        print(f"\nError del receptor UDP: {type(error).__name__}: {error}", file=sys.stderr)
    finally:
        diagnostics.listening = False
        if sock is not None:
            sock.close()
        report = diagnostics.report()
        print("\n\n" + report)
        if args.report_file:
            try:
                with open(args.report_file, "w", encoding="utf-8", newline="\n") as report_file:
                    report_file.write(report + "\n")
                print(f"\nInforme guardado en {args.report_file}")
            except OSError as error:
                print(f"\nNo se pudo guardar el informe: {type(error).__name__}: {error}", file=sys.stderr)


if __name__ == "__main__":
    main()
