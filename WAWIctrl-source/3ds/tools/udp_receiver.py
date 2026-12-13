#!/usr/bin/env python3
"""Receptor de diagnóstico para el protocolo UDP de WAWIctrl for 3DS (20 bytes)."""

import argparse
import socket
import struct
import sys
import time

PACKET = struct.Struct(">4sBBHIhhHH")
ACK = struct.Struct(">4sBBH")
PORT_DEFAULT = 4950
BUTTONS = [
    (0, "A"), (1, "B"), (2, "X"), (3, "Y"),
    (4, "L"), (5, "R"), (6, "START"), (7, "SELECT"),
    (8, "UP"), (9, "DOWN"), (10, "LEFT"), (11, "RIGHT"),
]


def encode_ack(sequence: int) -> bytes:
    """Build the 3DCA v1 acknowledgement used by the 3DS connection indicator."""
    return ACK.pack(b"3DCA", 1, 0, sequence & 0xFFFF)


def decode(data: bytes):
    if len(data) != PACKET.size:
        return None
    magic, version, flags, sequence, buttons, cx, cy, tx, ty = PACKET.unpack(data)
    if magic != b"3DCP" or version != 1:
        return None
    pressed = [name for bit, name in BUTTONS if buttons & (1 << bit)]
    return sequence, pressed, cx, cy, bool(flags & 1), tx, ty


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
                    seq, pressed, cx, cy, touching, tx, ty = decoded
                    # Mirror Android's 3DCA v1 acknowledgement so the 3DS
                    # diagnostic screen can confirm this receiver is alive.
                    sock.sendto(encode_ack(seq), address)
                    valid_count += 1
                    keys = ",".join(pressed) if pressed else "ninguno"
                    touch_text = f"{tx},{ty}" if touching else "no"
                    current_line = (
                        f"3DS {address[0]} | UDP:{raw_count} validos:{valid_count} "
                        f"seq:{seq:5d} | botones:[{keys}] | pad:{cx:4d},{cy:4d} "
                        f"| touch:{touch_text}"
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
