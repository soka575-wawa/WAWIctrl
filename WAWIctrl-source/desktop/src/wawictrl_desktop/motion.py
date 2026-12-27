"""3DMS v1 motion-sensor datagram codec."""

from __future__ import annotations

from dataclasses import dataclass
import struct

MOTION_MAGIC = b"3DMS"
MOTION_VERSION = 1
MOTION_HEADER = struct.Struct(">4sBBHHHH")
MOTION_SAMPLE = struct.Struct(">QBhhh")
MOTION_HEADER_SIZE = MOTION_HEADER.size
MOTION_SAMPLE_SIZE = MOTION_SAMPLE.size
MOTION_MAX_SAMPLES = 12

MOTION_FLAG_ACCEL_ENABLED = 1 << 0
MOTION_FLAG_GYRO_ENABLED = 1 << 1
MOTION_FLAG_GYRO_CALIBRATED = 1 << 2
MOTION_FLAG_ACCEL_CALIBRATED = 1 << 3

MOTION_SENSOR_ACCEL = 1
MOTION_SENSOR_GYRO = 2


@dataclass(frozen=True, slots=True)
class MotionSample:
    timestamp_us: int
    sensor_type: int
    x: int
    y: int
    z: int


@dataclass(frozen=True, slots=True)
class MotionPacket:
    sequence: int
    flags: int
    accel_raw_per_g: int
    gyro_raw_per_dps_x1000: int
    samples: tuple[MotionSample, ...]

    @property
    def gyro_calibrated(self) -> bool:
        return bool(self.flags & MOTION_FLAG_GYRO_CALIBRATED)

    @property
    def accelerometer_calibrated(self) -> bool:
        return bool(self.flags & MOTION_FLAG_ACCEL_CALIBRATED)

    @property
    def accelerometer_enabled(self) -> bool:
        return bool(self.flags & MOTION_FLAG_ACCEL_ENABLED)

    @property
    def gyroscope_enabled(self) -> bool:
        return bool(self.flags & MOTION_FLAG_GYRO_ENABLED)


def decode_motion_packet(data: bytes | bytearray | memoryview) -> MotionPacket | None:
    """Decode one complete 3DMS v1 datagram; malformed/truncated samples are rejected."""
    view = memoryview(data)
    if len(view) < MOTION_HEADER_SIZE:
        return None
    try:
        magic, version, count, sequence, flags, accel_scale, gyro_scale = MOTION_HEADER.unpack_from(view)
    except struct.error:
        return None

    if magic != MOTION_MAGIC or version != MOTION_VERSION:
        return None
    if not 1 <= count <= MOTION_MAX_SAMPLES:
        return None
    if len(view) != MOTION_HEADER_SIZE + count * MOTION_SAMPLE_SIZE:
        return None
    if flags & ~0x000F or accel_scale == 0 or gyro_scale == 0:
        return None
    if flags & MOTION_FLAG_ACCEL_CALIBRATED and not flags & MOTION_FLAG_ACCEL_ENABLED:
        return None
    if flags & MOTION_FLAG_GYRO_CALIBRATED and not flags & MOTION_FLAG_GYRO_ENABLED:
        return None

    samples: list[MotionSample] = []
    offset = MOTION_HEADER_SIZE
    for _ in range(count):
        try:
            timestamp_us, sensor_type, x, y, z = MOTION_SAMPLE.unpack_from(view, offset)
        except struct.error:
            return None
        if sensor_type == MOTION_SENSOR_ACCEL:
            if not flags & MOTION_FLAG_ACCEL_ENABLED or not flags & MOTION_FLAG_ACCEL_CALIBRATED:
                return None
        elif sensor_type == MOTION_SENSOR_GYRO:
            if not flags & MOTION_FLAG_GYRO_ENABLED or not flags & MOTION_FLAG_GYRO_CALIBRATED:
                return None
        else:
            return None
        samples.append(MotionSample(timestamp_us, sensor_type, x, y, z))
        offset += MOTION_SAMPLE_SIZE

    return MotionPacket(
        sequence=sequence,
        flags=flags,
        accel_raw_per_g=accel_scale,
        gyro_raw_per_dps_x1000=gyro_scale,
        samples=tuple(samples),
    )


