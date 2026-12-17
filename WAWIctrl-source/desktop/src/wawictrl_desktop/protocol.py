"""Binary codec and sequence handling for the existing WAWIctrl 3DCP protocol."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Optional

PACKET_MAGIC = b"3DCP"
ACK_MAGIC = b"3DCA"
V1_SIZE = 20
V2_SIZE = 26
ACK_SIZE = 8
DEFAULT_PORT = 4950

FLAG_TOUCH_ACTIVE = 1 << 0
FLAG_L2_DIGITAL = 1 << 1
FLAG_R2_DIGITAL = 1 << 2
FLAG_L2_PRESSED = 1 << 3
FLAG_R2_PRESSED = 1 << 4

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
        )


def decode_packet(data: bytes | bytearray | memoryview) -> Optional[ControllerPacket]:
    """Decode exactly one 3DCP v1 or v2 datagram; return None for invalid input."""
    view = memoryview(data)
    if len(view) < 5 or bytes(view[:4]) != PACKET_MAGIC:
        return None

    version = int(view[4])
    expected = V1_SIZE if version == 1 else V2_SIZE if version == 2 else -1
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
