"""Build a single-file WAWIctrl Desktop executable for the current OS."""
from __future__ import annotations
import shutil
import subprocess
import struct
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
ICON = ROOT / "src" / "wawictrl_desktop" / "assets" / "wawictrl-icon.png"


def _write_png_ico(png_path: Path, ico_path: Path) -> None:
    """Wrap the app PNG in a Windows ICO container (supported by modern Windows)."""
    png = png_path.read_bytes()
    if len(png) < 24 or png[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit(f"Invalid PNG application icon: {png_path}")
    width, height = struct.unpack(">II", png[16:24])
    if not (1 <= width <= 256 and 1 <= height <= 256):
        raise SystemExit(f"Unsupported Windows icon dimensions: {width}x{height}")
    entry = struct.pack(
        "<BBBBHHII", width % 256, height % 256, 0, 0, 1, 32, len(png), 22
    )
    ico_path.write_bytes(struct.pack("<HHH", 0, 1, 1) + entry + png)


def main() -> int:
    if sys.platform not in ("win32", "linux"):
        raise SystemExit("WAWIctrl Desktop packaging supports Windows and Linux only.")
    if not ICON.is_file():
        raise SystemExit(f"Missing application icon: {ICON}")
    for path in (ROOT / "build", ROOT / "dist"):
        if path.exists():
            shutil.rmtree(path)
    separator = ";" if sys.platform == "win32" else ":"
    command = [
        sys.executable, "-m", "PyInstaller", "--noconfirm", "--clean",
        "--onefile", "--windowed", "--name", "WAWIctrlDesktop",
        "--paths", str(ROOT / "src"),
        "--collect-submodules", "vgamepad" if sys.platform == "win32" else "evdev",
        "--add-data", f"{ICON}{separator}wawictrl_desktop/assets",
        "--hidden-import", "vgamepad" if sys.platform == "win32" else "evdev",
        str(ROOT / "build_entry.py"),
    ]
    if sys.platform == "win32":
        command += ["--collect-binaries", "vgamepad"]
    else:
        # Linux VDS4Gamepad exposes gyro/accelerometer as a dedicated evdev
        # sensor device; collect its dynamic imports as well as the mouse evdev
        # backend. libevdev's shared library remains a system runtime dependency.
        command += [
            "--collect-submodules", "vgamepad",
            "--collect-submodules", "libevdev",
            "--collect-binaries", "libevdev",
            "--hidden-import", "vgamepad",
            "--hidden-import", "libevdev",
        ]
    print("Building one-file WAWIctrl Desktop for", sys.platform)
    with tempfile.TemporaryDirectory(prefix="wawictrl-icon-") as temp_dir:
        if sys.platform == "win32":
            ico_path = Path(temp_dir) / "wawictrl-icon.ico"
            _write_png_ico(ICON, ico_path)
            command += ["--icon", str(ico_path)]
        subprocess.run(command, cwd=ROOT, check=True)
    output = ROOT / "dist" / ("WAWIctrlDesktop.exe" if sys.platform == "win32" else "WAWIctrlDesktop")
    if not output.is_file():
        raise SystemExit(f"Expected executable was not created: {output}")
    print(f"Build complete: {output} ({output.stat().st_size:,} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