def encode_motion_packet(packet: MotionPacket) -> bytes:
    """Test/helper encoder using the exact firmware wire layout."""
    count = len(packet.samples)
    if not 1 <= count <= MOTION_MAX_SAMPLES:
        raise ValueError("3DMS packet must contain 1..12 samples")
    if packet.flags & ~0x000F or packet.accel_raw_per_g <= 0 or packet.gyro_raw_per_dps_x1000 <= 0:
        raise ValueError("Invalid 3DMS header flags or scale")
    if packet.accelerometer_calibrated and not packet.accelerometer_enabled:
        raise ValueError("Accelerometer cannot be calibrated when disabled")
    if packet.gyro_calibrated and not packet.gyroscope_enabled:
        raise ValueError("Gyroscope cannot be calibrated when disabled")
    output = bytearray(MOTION_HEADER.pack(
        MOTION_MAGIC, MOTION_VERSION, count, packet.sequence & 0xFFFF,
        packet.flags, packet.accel_raw_per_g, packet.gyro_raw_per_dps_x1000,
    ))
    for sample in packet.samples:
        if sample.sensor_type == MOTION_SENSOR_ACCEL and not packet.accelerometer_calibrated:
            raise ValueError("Accelerometer samples require a calibrated scale")
        if sample.sensor_type == MOTION_SENSOR_GYRO and not packet.gyro_calibrated:
            raise ValueError("Gyroscope samples require zero-rate calibration")
        if sample.sensor_type not in (MOTION_SENSOR_ACCEL, MOTION_SENSOR_GYRO):
            raise ValueError("Unknown 3DMS sample type")
        output.extend(MOTION_SAMPLE.pack(
            sample.timestamp_us, sample.sensor_type,
            sample.x, sample.y, sample.z,
        ))
    return bytes(output)


from dataclasses import dataclass
import math
import threading

STICK_RANGE = 156
GYRO_FULL_SCALE_DPS = 180.0
TILT_FULL_SCALE_DEGREES = 35.0
MOUSE_PIXELS_PER_DEGREE = 2.5


@dataclass(frozen=True, slots=True)
class MotionFrame:
    stick_x: int = 0
    stick_y: int = 0
    mouse_dx: int = 0
    mouse_dy: int = 0
    directions: frozenset[str] = frozenset()


@dataclass(frozen=True, slots=True)
class MotionControlSettings:
    enabled: bool = False
    gamepad: bool = True
    dpad: bool = False
    mouse: bool = False
    mode: str = "tilt"
    target_stick: str = "right"
    x_axis: int = 2
    y_axis: int = 1
    tilt_x_axis: int = 0
    tilt_y_axis: int = 1
    invert_x: bool = False
    invert_y: bool = False
    disable_x: bool = False
    disable_y: bool = False
    sensitivity: int = 100
    deadzone: int = 5
    button_threshold: int = 55
    mouse_sensitivity: int = 100

    @classmethod
    def from_mapping(cls, values: dict) -> "MotionControlSettings":
        return cls(
            enabled=bool(values.get("motion_enabled", False)),
            gamepad=bool(values.get("motion_gamepad", True)),
            dpad=bool(values.get("motion_dpad", False)),
            mouse=bool(values.get("motion_mouse", False)),
            mode=values.get("motion_mode", "tilt") if values.get("motion_mode") in ("gyroscope", "tilt") else "tilt",
            target_stick=values.get("motion_target_stick", "right") if values.get("motion_target_stick") in ("left", "right") else "right",
            x_axis=_safe_int(values.get("motion_x_axis", 2), 2, 0, 2),
            y_axis=_safe_int(values.get("motion_y_axis", 1), 1, 0, 2),
            tilt_x_axis=_safe_int(values.get("motion_tilt_x_axis", 0), 0, 0, 1),
            tilt_y_axis=_safe_int(values.get("motion_tilt_y_axis", 1), 1, 0, 1),
            invert_x=bool(values.get("motion_invert_x", False)),
            invert_y=bool(values.get("motion_invert_y", False)),
            disable_x=bool(values.get("motion_disable_x", False)),
            disable_y=bool(values.get("motion_disable_y", False)),
            sensitivity=_safe_int(values.get("motion_sensitivity", 100), 100, 25, 400),
            deadzone=_safe_int(values.get("motion_deadzone", 5), 5, 0, 50),
            button_threshold=_safe_int(values.get("motion_button_threshold", 55), 55, 20, 90),
            mouse_sensitivity=_safe_int(values.get("motion_mouse_sensitivity", 100), 100, 25, 400),
        )


def _safe_int(value, fallback: int, minimum: int, maximum: int) -> int:
    if isinstance(value, bool):
        value = fallback
    try:
        return max(minimum, min(maximum, int(value)))
    except (TypeError, ValueError, OverflowError):
        return fallback


