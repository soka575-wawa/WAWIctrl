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
