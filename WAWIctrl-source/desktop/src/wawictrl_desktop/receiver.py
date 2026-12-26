"""Recovering UDP receiver for 3DCP v1/v2/v4/v5 and 3DCA v1 acknowledgements."""

from __future__ import annotations

import socket
import sys
import threading
import time
from collections.abc import Callable

from .diagnostics import Diagnostics
from .motion import decode_motion_packet
from .protocol import (
    V1_SIZE, V2_SIZE, V4_SIZE, V5_SIZE, SequenceTracker,
    decode_packet, encode_ack, decode_discovery_request, encode_discovery_response,
)


def invalid_datagram_reason(data: bytes) -> str:
    if len(data) < 5:
        return "too_short"
    if data[:4] != b"3DCP":
        return "bad_magic"
    expected = {1: V1_SIZE, 2: V2_SIZE, 4: V4_SIZE, 5: V5_SIZE}.get(data[4])
    if expected is None:
        return f"unsupported_version_{data[4]}"
    if len(data) != expected:
        return f"wrong_size_v{data[4]}"
    return "invalid_packet"


class UdpReceiver:
    def __init__(
        self,
        diagnostics: Diagnostics,
        on_packet: Callable,
        on_status: Callable[[str], None] | None = None,
        on_motion: Callable | None = None,
    ) -> None:
        self.diagnostics = diagnostics
        self.on_packet = on_packet
        self.on_status = on_status or (lambda _message: None)
        self.on_motion = on_motion or (lambda _source, _packet: None)
        self._stop = threading.Event()
        self._thread: threading.Thread | None = None
        self._socket: socket.socket | None = None
        self._lock = threading.RLock()
        self.port = 4950
        self.bind_address = "0.0.0.0"
        self._last_slow_callback_log_at = 0.0

    @property
    def running(self) -> bool:
        thread = self._thread
        return thread is not None and thread.is_alive() and not self._stop.is_set()

    def start(self, port: int, bind_address: str = "0.0.0.0") -> None:
        port = int(port)
        if not 1024 <= port <= 65535:
            raise ValueError("El puerto debe estar entre 1024 y 65535.")
        if not bind_address:
            bind_address = "0.0.0.0"
        self.stop()
        self.port = port
        self.bind_address = str(bind_address)
        self._stop.clear()
        self.diagnostics.receiver_started(port, self.bind_address)
        self._thread = threading.Thread(target=self._run, name="WAWIctrl-UDP", daemon=True)
        self._thread.start()
        self.on_status(f"INICIANDO UDP {self.bind_address}:{port}")

    def stop(self) -> None:
        self._stop.set()
        with self._lock:
            active = self._socket
            self._socket = None
        if active is not None:
            try:
                active.close()
            except OSError:
                pass
        thread = self._thread
        if thread and thread.is_alive() and thread is not threading.current_thread():
            thread.join(timeout=1.5)
        self._thread = None
        self.diagnostics.receiver_stopped()

    def _run(self) -> None:
        sequence = SequenceTracker()
        motion_sequence = SequenceTracker()
        retry = 0
        while not self._stop.is_set():
            active: socket.socket | None = None
            try:
                active = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                active.settimeout(1.0)
                active.bind((self.bind_address, self.port))
                with self._lock:
                    self._socket = active
                self.diagnostics.receiver_listening()
                self.on_status(f"ESCUCHANDO EN {self.bind_address}:{self.port}")
                retry = 0

                while not self._stop.is_set():
                    try:
                        data, address = active.recvfrom(65_535)
                    except socket.timeout:
                        continue

                    nonce = decode_discovery_request(data)
                    if nonce is not None:
                        platform_id = 2 if sys.platform == "win32" else 3
                        platform_name = "Windows" if platform_id == 2 else "Linux"
                        try:
                            response = encode_discovery_response(
                                nonce, self.port, platform_id, f"WAWIctrl {platform_name}"
                            )
                            active.sendto(response, address)
                        except OSError as error:
                            self.on_status(f"ERROR DE RESPUESTA DE BUSQUEDA: {error}")
                        continue

                    self.diagnostics.datagram_received()
                    if data[:4] == b"3DMS":
                        motion = decode_motion_packet(data)
                        if motion is None:
                            self.diagnostics.invalid_packet("invalid_3dms")
                            continue
                        now = time.monotonic()
                        accepted, gap, reset = motion_sequence.accept(
                            (address[0], address[1]), motion.sequence, now
                        )
                        if not accepted:
                            self.diagnostics.stale_packet(motion.sequence)
                            continue
                        if reset:
                            self.diagnostics.event("Nueva sesión de sensores IMU")
                        self.diagnostics.motion_packet_received(motion)
                        try:
                            self.on_motion(address[0], motion)
                        except Exception as error:
                            self.diagnostics.backend_error(
                                f"Error procesando IMU: {type(error).__name__}: {error}"
                            )
                        continue

                    packet = decode_packet(data)
                    if packet is None:
                        self.diagnostics.invalid_packet(invalid_datagram_reason(data))
                        continue

                    now = time.monotonic()
                    accepted, gap, reset = sequence.accept((address[0], address[1]), packet.sequence, now)
                    if not accepted:
                        self.diagnostics.stale_packet(packet.sequence)
                        continue
                    if reset:
                        self.diagnostics.network_event("Nueva sesion de emisor UDP")
                    self.diagnostics.accepted_packet(packet, now, gap, session_reset=reset)

                    try:
                        sent = active.sendto(encode_ack(packet.sequence), address)
                        if sent == 8:
                            self.diagnostics.ack_sent()
                        else:
                            self.diagnostics.ack_error(f"ACK incompleto: {sent}/8 bytes")
                    except OSError as error:
                        self.diagnostics.ack_error(f"{type(error).__name__}: {error}")

                    callback_started = time.monotonic()
                    try:
                        self.on_packet(packet)
                    except Exception as error:  # backend/UI faults must not kill UDP reception
                        self.diagnostics.backend_error(f"{type(error).__name__}: {error}")
                    finally:
                        callback_duration = time.monotonic() - callback_started
                        now_after_callback = time.monotonic()
                        if (
                            callback_duration >= 0.016
                            and now_after_callback - self._last_slow_callback_log_at >= 1.0
                        ):
                            self._last_slow_callback_log_at = now_after_callback
                            self.diagnostics.event(
                                f"Procesamiento de entrada/backend lento: {callback_duration * 1000.0:.1f} ms"
                            )

            except OSError as error:
                if not self._stop.is_set():
                    retry = min(retry + 1, 6)
                    delay = min(15.0, 0.5 * (2 ** (retry - 1)))
                    self.diagnostics.socket_error(f"{type(error).__name__}: {error}", delay)
                    self.on_status(f"RECUPERANDO SOCKET UDP: {error}")
                    self._stop.wait(delay)
            finally:
                if active is not None:
                    with self._lock:
                        if self._socket is active:
                            self._socket = None
                    try:
                        active.close()
                    except OSError:
                        pass

        self.on_status("RECEPTOR DETENIDO")
