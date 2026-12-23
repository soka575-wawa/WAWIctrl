"""Binary codec and sequence handling for the existing WAWIctrl 3DCP protocol."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Optional

PACKET_MAGIC = b"3DCP"
ACK_MAGIC = b"3DCA"
V1_SIZE = 20
V2_SIZE = 26
V3_SIZE = 44
ACK_SIZE = 8
DEFAULT_PORT = 4950

FLAG_TOUCH_ACTIVE = 1 << 0
FLAG_L2_DIGITAL = 1 << 1
FLAG_R2_DIGITAL = 1 << 2
FLAG_L2_PRESSED = 1 << 3
FLAG_R2_PRESSED = 1 << 4

SOURCE_GYRO_ACTIVE = 1 << 0
SOURCE_ACCEL_ACTIVE = 1 << 1
SOURCE_PHYSICAL_ENABLED = 1 << 2
SOURCE_TOUCHSCREEN_ENABLED = 1 << 3

TOUCHPAD_CONTACT = 1 << 0
TOUCHPAD_LEFT_CLICK = 1 << 1
TOUCHPAD_RIGHT_CLICK = 1 << 2

BUTTON_NAMES = (
    "A", "B", "X", "Y", "L", "R", "START", "SELECT",
    "UP", "DOWN", "LEFT", "RIGHT", "L3", "R3",
)
MACRO_NAMES = ("M1", "M2", "M3", "M4")


@dataclass(frozen=True, slots=True)
class ControllerPacket:
    sequence: int
    buttons: int
    circle_x: int
    circle_y: int
    touching: bool
    touch_x: int
    touch_y: int
    protocol_version: int = 1
    right_stick_x: int = 0
    right_stick_y: int = 0
    left_trigger: int = 0
    right_trigger: int = 0
    left_trigger_digital: bool = False
    right_trigger_digital: bool = False
    left_trigger_pressed: bool = False
    right_trigger_pressed: bool = False
    gyro_active: bool = False
    accel_active: bool = False
    physical_enabled: bool = True
    touchscreen_enabled: bool = True
    touchpad_contact: bool = False
    mouse_dx: int = 0
    mouse_dy: int = 0
    mouse_left_click: bool = False
    mouse_right_click: bool = False
    gyro_x: int = 0
    gyro_y: int = 0
    gyro_z: int = 0
    accel_x: int = 0
    accel_y: int = 0
    accel_z: int = 0

    def pressed(self, bit: int) -> bool:
        return bool(self.buttons & (1 << bit))

    def macro_pressed(self, index: int) -> bool:
        if not 0 <= index < 4:
            return False
        return self.pressed(14 + index)

    def same_state(self, other: "ControllerPacket") -> bool:
        return (
            self.buttons == other.buttons
            and self.circle_x == other.circle_x
            and self.circle_y == other.circle_y
            and self.right_stick_x == other.right_stick_x
            and self.right_stick_y == other.right_stick_y
            and self.left_trigger == other.left_trigger
            and self.right_trigger == other.right_trigger
            and self.left_trigger_digital == other.left_trigger_digital
            and self.right_trigger_digital == other.right_trigger_digital
            and self.left_trigger_pressed == other.left_trigger_pressed
            and self.right_trigger_pressed == other.right_trigger_pressed
            and self.touching == other.touching
            and (not self.touching or (self.touch_x, self.touch_y) == (other.touch_x, other.touch_y))
            and self.protocol_version == other.protocol_version
            and self.gyro_active == other.gyro_active
            and self.accel_active == other.accel_active
            and self.physical_enabled == other.physical_enabled
            and self.touchscreen_enabled == other.touchscreen_enabled
            and self.touchpad_contact == other.touchpad_contact
            and self.mouse_dx == other.mouse_dx and self.mouse_dy == other.mouse_dy
            and self.mouse_left_click == other.mouse_left_click
            and self.mouse_right_click == other.mouse_right_click
            and self.gyro_x == other.gyro_x and self.gyro_y == other.gyro_y
            and self.gyro_z == other.gyro_z
            and self.accel_x == other.accel_x and self.accel_y == other.accel_y
            and self.accel_z == other.accel_z
        )


def decode_packet(data: bytes | bytearray | memoryview) -> Optional[ControllerPacket]:
    """Decode exactly one 3DCP v1/v2/v3 datagram; return None for invalid input."""
    view = memoryview(data)
    if len(view) < 5 or bytes(view[:4]) != PACKET_MAGIC:
        return None

    version = int(view[4])
    expected = V1_SIZE if version == 1 else V2_SIZE if version == 2 else V3_SIZE if version == 3 else -1
    if len(view) != expected:
        return None

    flags = int(view[5])
    sequence = int.from_bytes(view[6:8], "big", signed=False)
    buttons = int.from_bytes(view[8:12], "big", signed=False)
    circle_x = int.from_bytes(view[12:14], "big", signed=True)
    circle_y = int.from_bytes(view[14:16], "big", signed=True)
    touch_x = int.from_bytes(view[16:18], "big", signed=False)
    touch_y = int.from_bytes(view[18:20], "big", signed=False)

    if version == 1:
        right_stick_x = right_stick_y = 0
        left_trigger = right_trigger = 0
        l2_digital = r2_digital = l2_pressed = r2_pressed = False
    else:
        right_stick_x = int.from_bytes(view[20:22], "big", signed=True)
        right_stick_y = int.from_bytes(view[22:24], "big", signed=True)
        left_trigger = int(view[24])
        right_trigger = int(view[25])
        l2_digital = bool(flags & FLAG_L2_DIGITAL)
        r2_digital = bool(flags & FLAG_R2_DIGITAL)
        l2_pressed = bool(flags & FLAG_L2_PRESSED)
        r2_pressed = bool(flags & FLAG_R2_PRESSED)

    gyro_active = accel_active = False
    physical_enabled = touchscreen_enabled = True
    touchpad_contact = mouse_left_click = mouse_right_click = False
    mouse_dx = mouse_dy = gyro_x = gyro_y = gyro_z = accel_x = accel_y = accel_z = 0
    if version == 3:
        source_flags = int(view[26])
        touchpad_flags = int(view[27])
        physical_enabled = bool(source_flags & SOURCE_PHYSICAL_ENABLED)
        touchscreen_enabled = bool(source_flags & SOURCE_TOUCHSCREEN_ENABLED)
        gyro_active = bool(source_flags & SOURCE_GYRO_ACTIVE)
        accel_active = bool(source_flags & SOURCE_ACCEL_ACTIVE)
        touchpad_contact = bool(touchpad_flags & TOUCHPAD_CONTACT)
        mouse_left_click = bool(touchpad_flags & TOUCHPAD_LEFT_CLICK)
        mouse_right_click = bool(touchpad_flags & TOUCHPAD_RIGHT_CLICK)
        mouse_dx = int.from_bytes(view[28:30], "big", signed=True)
        mouse_dy = int.from_bytes(view[30:32], "big", signed=True)
        gyro_x = int.from_bytes(view[32:34], "big", signed=True)
        gyro_y = int.from_bytes(view[34:36], "big", signed=True)
        gyro_z = int.from_bytes(view[36:38], "big", signed=True)
        accel_x = int.from_bytes(view[38:40], "big", signed=True)
        accel_y = int.from_bytes(view[40:42], "big", signed=True)
        accel_z = int.from_bytes(view[42:44], "big", signed=True)

    return ControllerPacket(
        sequence=sequence,
        buttons=buttons,
        circle_x=circle_x,
        circle_y=circle_y,
        touching=bool(flags & FLAG_TOUCH_ACTIVE),
        touch_x=touch_x,
        touch_y=touch_y,
        protocol_version=version,
        right_stick_x=right_stick_x,
        right_stick_y=right_stick_y,
        left_trigger=left_trigger,
        right_trigger=right_trigger,
        left_trigger_digital=l2_digital,
        right_trigger_digital=r2_digital,
        left_trigger_pressed=l2_pressed,
        right_trigger_pressed=r2_pressed,
        gyro_active=gyro_active,
        accel_active=accel_active,
        physical_enabled=physical_enabled,
        touchscreen_enabled=touchscreen_enabled,
        touchpad_contact=touchpad_contact,
        mouse_dx=mouse_dx,
        mouse_dy=mouse_dy,
        mouse_left_click=mouse_left_click,
        mouse_right_click=mouse_right_click,
        gyro_x=gyro_x, gyro_y=gyro_y, gyro_z=gyro_z,
        accel_x=accel_x, accel_y=accel_y, accel_z=accel_z,
    )


def encode_ack(sequence: int) -> bytes:
    """Build the unchanged 3DCA v1 acknowledgement."""
    sequence &= 0xFFFF
    return ACK_MAGIC + bytes((1, 0, (sequence >> 8) & 0xFF, sequence & 0xFF))


class SequenceTracker:
    """Reject duplicate/out-of-order packets per sender endpoint; accept session restarts."""

    def __init__(self, idle_reset_seconds: float = 1.8) -> None:
        self.idle_reset_seconds = idle_reset_seconds
        self._sender: Optional[tuple[str, int]] = None
        self._sequence: Optional[int] = None
        self._received_at: Optional[float] = None

    def accept(self, sender: tuple[str, int], sequence: int, now: float) -> tuple[bool, int, bool]:
        """Return (accepted, estimated_gap, session_reset)."""
        reset = (
            self._sender != sender
            or self._received_at is None
            or now - self._received_at > self.idle_reset_seconds
        )
        if reset:
            self._sender = sender
            self._sequence = sequence
            self._received_at = now
            return True, 0, True

        previous = self._sequence
        if previous is None:
            self._sequence = sequence
            self._received_at = now
            return True, 0, True

        delta = (sequence - previous) & 0xFFFF
        if delta == 0 or delta >= 0x8000:
            return False, 0, False

        self._sequence = sequence
        self._received_at = now
        return True, max(0, delta - 1), False

    def reset(self) -> None:
        self._sender = None
        self._sequence = None
        self._received_at = None
