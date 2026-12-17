"""Build a single-file WAWIctrl Desktop executable for the current OS."""
from __future__ import annotations
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
ICON = ROOT / "src" / "wawictrl_desktop" / "assets" / "wawictrl-icon.png"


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
    print("Building one-file WAWIctrl Desktop for", sys.platform)
    subprocess.run(command, cwd=ROOT, check=True)
    output = ROOT / "dist" / ("WAWIctrlDesktop.exe" if sys.platform == "win32" else "WAWIctrlDesktop")
    if not output.is_file():
        raise SystemExit(f"Expected executable was not created: {output}")
    print(f"Build complete: {output} ({output.stat().st_size:,} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
