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
    "L3": "NONE", "R3": "NONE", "L2": "NONE", "R2": "NONE", "HOME": "NONE",
    "ZL": "1", "ZR": "2",
    "CSTICK_UP": "I", "CSTICK_DOWN": "K",
    "CSTICK_LEFT": "J", "CSTICK_RIGHT": "L",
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
        "gamepad_type": "playstation",
        "autostart": True,
        "tutorial_completed": False,
        "deadzone": 8,
        "sensitivity": 100,
        "right_deadzone": 8,
        "right_sensitivity": 100,
        "invert_stick_x": False,
        "invert_stick_y": False,
        "invert_dpad_x": False,
        "invert_dpad_y": False,
        "touchpad_sensitivity": 100,
        "motion_enabled": False,
        "motion_gamepad": True,
        "motion_dpad": False,
        "motion_mouse": False,
        "motion_mode": "tilt",
        "motion_target_stick": "right",
        "motion_x_axis": 2,
        "motion_y_axis": 1,
        "motion_tilt_x_axis": 0,
        "motion_tilt_y_axis": 1,
        "motion_invert_x": False,
        "motion_invert_y": False,
        "motion_disable_x": False,
        "motion_disable_y": False,
        "motion_sensitivity": 100,
        "motion_deadzone": 5,
        "motion_button_threshold": 55,
        "motion_mouse_sensitivity": 100,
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
                if not isinstance(stored, dict):
                    raise ValueError("The settings root must be a JSON object.")

                base = defaults()
                base.update({k: v for k, v in stored.items() if k in base})

                keyboard = stored.get("keyboard_mapping")
                if not isinstance(keyboard, dict):
                    keyboard = {}
                base["keyboard_mapping"] = {
                    key: str(keyboard.get(key, value)) for key, value in DEFAULT_KEY_MAP.items()
                }

                macros = stored.get("macro_mapping")
                if not isinstance(macros, dict):
                    macros = {}
                base["macro_mapping"] = {
                    key: str(macros.get(key, value)) for key, value in DEFAULT_MACRO_MAP.items()
                }

                profiles = stored.get("profiles")
                if not isinstance(profiles, dict):
                    profiles = {}
                base["profiles"] = {slot: None for slot in ("1", "2", "3")}
                for slot in ("1", "2", "3"):
                    profile = profiles.get(slot)
                    base["profiles"][slot] = profile if isinstance(profile, dict) else None
                if base["language"] not in ("es", "en"):
                    base["language"] = "es"
                if base["theme"] not in PALETTES:
                    base["theme"] = "Violeta"
                base["port"] = min(65535, max(1024, int(base["port"])))
                base["deadzone"] = min(50, max(0, int(base["deadzone"])))
                base["sensitivity"] = min(150, max(50, int(base["sensitivity"])))
                base["right_deadzone"] = min(50, max(0, int(base["right_deadzone"])))
                base["right_sensitivity"] = min(150, max(50, int(base["right_sensitivity"])))
                base["touchpad_sensitivity"] = min(400, max(25, int(base["touchpad_sensitivity"])))
                motion_ints = {
                    "motion_x_axis": (2, 0, 2), "motion_y_axis": (1, 0, 2),
                    "motion_tilt_x_axis": (0, 0, 1), "motion_tilt_y_axis": (1, 0, 1),
                    "motion_sensitivity": (100, 25, 400), "motion_deadzone": (5, 0, 50),
                    "motion_button_threshold": (55, 20, 90),
                    "motion_mouse_sensitivity": (100, 25, 400),
                }
                for key, (fallback, low, high) in motion_ints.items():
                    value = base.get(key, fallback)
                    if isinstance(value, bool):
                        value = fallback
                    try:
                        base[key] = min(high, max(low, int(value)))
                    except (TypeError, ValueError, OverflowError):
                        base[key] = fallback
                for key in ("motion_enabled", "motion_gamepad", "motion_dpad", "motion_mouse",
                            "motion_invert_x", "motion_invert_y",
                            "motion_disable_x", "motion_disable_y",
                            "invert_stick_x", "invert_stick_y",
                            "invert_dpad_x", "invert_dpad_y"):
                    base[key] = bool(base.get(key, False if key != "motion_gamepad" else True))
                if base.get("motion_mode") not in ("gyroscope", "tilt"):
                    base["motion_mode"] = "tilt"
                if base.get("motion_target_stick") not in ("left", "right"):
                    base["motion_target_stick"] = "right"
                if base["mode"] not in ("gamepad", "keyboard"):
                    base["mode"] = "gamepad"
                if base["gamepad_type"] not in ("playstation", "xbox360"):
                    base["gamepad_type"] = "playstation"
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
            "right_deadzone": self.data["right_deadzone"],
            "right_sensitivity": self.data["right_sensitivity"],
        }
        self.save()

    def load_profile(self, slot: int) -> bool:
        if slot not in (1, 2, 3):
            raise ValueError("Profile slot must be 1, 2 or 3")
        profile = self.data["profiles"].get(str(slot))
        if not isinstance(profile, dict):
            return False

        keyboard = profile.get("keyboard_mapping")
        if not isinstance(keyboard, dict):
            keyboard = {}
        macros = profile.get("macro_mapping")
        if not isinstance(macros, dict):
            macros = {}

        self.data["keyboard_mapping"] = {
            key: str(keyboard.get(key, value)) for key, value in DEFAULT_KEY_MAP.items()
        }
        self.data["macro_mapping"] = {
            key: str(macros.get(key, value)) for key, value in DEFAULT_MACRO_MAP.items()
        }
        try:
            deadzone = int(profile.get("deadzone", 8))
            sensitivity = int(profile.get("sensitivity", 100))
            right_deadzone = int(profile.get("right_deadzone", 8))
            right_sensitivity = int(profile.get("right_sensitivity", 100))
        except (TypeError, ValueError):
            deadzone, sensitivity, right_deadzone, right_sensitivity = 8, 100, 8, 100
        self.data["deadzone"] = min(50, max(0, deadzone))
        self.data["sensitivity"] = min(150, max(50, sensitivity))
        self.data["right_deadzone"] = min(50, max(0, right_deadzone))
        self.data["right_sensitivity"] = min(150, max(50, right_sensitivity))
        self.save()
        return True