class MotionControlEngine:
    """Convert calibrated 3DMS streams into joystick, D-pad and relative mouse values."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._gyro_bias = [0.0, 0.0, 0.0]
        self._gyro_calibration_remaining = 0
        self._gyro_calibration_sum = [0.0, 0.0, 0.0]
        self._gyro_calibration_count = 0
        self._gyro_calibration_completed = False
        self._tilt_recenter_pending = False
        self._tilt_recenter_completed = False
        self._rate = [0.0, 0.0]
        self._tilt = [0.0, 0.0]
        self._tilt_baseline: list[float | None] = [None, None]
        self._previous_tilt: list[float | None] = [None, None]
        self._last_gyro_timestamp_us = 0
        self._mouse_remainder = [0.0, 0.0]
        self._active_directions: set[str] = set()

    def begin_gyro_calibration(self, sample_count: int = 64) -> None:
        with self._lock:
            self._gyro_calibration_remaining = max(8, min(256, int(sample_count)))
            self._gyro_calibration_sum = [0.0, 0.0, 0.0]
            self._gyro_calibration_count = 0
            self._gyro_calibration_completed = False
            self._rate = [0.0, 0.0]

    def recenter_tilt(self) -> bool:
        with self._lock:
            has_sample = self._previous_tilt[0] is not None and self._previous_tilt[1] is not None
            if has_sample:
                self._tilt_baseline = list(self._tilt)
                self._previous_tilt = list(self._tilt)
                self._tilt_recenter_pending = False
            else:
                self._tilt_baseline = [None, None]
                self._previous_tilt = [None, None]
                self._tilt_recenter_pending = True
            self._tilt_recenter_completed = False
            self._mouse_remainder = [0.0, 0.0]
            return has_sample

    def consume_gyro_calibration_completed(self) -> bool:
        with self._lock:
            value = self._gyro_calibration_completed
            self._gyro_calibration_completed = False
            return value

    def consume_tilt_recenter_completed(self) -> bool:
        with self._lock:
            value = self._tilt_recenter_completed
            self._tilt_recenter_completed = False
            return value

    @property
    def gyro_calibrating(self) -> bool:
        with self._lock:
            return self._gyro_calibration_remaining > 0

    def process(self, packet: MotionPacket, settings: MotionControlSettings | dict) -> MotionFrame:
        if isinstance(settings, dict):
            settings = MotionControlSettings.from_mapping(settings)
        with self._lock:
            if not settings.enabled:
                self._active_directions.clear()

            mouse_delta = [0.0, 0.0]
            for sample in sorted(packet.samples, key=lambda item: item.timestamp_us):
                if sample.sensor_type == MOTION_SENSOR_GYRO:
                    if packet.gyro_raw_per_dps_x1000 <= 0:
                        continue
                    scale = 1000.0 / packet.gyro_raw_per_dps_x1000
                    raw = [sample.x * scale, sample.y * scale, sample.z * scale]
                    if self._gyro_calibration_remaining > 0:
                        for axis in range(3):
                            self._gyro_calibration_sum[axis] += raw[axis]
                        self._gyro_calibration_count += 1
                        self._gyro_calibration_remaining -= 1
                        if self._gyro_calibration_remaining == 0 and self._gyro_calibration_count:
                            self._gyro_bias = [
                                value / self._gyro_calibration_count for value in self._gyro_calibration_sum
                            ]
                            self._gyro_calibration_completed = True
                        self._rate = [0.0, 0.0]
                        self._last_gyro_timestamp_us = sample.timestamp_us
                        continue

                    corrected = [raw[i] - self._gyro_bias[i] for i in range(3)]
                    x = corrected[settings.x_axis]
                    y = corrected[settings.y_axis]
                    if settings.invert_x:
                        x = -x
                    if settings.invert_y:
                        y = -y
                    self._rate = [x, y]

                    previous = self._last_gyro_timestamp_us
                    if previous > 0 and sample.timestamp_us > previous and settings.mode == "gyroscope":
                        dt = (sample.timestamp_us - previous) / 1_000_000.0
                        if 0.001 <= dt <= 0.05:
                            mouse_delta[0] += x * dt * MOUSE_PIXELS_PER_DEGREE
                            mouse_delta[1] += y * dt * MOUSE_PIXELS_PER_DEGREE
                    self._last_gyro_timestamp_us = sample.timestamp_us

                elif sample.sensor_type == MOTION_SENSOR_ACCEL:
                    if packet.accel_raw_per_g <= 0:
                        continue
                    ax, ay, az = (
                        sample.x / packet.accel_raw_per_g,
                        sample.y / packet.accel_raw_per_g,
                        sample.z / packet.accel_raw_per_g,
                    )
                    roll = math.degrees(math.atan2(ay, az))
                    pitch = math.degrees(math.atan2(-ax, math.sqrt(ay * ay + az * az)))
                    measured = (roll, pitch)
                    x = measured[settings.tilt_x_axis]
                    y = measured[settings.tilt_y_axis]
                    if settings.invert_x:
                        x = -x
                    if settings.invert_y:
                        y = -y
                    current = [x, y]
                    self._tilt = current

                    if self._tilt_baseline[0] is None:
                        self._tilt_baseline[0] = x
                    if self._tilt_baseline[1] is None:
                        self._tilt_baseline[1] = y
                    if self._tilt_recenter_pending:
                        self._tilt_baseline = [x, y]
                        self._tilt_recenter_pending = False
                        self._tilt_recenter_completed = True

                    old = self._previous_tilt
                    if settings.mode == "tilt" and old[0] is not None and old[1] is not None:
                        mouse_delta[0] += (x - old[0]) * MOUSE_PIXELS_PER_DEGREE
                        mouse_delta[1] += (y - old[1]) * MOUSE_PIXELS_PER_DEGREE
                    self._previous_tilt = current

            if settings.mode == "gyroscope":
                nx = self._apply_deadzone(self._rate[0] / GYRO_FULL_SCALE_DPS, settings)
                ny = self._apply_deadzone(self._rate[1] / GYRO_FULL_SCALE_DPS, settings)
            else:
                base_x = self._tilt_baseline[0] if self._tilt_baseline[0] is not None else self._tilt[0]
                base_y = self._tilt_baseline[1] if self._tilt_baseline[1] is not None else self._tilt[1]
                nx = self._apply_deadzone((self._tilt[0] - base_x) / TILT_FULL_SCALE_DEGREES, settings)
                ny = self._apply_deadzone((self._tilt[1] - base_y) / TILT_FULL_SCALE_DEGREES, settings)

            # Apply axis suppression once, before building any output. This keeps
            # joystick, D-pad and relative-mouse behavior consistent.
            if settings.disable_x:
                nx = 0.0
                mouse_delta[0] = 0.0
                self._mouse_remainder[0] = 0.0
            if settings.disable_y:
                ny = 0.0
                mouse_delta[1] = 0.0
                self._mouse_remainder[1] = 0.0

            if not settings.enabled:
                self._active_directions.clear()
                return MotionFrame()

            self._update_directions(nx, ny, settings.button_threshold)
            dx = self._take_whole(mouse_delta[0], 0)
            dy = self._take_whole(mouse_delta[1], 1)
            return MotionFrame(
                stick_x=max(-STICK_RANGE, min(STICK_RANGE, round(nx * STICK_RANGE))),
                stick_y=max(-STICK_RANGE, min(STICK_RANGE, round(ny * STICK_RANGE))),
                mouse_dx=max(-127, min(127, dx)),
                mouse_dy=max(-127, min(127, dy)),
                directions=frozenset(self._active_directions),
            )

    def _apply_deadzone(self, value: float, settings: MotionControlSettings) -> float:
        scaled = max(-1.0, min(1.0, value * settings.sensitivity / 100.0))
        deadzone = settings.deadzone / 100.0
        magnitude = abs(scaled)
        if magnitude <= deadzone:
            return 0.0
        return math.copysign((magnitude - deadzone) / (1.0 - deadzone), scaled)

    def _update_directions(self, x: float, y: float, threshold_percent: int) -> None:
        threshold = max(20, min(90, int(threshold_percent))) / 100.0
        release = max(0.0, threshold - 0.12)
        for name, value in (
            ("MOTION_UP", y), ("MOTION_DOWN", -y),
            ("MOTION_RIGHT", x), ("MOTION_LEFT", -x),
        ):
            edge = release if name in self._active_directions else threshold
            if value >= edge:
                self._active_directions.add(name)
            else:
                self._active_directions.discard(name)

    def _take_whole(self, value: float, axis: int) -> int:
        exact = value + self._mouse_remainder[axis]
        whole = int(exact)
        self._mouse_remainder[axis] = exact - whole
        return whole

    def reset_tilt_reference(self) -> None:
        with self._lock:
            self._tilt = [0.0, 0.0]
            self._tilt_baseline = [None, None]
            self._previous_tilt = [None, None]
            self._mouse_remainder = [0.0, 0.0]

    def clear_output_state(self) -> None:
        with self._lock:
            self._rate = [0.0, 0.0]
            self._tilt = [0.0, 0.0]
            self._tilt_baseline = [None, None]
            self._previous_tilt = [None, None]
            self._last_gyro_timestamp_us = 0
            self._mouse_remainder = [0.0, 0.0]
            self._active_directions.clear()
