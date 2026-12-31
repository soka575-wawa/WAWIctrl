#!/usr/bin/env python3
"""Convert the repository's RGBA8 PNG logo to an RGB565 C header for 3DS."""

from __future__ import annotations

import pathlib
import struct
import sys
import zlib

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def paeth(a: int, b: int, c: int) -> int:
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def read_rgba_png(path: pathlib.Path) -> tuple[int, int, bytes]:
    raw = path.read_bytes()
    if not raw.startswith(PNG_SIGNATURE):
        raise ValueError("Expected a PNG image.")
    offset = len(PNG_SIGNATURE)
    width = height = bit_depth = color_type = interlace = None
    compressed = bytearray()
    while offset + 12 <= len(raw):
        size = struct.unpack_from(">I", raw, offset)[0]
        kind = raw[offset + 4:offset + 8]
        start, end = offset + 8, offset + 8 + size
        if end + 4 > len(raw):
            raise ValueError("Truncated PNG chunk.")
        payload = raw[start:end]
        if kind == b"IHDR":
            width, height, bit_depth, color_type, compression, filtering, interlace = struct.unpack(
                ">IIBBBBB", payload
            )
            if compression != 0 or filtering != 0:
                raise ValueError("Unsupported PNG compression/filter method.")
        elif kind == b"IDAT":
            compressed.extend(payload)
        elif kind == b"IEND":
            break
        offset = end + 4
    if (width is None or height is None or bit_depth != 8 or
            color_type != 6 or interlace != 0):
        raise ValueError("Expected a non-interlaced RGBA8 PNG.")
    row_bytes = width * 4
    decoded = zlib.decompress(bytes(compressed))
    if len(decoded) != height * (row_bytes + 1):
        raise ValueError("Unexpected decompressed PNG size.")
    pixels = bytearray(height * row_bytes)
    offset = 0
    for y in range(height):
        filter_type = decoded[offset]
        offset += 1
        row = bytearray(decoded[offset:offset + row_bytes])
        offset += row_bytes
        previous = pixels[(y - 1) * row_bytes:y * row_bytes] if y else None
        for i in range(row_bytes):
            left = row[i - 4] if i >= 4 else 0
            above = previous[i] if previous is not None else 0
            upper_left = previous[i - 4] if previous is not None and i >= 4 else 0
            if filter_type == 1:
                row[i] = (row[i] + left) & 0xFF
            elif filter_type == 2:
                row[i] = (row[i] + above) & 0xFF
            elif filter_type == 3:
                row[i] = (row[i] + ((left + above) // 2)) & 0xFF
            elif filter_type == 4:
                row[i] = (row[i] + paeth(left, above, upper_left)) & 0xFF
            elif filter_type != 0:
                raise ValueError(f"Unsupported PNG filter {filter_type}.")
        pixels[y * row_bytes:(y + 1) * row_bytes] = row
    return width, height, bytes(pixels)


def resize_rgba_area(width: int, height: int, pixels: bytes,
                    output_width: int = 54, output_height: int = 54) -> tuple[int, int, bytes]:
    """Downsample RGBA using area coverage and premultiplied-alpha averaging."""
    if width == output_width and height == output_height:
        return width, height, pixels
    output = bytearray(output_width * output_height * 4)
    for dy in range(output_height):
        top = dy * height / output_height
        bottom = (dy + 1) * height / output_height
        for dx in range(output_width):
            left = dx * width / output_width
            right = (dx + 1) * width / output_width
            total_weight = alpha_sum = 0.0
            red_sum = green_sum = blue_sum = 0.0
            for sy in range(int(top), int(bottom) + 1):
                if sy >= height:
                    continue
                wy = min(bottom, sy + 1) - max(top, sy)
                if wy <= 0:
                    continue
                for sx in range(int(left), int(right) + 1):
                    if sx >= width:
                        continue
                    wx = min(right, sx + 1) - max(left, sx)
                    weight = wx * wy
                    if weight <= 0:
                        continue
                    index = (sy * width + sx) * 4
                    red, green, blue, alpha = pixels[index:index + 4]
                    weighted_alpha = alpha * weight
                    total_weight += weight
                    alpha_sum += weighted_alpha
                    red_sum += red * weighted_alpha
                    green_sum += green * weighted_alpha
                    blue_sum += blue * weighted_alpha
            index = (dy * output_width + dx) * 4
            if total_weight:
                output[index] = round(red_sum / alpha_sum) if alpha_sum else 0
                output[index + 1] = round(green_sum / alpha_sum) if alpha_sum else 0
                output[index + 2] = round(blue_sum / alpha_sum) if alpha_sum else 0
                output[index + 3] = round(alpha_sum / total_weight)
    return output_width, output_height, bytes(output)


def c_array(values: list[int] | bytearray, per_line: int, fmt: str) -> str:
    lines = []
    for start in range(0, len(values), per_line):
        lines.append("    " + ", ".join(fmt(v) for v in values[start:start + per_line]))
    return ",\n".join(lines)


def convert(source: pathlib.Path, destination: pathlib.Path) -> None:
    width, height, rgba = read_rgba_png(source)
    width, height, rgba = resize_rgba_area(width, height, rgba, 54, 54)
    rgb565: list[int] = []
    opaque = bytearray((width * height + 7) // 8)
    for index in range(width * height):
        r, g, b, a = rgba[index * 4:index * 4 + 4]
        rgb565.append((((r * 31 + 127) // 255) << 11) |
                      (((g * 63 + 127) // 255) << 5) |
                      ((b * 31 + 127) // 255))
        if a >= 128:
            opaque[index >> 3] |= 1 << (index & 7)
    header = (
        "#ifndef WAWICTRL_LOGO_GENERATED_H\n#define WAWICTRL_LOGO_GENERATED_H\n"
        "#include <stdint.h>\n"
        f"#define WAWICTRL_LOGO_WIDTH {width}u\n"
        f"#define WAWICTRL_LOGO_HEIGHT {height}u\n"
        f"static const uint16_t wawictrlLogoPixels[{width * height}] = {{\n"
        f"{c_array(rgb565, 12, lambda v: f'0x{v:04X}u')}\n}};\n"
        f"static const uint8_t wawictrlLogoOpaqueMask[{len(opaque)}] = {{\n"
        f"{c_array(opaque, 16, lambda v: f'0x{v:02X}u')}\n}};\n#endif\n"
    )
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(header, encoding="utf-8")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: png_to_rgb565_header.py INPUT.png OUTPUT.h")
    convert(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]))
