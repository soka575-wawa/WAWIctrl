"""Thread-safe, privacy-conscious receiver diagnostics."""

from __future__ import annotations

import os
import platform
import threading
import time
from collections import deque
from typing import Any

from . import __version__
from .protocol import ControllerPacket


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
        self.valid_packets = 0
        self.invalid_packets = 0
        self.stale_packets = 0
        self.lost_packets = 0
        self.state_changes = 0
        self.keepalives = 0
        self.last_packet_at: float | None = None
        self.last_sequence: int | None = None
        self.average_interval_ms = 0.0
        self.jitter_ms = 0.0
        self._intervals: deque[float] = deque(maxlen=64)
        self._packet_times: deque[float] = deque()
        self._last_packet: ControllerPacket | None = None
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
            self._packet_times.clear()
            self._last_packet = None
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

    def invalid_packet(self, reason: str) -> None:
        with self._lock:
            self.invalid_packets += 1
            self._event(f"Datagrama invalido: {reason}")

    def stale_packet(self) -> None:
        with self._lock:
            self.stale_packets += 1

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
            self.valid_packets += 1
            self.lost_packets += gap
            if self._last_packet is None or not packet.same_state(self._last_packet):
                self.state_changes += 1
            else:
                self.keepalives += 1
            self._last_packet = packet
            self._packet_times.append(now)
            self._trim_packet_times(now)

    def _trim_packet_times(self, now: float) -> None:
        while self._packet_times and now - self._packet_times[0] > 1.0:
            self._packet_times.popleft()

    def snapshot(self) -> dict[str, Any]:
        now = time.monotonic()
        with self._lock:
            self._trim_packet_times(now)
            age = None if self.last_packet_at is None else max(0.0, now - self.last_packet_at)
            denominator = self.valid_packets + self.lost_packets
            loss_percent = 100.0 * self.lost_packets / denominator if denominator else 0.0
            return {
                "listening": self.listening,
                "port": self.port,
                "bind_address": self.bind_address,
                "ack_sent_packets": self.ack_sent_packets,
                "ack_errors": self.ack_errors,
                "connected": self.listening and age is not None and age <= 1.8,
                "last_packet_age_ms": None if age is None else int(age * 1000),
                "valid_packets": self.valid_packets,
                "invalid_packets": self.invalid_packets,
                "stale_packets": self.stale_packets,
                "lost_packets": self.lost_packets,
                "loss_percent": loss_percent,
                "packets_per_second": len(self._packet_times),
                "average_interval_ms": self.average_interval_ms,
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
                "recent_events": list(self._events),
            }

    def report(self) -> str:
        snap = self.snapshot()
        loss = f"{snap['loss_percent']:.1f}%"
        packet = snap["last_controller_packet"]
        rows = [
            "WAWIctrl Desktop diagnostics",
            f"App version: {__version__}",
            f"Platform: {snap['platform']}",
            f"Process ID: {snap['process_id']}",
            f"Process uptime seconds: {snap['process_uptime_seconds']}",
            f"UDP receiver listening: {snap['listening']}",
            f"UDP port: {snap['port']}",
            f"ACK packets sent: {snap['ack_sent_packets']}",
            f"ACK send errors: {snap['ack_errors']}",
            f"Connected (recent packet): {snap['connected']}",
            f"Last packet age ms: {snap['last_packet_age_ms'] if snap['last_packet_age_ms'] is not None else 'n/a'}",
            f"Valid packets: {snap['valid_packets']}",
            f"Invalid packets: {snap['invalid_packets']}",
            f"Stale packets: {snap['stale_packets']}",
            f"Estimated lost packets: {snap['lost_packets']} ({loss})",
            f"Packets per second: {snap['packets_per_second']}",
            f"Average interval ms: {snap['average_interval_ms']:.1f}",
            f"Jitter ms: {snap['jitter_ms']:.1f}",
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
            f"Protocol version: {packet.protocol_version if packet else 'n/a'}",
            f"Controller buttons: {hex(packet.buttons) if packet else 'n/a'}",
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
            f"Touch coordinates: {(packet.touch_x, packet.touch_y) if packet and packet.touching else 'n/a'}",
            f"Touchpad contact: {packet.touchpad_contact if packet else 'n/a'}",
            f"Mouse delta: {(packet.mouse_dx, packet.mouse_dy) if packet else 'n/a'}",
            f"Mouse left/right click: {(packet.mouse_left_click, packet.mouse_right_click) if packet else 'n/a'}",
            "Recent events:",
            *snap["recent_events"],
            "Privacy: sender IP and MAC addresses are not included.",
        ]
        return "\n".join(rows)
