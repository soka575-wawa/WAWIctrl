"""Persistent desktop settings and three per-game keyboard profiles."""

from __future__ import annotations

import json
import os
import sys
from pathlib import Path
from typing import Any

DEFAULT_KEY_MAP = {
    "A": "Z", "B": "X", "X": "C", "Y": "V",
    "L": "Q", "R": "E", "START": "ENTER", "SELECT": "ESC",
    "UP": "W", "DOWN": "S", "LEFT": "A", "RIGHT": "D",
    "L3": "NONE", "R3": "NONE", "L2": "NONE", "R2": "NONE",
}
DEFAULT_MACRO_MAP = {"M1": "NONE", "M2": "NONE", "M3": "NONE", "M4": "NONE"}

PALETTES = {
    "Violeta": {
        "background": "#0b0d12", "card": "#151b27", "muted": "#939db1",
        "active": "#31be8b", "accent": "#9b8cff",
    },
    "Azul": {
        "background": "#090f18", "card": "#131f2f", "muted": "#91a6be",
        "active": "#31be8b", "accent": "#4ba6ff",
    },
    "Esmeralda": {
        "background": "#09110e", "card": "#14221c", "muted": "#97afa3",
        "active": "#37cf94", "accent": "#43c591",
    },
    "Ámbar": {
        "background": "#14100a", "card": "#272015", "muted": "#b7a98f",
        "active": "#53ca97", "accent": "#efb544",
    },
    "Rosa": {
        "background": "#140b13", "card": "#271725", "muted": "#b59db1",
        "active": "#37c793", "accent": "#e77bc2",
    },
}


def config_directory() -> Path:
    if sys.platform == "win32":
        root = os.environ.get("APPDATA") or str(Path.home() / "AppData" / "Roaming")
        return Path(root) / "WAWIctrl"
    if sys.platform == "darwin":
        return Path.home() / "Library" / "Application Support" / "WAWIctrl"
    root = os.environ.get("XDG_CONFIG_HOME")
    return (Path(root) if root else Path.home() / ".config") / "wawictrl"


def defaults() -> dict[str, Any]:
    return {
        "language": "es",
        "theme": "Violeta",
        "port": 4950,
        "mode": "gamepad",
        "autostart": True,
        "deadzone": 8,
        "sensitivity": 100,
        "keyboard_mapping": dict(DEFAULT_KEY_MAP),
        "macro_mapping": dict(DEFAULT_MACRO_MAP),
        "profiles": {"1": None, "2": None, "3": None},
    }


class SettingsStore:
    def __init__(self) -> None:
        self.path = config_directory() / "settings.json"
        self.data = defaults()
        self.load()

    def load(self) -> dict[str, Any]:
        if self.path.exists():
            try:
                stored = json.loads(self.path.read_text(encoding="utf-8"))
                base = defaults()
                base.update({k: v for k, v in stored.items() if k in base})
                base["keyboard_mapping"] = {**DEFAULT_KEY_MAP, **stored.get("keyboard_mapping", {})}
                base["macro_mapping"] = {**DEFAULT_MACRO_MAP, **stored.get("macro_mapping", {})}
                base["profiles"] = {**base["profiles"], **stored.get("profiles", {})}
                if base["language"] not in ("es", "en"):
                    base["language"] = "es"
                if base["theme"] not in PALETTES:
                    base["theme"] = "Violeta"
                base["port"] = min(65535, max(1024, int(base["port"])))
                base["deadzone"] = min(50, max(0, int(base["deadzone"])))
                base["sensitivity"] = min(150, max(50, int(base["sensitivity"])))
                if base["mode"] not in ("gamepad", "keyboard"):
                    base["mode"] = "gamepad"
                self.data = base
            except (OSError, ValueError, TypeError, json.JSONDecodeError):
                self.data = defaults()
        return self.data

    def save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        temporary = self.path.with_suffix(".tmp")
        temporary.write_text(json.dumps(self.data, ensure_ascii=False, indent=2), encoding="utf-8")
        temporary.replace(self.path)

    def reset(self) -> dict[str, Any]:
        """Restore factory defaults, including all saved game profiles."""
        self.data = defaults()
        self.save()
        return self.data

    def save_profile(self, slot: int) -> None:
        if slot not in (1, 2, 3):
            raise ValueError("Profile slot must be 1, 2 or 3")
        self.data["profiles"][str(slot)] = {
            "keyboard_mapping": dict(self.data["keyboard_mapping"]),
            "macro_mapping": dict(self.data["macro_mapping"]),
            "deadzone": self.data["deadzone"],
            "sensitivity": self.data["sensitivity"],
        }
        self.save()

    def load_profile(self, slot: int) -> bool:
        if slot not in (1, 2, 3):
            raise ValueError("Profile slot must be 1, 2 or 3")
        profile = self.data["profiles"].get(str(slot))
        if not profile:
            return False
        self.data["keyboard_mapping"] = {**DEFAULT_KEY_MAP, **profile.get("keyboard_mapping", {})}
        self.data["macro_mapping"] = {**DEFAULT_MACRO_MAP, **profile.get("macro_mapping", {})}
        self.data["deadzone"] = min(50, max(0, int(profile.get("deadzone", 8))))
        self.data["sensitivity"] = min(150, max(50, int(profile.get("sensitivity", 100))))
        self.save()
        return True
