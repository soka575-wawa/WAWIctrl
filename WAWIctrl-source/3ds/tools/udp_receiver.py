#!/usr/bin/env python3
"""Diagnostic UDP receiver for WAWIctrl for 3DS (3DCP v1, v2 and v4)."""

import argparse
import socket
import struct
import sys
import time
from typing import NamedTuple

PACKET_V1 = struct.Struct(">4sBBHIhhHH")
PACKET_V2 = struct.Struct(">4sBBHIhhHHhhBB")
PACKET_V4 = struct.Struct(">4sBBHIhhHHhhBBBBhh")
PACKET_V5 = struct.Struct(">4sBBHIhhHHhhBBBBhhhhB")
ACK = struct.Struct(">4sBBH")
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


def encode_ack(sequence: int) -> bytes:
    """Build the 3DCA v1 acknowledgement used by the 3DS connection indicator."""
    return ACK.pack(b"3DCA", 1, 0, sequence & 0xFFFF)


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
    else:
        return None

    if version < 3:
        new3ds_inputs_enabled = False
        physical_enabled = touchscreen_enabled = True
        touchpad_contact = mouse_left_click = mouse_right_click = False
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
    )


def describe_trigger(analog_value: int, digital_mode: bool, digital_pressed: bool) -> str:
    if digital_mode:
        return "D:ON" if digital_pressed else "D:OFF"
    return f"A:{analog_value:03d}"


def main():
    parser = argparse.ArgumentParser(description="Escucha paquetes de WAWIctrl for 3DS")
    parser.add_argument("--port", type=int, default=PORT_DEFAULT)
    args = parser.parse_args()
    if not 1024 <= args.port <= 65535:
        parser.error("--port debe estar entre 1024 y 65535")

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind(("0.0.0.0", args.port))
    sock.settimeout(0.25)

    print(f"Escuchando UDP en 0.0.0.0:{args.port}")
    print("Enciende WAWIctrl for 3DS en la consola. Ctrl+C para salir.\n")

    last_datagram = 0.0
    last_draw = 0.0
    raw_count = 0
    valid_count = 0
    invalid_count = 0
    current_line = "Esperando paquetes UDP..."

    try:
        while True:
            now = time.monotonic()
            try:
                data, address = sock.recvfrom(256)
                raw_count += 1
                decoded = decode(data)
                last_datagram = time.monotonic()
                if decoded is None:
                    invalid_count += 1
                    current_line = (
                        f"UDP recibido de {address[0]}, pero formato incorrecto: "
                        f"{len(data)} bytes | datagramas:{raw_count} invalidos:{invalid_count}"
                    )
                else:
                    # The 3DS expects this acknowledgement for both packet versions.
                    sock.sendto(encode_ack(decoded.sequence), address)
                    valid_count += 1
                    keys = ",".join(decoded.pressed) if decoded.pressed else "ninguno"
                    touch_text = (
                        f"{decoded.touch_x},{decoded.touch_y}"
                        if decoded.touch_active else "no"
                    )
                    current_line = (
                        f"3DCP v{decoded.protocol_version} {address[0]} | "
                        f"UDP:{raw_count} validos:{valid_count} seq:{decoded.sequence:5d} | "
                        f"botones:[{keys}] | pad:{decoded.circle_x:4d},{decoded.circle_y:4d} "
                        f"| touch:{touch_text}"
                    )
                    if decoded.protocol_version >= 2:
                        left = describe_trigger(
                            decoded.left_trigger,
                            decoded.left_trigger_digital,
                            decoded.left_trigger_pressed,
                        )
                        right = describe_trigger(
                            decoded.right_trigger,
                            decoded.right_trigger_digital,
                            decoded.right_trigger_pressed,
                        )
                        current_line += (
                            f" | RS:{decoded.right_stick_x:4d},{decoded.right_stick_y:4d}"
                            f" L2:{left} R2:{right}"
                        )
                    if decoded.protocol_version >= 3:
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
            except socket.timeout:
                if last_datagram and (now - last_datagram) > 1.0:
                    current_line = "SIN DATOS: no llegan paquetes (IP, Wi-Fi o firewall)"
                elif not last_datagram:
                    current_line = "Esperando paquetes UDP..."

            now = time.monotonic()
            if now - last_draw >= 0.15:
                sys.stdout.write("\r" + current_line[:150].ljust(150))
                sys.stdout.flush()
                last_draw = now
    except KeyboardInterrupt:
        print("\nReceptor cerrado.")
    finally:
        sock.close()


if __name__ == "__main__":
    main()
