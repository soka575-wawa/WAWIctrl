"""Thread-safe, privacy-conscious receiver diagnostics."""

from __future__ import annotations

import os
import platform
import threading
import time
from collections import Counter, deque
from datetime import datetime, timezone
from typing import Any

from . import __version__
from .motion import MOTION_SENSOR_ACCEL, MOTION_SENSOR_GYRO, MotionPacket
from .protocol import BUTTON_NAMES, MACRO_NAMES, ControllerPacket


class Diagnostics:
    def __init__(self) -> None:
        self._lock = threading.RLock()
        self.started_at = time.monotonic()
        self.listening = False
        self.port = 4950
        self.bind_address = "0.0.0.0"
        self.ack_sent_packets = 0
        self.ack_errors = 0
        self.socket_started_at: float | None = None
        self.socket_binds = 0
        self.socket_reopens = 0
        self.socket_retries = 0
        self.received_datagrams = 0
        self.valid_packets = 0
        self.invalid_packets = 0
        self.invalid_packet_reasons: Counter[str] = Counter()
        self.stale_packets = 0
        self.duplicate_sequences = 0
        self.out_of_order_sequences = 0
        self.lost_packets = 0
        self.sequence_progress_packets = 0
        self._sequence_baseline: int | None = None
        self.protocol_versions: Counter[int] = Counter()
        self.state_changes = 0
        self.keepalives = 0
        self.last_packet_at: float | None = None
        self.last_sequence: int | None = None
        self.average_interval_ms = 0.0
        self.jitter_ms = 0.0
        self._intervals: deque[float] = deque(maxlen=64)
        self._packet_times: deque[float] = deque()
        self._last_packet: ControllerPacket | None = None
        self._motion_packet_times: deque[float] = deque()
        self._motion_packets = 0
        self._motion_samples = 0
        self._motion_last_packet_at: float | None = None
        self._motion_sequence: int | None = None
        self._motion_accel_enabled = False
        self._motion_gyro_enabled = False
        self._motion_accel_calibrated = False
        self._motion_gyro_calibrated = False
        self._motion_accel_scale_raw_per_g = 0
        self._motion_gyro_scale_raw_per_dps_x1000 = 0
        self._motion_latest_accel = None
        self._motion_latest_gyro = None
        self._motion_output_attempts = 0
        self._motion_output_samples = 0
        self._motion_output_errors = 0
        self._motion_output_status = "Esperando salida de sensores"
        self.last_socket_error: str | None = None
        self.last_ack_error: str | None = None
        self.last_backend_error: str | None = None
        self.last_network_event: str | None = None
        self.backend_status = "No iniciado"
        self.mode = "gamepad"
        self._events: deque[str] = deque(maxlen=16)

    def _event(self, message: str) -> None:
        age = max(0, int(time.monotonic() - self.started_at))
        self._events.append(f"+{age}s | {message[:200]}")

    def event(self, message: str) -> None:
        with self._lock:
            self._event(message)

    def set_mode(self, mode: str) -> None:
        with self._lock:
            self.mode = mode
            self._event(f"Modo de salida: {mode}")

    def set_backend_status(self, status: str) -> None:
        with self._lock:
            self.backend_status = status[:240]

    def backend_error(self, message: str) -> None:
        with self._lock:
            self.last_backend_error = message[:240]
            self.backend_status = f"ERROR: {message}"[:240]
            self._event(f"Error de backend: {message}")

    def receiver_started(self, port: int, bind_address: str = "0.0.0.0") -> None:
        with self._lock:
            self.port = int(port)
            self.bind_address = str(bind_address)
            self.listening = False
            self.socket_started_at = None
            self.last_packet_at = None
            self.last_sequence = None
            self._intervals.clear()
            self.average_interval_ms = 0.0
            self.jitter_ms = 0.0
            self._packet_times.clear()
            self._last_packet = None
            self._sequence_baseline = None
            self._motion_packet_times.clear()
            self._motion_packets = 0
            self._motion_samples = 0
            self._motion_last_packet_at = None
            self._motion_sequence = None
            self._motion_accel_enabled = False
            self._motion_gyro_enabled = False
            self._motion_accel_calibrated = False
            self._motion_gyro_calibrated = False
            self._motion_accel_scale_raw_per_g = 0
            self._motion_gyro_scale_raw_per_dps_x1000 = 0
            self._motion_latest_accel = None
            self._motion_latest_gyro = None
            self._motion_output_attempts = 0
            self._motion_output_samples = 0
            self._motion_output_errors = 0
            self._motion_output_status = "Esperando salida de sensores"
            self._event(f"Inicio de receptor UDP en puerto {port}")

    def receiver_listening(self) -> None:
        with self._lock:
            now = time.monotonic()
            self.listening = True
            self.socket_started_at = now
            self.socket_binds += 1
            if self.socket_binds > 1:
                self.socket_reopens += 1
            self._event(f"Socket UDP enlazado en puerto {self.port}")

    def receiver_stopped(self) -> None:
        with self._lock:
            self.listening = False
            self.socket_started_at = None
            self._event("Receptor UDP detenido")

    def socket_error(self, message: str, retry_delay: float) -> None:
        with self._lock:
            self.listening = False
            self.last_socket_error = message[:240]
            self.socket_retries += 1
            self._event(f"Error de socket: {message}; reintento en {retry_delay:.1f}s")

    def ack_sent(self) -> None:
        with self._lock:
            self.ack_sent_packets += 1

    def ack_error(self, message: str) -> None:
        with self._lock:
            self.ack_errors += 1
            self.last_ack_error = message[:180]
            self._event(f"Error enviando ACK: {message}")

    def network_event(self, message: str) -> None:
        with self._lock:
            self.last_network_event = message[:180]
            self._event(f"Red: {message}")

    def datagram_received(self) -> None:
        with self._lock:
            self.received_datagrams += 1

    def invalid_packet(self, reason: str) -> None:
        with self._lock:
            self.invalid_packets += 1
            self.invalid_packet_reasons[reason[:80]] += 1
            self._event(f"Datagrama invalido: {reason}")

    def stale_packet(self, sequence: int | None = None) -> None:
        with self._lock:
            self.stale_packets += 1
            if sequence is not None and self._sequence_baseline is not None:
                delta = (int(sequence) - self._sequence_baseline) & 0xFFFF
                if delta == 0:
                    self.duplicate_sequences += 1
                elif delta >= 0x8000:
                    self.out_of_order_sequences += 1
            self._event("Paquete duplicado o fuera de orden")

    def accepted_packet(
        self, packet: ControllerPacket, now: float, gap: int, session_reset: bool = False
    ) -> None:
        with self._lock:
            if session_reset:
                self.last_packet_at = None
                self._intervals.clear()
                self.average_interval_ms = 0.0
                self.jitter_ms = 0.0
                self._last_packet = None
                self._sequence_baseline = packet.sequence
                self.sequence_progress_packets += 1
                self._packet_times.clear()
                self._event("Nueva sesión de emisor; ventana de métricas reiniciada")
            if self.last_packet_at is not None:
                interval = max(0.0, (now - self.last_packet_at) * 1000.0)
                self._intervals.append(interval)
                self.average_interval_ms = sum(self._intervals) / len(self._intervals)
                if self._intervals:
                    self.jitter_ms = sum(abs(value - self.average_interval_ms) for value in self._intervals) / len(self._intervals)
            self.last_packet_at = now
            self.last_sequence = packet.sequence
            if not session_reset:
                self.sequence_progress_packets += 1
            self._sequence_baseline = packet.sequence
            self.protocol_versions[packet.protocol_version] += 1
            self.valid_packets += 1
            self.lost_packets += gap
            if self._last_packet is None or not packet.same_state(self._last_packet):
                self.state_changes += 1
            else:
                self.keepalives += 1
            self._last_packet = packet
            self._packet_times.append(now)
            self._trim_packet_times(now)

    def motion_packet_received(self, packet: MotionPacket) -> None:
        now = time.monotonic()
        with self._lock:
            self._motion_packets += 1
            self._motion_samples += len(packet.samples)
            self._motion_last_packet_at = now
            self._motion_sequence = packet.sequence
            self._motion_accel_enabled = packet.accelerometer_enabled
            self._motion_gyro_enabled = packet.gyroscope_enabled
            self._motion_accel_calibrated = packet.accelerometer_calibrated
            self._motion_gyro_calibrated = packet.gyro_calibrated
            self._motion_accel_scale_raw_per_g = packet.accel_raw_per_g
            self._motion_gyro_scale_raw_per_dps_x1000 = packet.gyro_raw_per_dps_x1000
            for sample in packet.samples:
                if sample.sensor_type == MOTION_SENSOR_ACCEL:
                    self._motion_latest_accel = sample
                elif sample.sensor_type == MOTION_SENSOR_GYRO:
                    self._motion_latest_gyro = sample
            self._motion_packet_times.append(now)
            self._trim_motion_packet_times(now)

    def motion_output(self, sent_samples: int, status: str, *, error: bool = False) -> None:
        with self._lock:
            self._motion_output_attempts += 1
            self._motion_output_samples += max(0, int(sent_samples))
            if error:
                self._motion_output_errors += 1
            self._motion_output_status = str(status)[:180]
            self._event(f"Salida IMU: {self._motion_output_status}")

    def _trim_motion_packet_times(self, now: float) -> None:
        while self._motion_packet_times and now - self._motion_packet_times[0] > 1.0:
            self._motion_packet_times.popleft()

    def _trim_packet_times(self, now: float) -> None:
        while self._packet_times and now - self._packet_times[0] > 1.0:
            self._packet_times.popleft()

    def snapshot(self) -> dict[str, Any]:
        now = time.monotonic()
        with self._lock:
            self._trim_packet_times(now)
            self._trim_motion_packet_times(now)
            age = None if self.last_packet_at is None else max(0.0, now - self.last_packet_at)
            motion_age = None if self._motion_last_packet_at is None else max(0.0, now - self._motion_last_packet_at)
            denominator = self.sequence_progress_packets + self.lost_packets
            loss_percent = 100.0 * self.lost_packets / denominator if denominator else 0.0
            return {
                "listening": self.listening,
                "port": self.port,
                "bind_address": self.bind_address,
                "ack_sent_packets": self.ack_sent_packets,
                "ack_errors": self.ack_errors,
                "connected": self.listening and age is not None and age <= 1.8,
                "last_packet_age_ms": None if age is None else int(age * 1000),
                "received_datagrams": self.received_datagrams,
                "valid_packets": self.valid_packets,
                "invalid_packets": self.invalid_packets,
                "invalid_packet_reasons": dict(self.invalid_packet_reasons),
                "stale_packets": self.stale_packets,
                "duplicate_sequences": self.duplicate_sequences,
                "out_of_order_sequences": self.out_of_order_sequences,
                "sequence_progress_packets": self.sequence_progress_packets,
                "protocol_versions": dict(self.protocol_versions),
                "lost_packets": self.lost_packets,
                "loss_percent": loss_percent,
                "packets_per_second": len(self._packet_times),
                "average_interval_ms": self.average_interval_ms,
                "interval_sample_count": len(self._intervals),
                "jitter_ms": self.jitter_ms,
                "last_sequence": self.last_sequence,
                "state_changes": self.state_changes,
                "keepalives": self.keepalives,
                "socket_binds": self.socket_binds,
                "socket_reopens": self.socket_reopens,
                "socket_retries": self.socket_retries,
                "socket_uptime_seconds": None if self.socket_started_at is None else int(now - self.socket_started_at),
                "process_uptime_seconds": int(now - self.started_at),
                "process_id": os.getpid(),
                "platform": f"{platform.system()} {platform.release()}",
                "last_socket_error": self.last_socket_error,
                "last_ack_error": self.last_ack_error,
                "last_backend_error": self.last_backend_error,
                "last_network_event": self.last_network_event,
                "backend_status": self.backend_status,
                "mode": self.mode,
                "last_controller_packet": self._last_packet,
                "motion_packets": self._motion_packets,
                "motion_samples": self._motion_samples,
                "motion_packets_per_second": len(self._motion_packet_times),
                "motion_last_packet_age_ms": None if motion_age is None else int(motion_age * 1000),
                "motion_sequence": self._motion_sequence,
                "motion_accel_enabled": self._motion_accel_enabled,
                "motion_gyro_enabled": self._motion_gyro_enabled,
                "motion_accel_calibrated": self._motion_accel_calibrated,
                "motion_gyro_calibrated": self._motion_gyro_calibrated,
                "motion_accel_scale_raw_per_g": self._motion_accel_scale_raw_per_g,
                "motion_gyro_scale_raw_per_dps_x1000": self._motion_gyro_scale_raw_per_dps_x1000,
                "motion_latest_accel": self._motion_latest_accel,
                "motion_latest_gyro": self._motion_latest_gyro,
                "motion_output_attempts": self._motion_output_attempts,
                "motion_output_samples": self._motion_output_samples,
                "motion_output_errors": self._motion_output_errors,
                "motion_output_status": self._motion_output_status,
                "recent_events": list(self._events),
            }

    def report(self) -> str:
        snap = self.snapshot()
        packet = snap["last_controller_packet"]
        denominator = snap["sequence_progress_packets"] + snap["lost_packets"]
        estimated_loss = 100.0 * snap["lost_packets"] / denominator if denominator else 0.0
        reason_text = ", ".join(
            f"{name}={count}" for name, count in sorted(snap["invalid_packet_reasons"].items())
        ) or "none"
        bind_address = snap["bind_address"]
        if bind_address in ("0.0.0.0", ""):
            bind_scope = "all IPv4 interfaces (0.0.0.0)"
        elif bind_address == "127.0.0.1":
            bind_scope = "loopback only (127.0.0.1)"
        else:
            bind_scope = "specific local IPv4 interface (address redacted)"
        protocol_text = ", ".join(
            f"v{version}={snap['protocol_versions'].get(version, 0)}" for version in (1, 2, 4, 5)
        )
        pressed = (
            [name for index, name in enumerate(BUTTON_NAMES) if packet.pressed(index)]
            + [name for index, name in enumerate(MACRO_NAMES) if packet.macro_pressed(index)]
            if packet else []
        )
        rows = [
            "WAWIctrl Desktop diagnostics",
            f"Report time UTC: {datetime.now(timezone.utc).isoformat(timespec='seconds')}",
            f"App version: {__version__}",
            f"Platform: {snap['platform']}",
            f"Machine architecture: {platform.machine() or 'unknown'}",
            f"Python runtime: {platform.python_implementation()} {platform.python_version()}",
            f"Process ID: {snap['process_id']}",
            f"Process uptime seconds: {snap['process_uptime_seconds']}",
            f"UDP receiver listening: {snap['listening']}",
            f"UDP bind scope: {bind_scope}",
            f"UDP port: {snap['port']}",
            f"ACK packets sent: {snap['ack_sent_packets']}",
            f"ACK send errors: {snap['ack_errors']}",
            f"Connected (recent packet): {snap['connected']}",
            f"Last packet age ms: {snap['last_packet_age_ms'] if snap['last_packet_age_ms'] is not None else 'n/a'}",
            f"UDP datagrams received: {snap['received_datagrams']}",
            f"Valid packets: {snap['valid_packets']}",
            f"Invalid packets: {snap['invalid_packets']}",
            f"Invalid packet reasons: {reason_text}",
            f"Stale packets: {snap['stale_packets']}",
            f"Duplicate sequences: {snap['duplicate_sequences']}",
            f"Out-of-order sequences: {snap['out_of_order_sequences']}",
            f"Estimated missing sequence numbers: {snap['lost_packets']} ({estimated_loss:.1f}%)",
            "Note: loss is estimated from forward 16-bit sequence gaps, not measured at Wi-Fi/RF level.",
            "RTT: unavailable; 3DCA v1 echoes a sequence but does not carry a timestamp for round-trip measurement.",
            f"Protocol versions: {protocol_text}",
            f"Packets per second (rolling 1s): {snap['packets_per_second']}",
            f"Average interval ms (last {snap['interval_sample_count']} samples): {snap['average_interval_ms']:.1f}",
            f"Interval jitter ms (mean absolute deviation): {snap['jitter_ms']:.1f}",
            f"Last sequence: {snap['last_sequence'] if snap['last_sequence'] is not None else 'n/a'}",
            f"Controller state changes: {snap['state_changes']}",
            f"Keepalive packets: {snap['keepalives']}",
            f"Socket binds: {snap['socket_binds']}",
            f"Socket reopenings: {snap['socket_reopens']}",
            f"Socket retries: {snap['socket_retries']}",
            f"Socket uptime seconds: {snap['socket_uptime_seconds'] if snap['socket_uptime_seconds'] is not None else 'n/a'}",
            f"Last socket error: {snap['last_socket_error'] or 'none'}",
            f"Last ACK error: {snap['last_ack_error'] or 'none'}",
            f"Output mode: {snap['mode']}",
            f"Output backend: {snap['backend_status']}",
            f"Last output error: {snap['last_backend_error'] or 'none'}",
            f"Last network event: {snap['last_network_event'] or 'none'}",
            f"Protocol version (last accepted): {packet.protocol_version if packet else 'n/a'}",
            f"Pressed controls: {','.join(pressed) if pressed else ('none' if packet else 'n/a')}",
            f"Motion datagrams received: {snap['motion_packets']}",
            f"Motion samples received: {snap['motion_samples']} at {snap['motion_packets_per_second']} packets/s",
            f"Motion last packet age ms: {snap['motion_last_packet_age_ms'] if snap['motion_last_packet_age_ms'] is not None else 'n/a'}",
            f"Motion sequence: {snap['motion_sequence'] if snap['motion_sequence'] is not None else 'n/a'}",
            f"Accelerometer enabled/calibrated: {snap['motion_accel_enabled']}/{snap['motion_accel_calibrated']} · scale raw/g: {snap['motion_accel_scale_raw_per_g']}",
            f"Gyroscope enabled/calibrated: {snap['motion_gyro_enabled']}/{snap['motion_gyro_calibrated']} · scale raw/(dps*1000): {snap['motion_gyro_scale_raw_per_dps_x1000']}",
            f"Latest accelerometer raw XYZ: {snap['motion_latest_accel']}",
            f"Latest gyroscope raw XYZ: {snap['motion_latest_gyro']}",
            f"Motion output attempts/samples/errors: {snap['motion_output_attempts']}/{snap['motion_output_samples']}/{snap['motion_output_errors']}",
            f"Motion output status: {snap['motion_output_status']}",
            f"Controller buttons mask: {hex(packet.buttons) if packet else 'n/a'}",
            f"Circle Pad: {(packet.circle_x, packet.circle_y) if packet else 'n/a'}",
            f"Right stick: {(packet.right_stick_x, packet.right_stick_y) if packet else 'n/a'}",
            f"New 3DS inputs enabled: {packet.new3ds_inputs_enabled if packet else 'n/a'}",
            f"New 3DS C-stick: {(packet.new3ds_cstick_x, packet.new3ds_cstick_y) if packet else 'n/a'}",
            f"New 3DS ZL/ZR: {(packet.new3ds_zl_pressed, packet.new3ds_zr_pressed) if packet else 'n/a'}",
            f"Physical/touchscreen enabled: {(packet.physical_enabled, packet.touchscreen_enabled) if packet else 'n/a'}",
            f"L2/R2 values: {(packet.left_trigger, packet.right_trigger) if packet else 'n/a'}",
            f"L2/R2 digital modes: {(packet.left_trigger_digital, packet.right_trigger_digital) if packet else 'n/a'}",
            f"L2/R2 pressed: {(packet.left_trigger_pressed, packet.right_trigger_pressed) if packet else 'n/a'}",
            f"Touch active: {packet.touching if packet else 'n/a'}",
            f"Touch coordinates: {(packet.touch_x, packet.touch_y) if packet and packet.touching else 'inactive' if packet else 'n/a'}",
            f"Touchpad contact: {packet.touchpad_contact if packet else 'n/a'}",
            f"Mouse delta: {(packet.mouse_dx, packet.mouse_dy) if packet else 'n/a'}",
            f"Mouse left/right click: {(packet.mouse_left_click, packet.mouse_right_click) if packet else 'n/a'}",
            "Recent events:",
            *snap["recent_events"],
            "Privacy: sender IP/UDP port, specific local IP, MAC address and Wi-Fi network name are omitted.",
        ]
        return "\n".join(rows)
