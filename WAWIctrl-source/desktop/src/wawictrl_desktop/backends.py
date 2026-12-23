"""Native virtual gamepad and keyboard output backends."""

from __future__ import annotations

import ctypes
import sys
import threading
from typing import Any

from .protocol import ControllerPacket


def normalize_axis(raw: int, deadzone_percent: int = 8, sensitivity_percent: int = 100) -> float:
    value = max(-156, min(156, int(raw))) / 156.0
    deadzone = max(0, min(50, int(deadzone_percent))) / 100.0
    magnitude = abs(value)
    if magnitude <= deadzone:
        return 0.0
    adjusted = (1.0 if value > 0 else -1.0) * ((magnitude - deadzone) / (1.0 - deadzone))
    return max(-1.0, min(1.0, adjusted * max(50, min(150, int(sensitivity_percent))) / 100.0))


def _scale_relative_axis(value: int, sensitivity: int, remainder: int) -> tuple[int, int]:
    """Scale one relative mouse axis and retain fractional movement."""
    factor = max(25, min(300, int(sensitivity)))
    total = int(value) * factor + int(remainder)
    scaled = total // 100 if total >= 0 else -((-total) // 100)
    return scaled, total - scaled * 100


def _digital_trigger(packet: ControllerPacket, left: bool) -> int:
    if left:
        if packet.left_trigger_digital:
            return 255 if packet.left_trigger_pressed else 0
        return packet.left_trigger
    if packet.right_trigger_digital:
        return 255 if packet.right_trigger_pressed else 0
    return packet.right_trigger


class WindowsGamepadBackend:
    """DualShock 4 virtual controller exposing its extended motion report."""

    def __init__(self, deadzone: int = 8, sensitivity: int = 100, right_deadzone: int = 8, right_sensitivity: int = 100) -> None:
        try:
            import vgamepad as vg
        except ImportError as error:
            raise RuntimeError("Falta vgamepad 0.2 o posterior para el mando DS4 virtual.") from error
        self.vg = vg
        try:
            self.pad = vg.VDS4Gamepad()
        except Exception as error:
            raise RuntimeError("No se pudo crear el mando DS4 virtual. Comprueba ViGEmBus. Detalle: " + str(error)) from error
        self.deadzone, self.sensitivity = deadzone, sensitivity
        self.right_deadzone, self.right_sensitivity = right_deadzone, right_sensitivity
        self._buttons = {
            0: vg.DS4_BUTTONS.DS4_BUTTON_CROSS, 1: vg.DS4_BUTTONS.DS4_BUTTON_CIRCLE,
            2: vg.DS4_BUTTONS.DS4_BUTTON_SQUARE, 3: vg.DS4_BUTTONS.DS4_BUTTON_TRIANGLE,
            4: vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_LEFT, 5: vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_RIGHT,
            6: vg.DS4_BUTTONS.DS4_BUTTON_OPTIONS, 7: vg.DS4_BUTTONS.DS4_BUTTON_SHARE,
            12: vg.DS4_BUTTONS.DS4_BUTTON_THUMB_LEFT, 13: vg.DS4_BUTTONS.DS4_BUTTON_THUMB_RIGHT,
        }
        self._pressed: set[int] = set()
        self._trigger_buttons = {
            "left": vg.DS4_BUTTONS.DS4_BUTTON_TRIGGER_LEFT,
            "right": vg.DS4_BUTTONS.DS4_BUTTON_TRIGGER_RIGHT,
        }
        self._trigger_pressed = {"left": False, "right": False}
        self._guide_pressed = False
        self._closed = False
        self.pad.reset(); self.pad.update()

    def _dpad_direction(self, packet: ControllerPacket):
        up, down = packet.pressed(8), packet.pressed(9)
        left, right = packet.pressed(10), packet.pressed(11)
        if up and right: name = "DS4_BUTTON_DPAD_NORTHEAST"
        elif up and left: name = "DS4_BUTTON_DPAD_NORTHWEST"
        elif down and right: name = "DS4_BUTTON_DPAD_SOUTHEAST"
        elif down and left: name = "DS4_BUTTON_DPAD_SOUTHWEST"
        elif up: name = "DS4_BUTTON_DPAD_NORTH"
        elif down: name = "DS4_BUTTON_DPAD_SOUTH"
        elif left: name = "DS4_BUTTON_DPAD_WEST"
        elif right: name = "DS4_BUTTON_DPAD_EAST"
        else: name = "DS4_BUTTON_DPAD_NONE"
        return getattr(self.vg.DS4_DPAD_DIRECTIONS, name)

    def apply(self, packet: ControllerPacket) -> None:
        if self._closed: return
        pressed = {bit for bit in self._buttons if packet.pressed(bit)}
        for bit, button in self._buttons.items():
            if bit in pressed and bit not in self._pressed: self.pad.press_button(button=button)
            elif bit not in pressed and bit in self._pressed: self.pad.release_button(button=button)
        self._pressed = pressed
        guide = packet.pressed(18)
        special = self.vg.DS4_SPECIAL_BUTTONS.DS4_SPECIAL_BUTTON_PS
        if guide and not self._guide_pressed: self.pad.press_special_button(special_button=special)
        elif not guide and self._guide_pressed: self.pad.release_special_button(special_button=special)
        self._guide_pressed = guide
        self.pad.directional_pad(direction=self._dpad_direction(packet))
        self.pad.left_joystick_float(x_value_float=normalize_axis(packet.circle_x, self.deadzone, self.sensitivity),
                                     y_value_float=-normalize_axis(packet.circle_y, self.deadzone, self.sensitivity))
        self.pad.right_joystick_float(x_value_float=normalize_axis(packet.right_stick_x, self.right_deadzone, self.right_sensitivity),
                                      y_value_float=-normalize_axis(packet.right_stick_y, self.right_deadzone, self.right_sensitivity))
        trigger_states = {
            "left": packet.left_trigger_digital and packet.left_trigger_pressed,
            "right": packet.right_trigger_digital and packet.right_trigger_pressed,
        }
        for side, pressed_trigger in trigger_states.items():
            button = self._trigger_buttons[side]
            was_pressed = self._trigger_pressed[side]
            if pressed_trigger and not was_pressed:
                self.pad.press_button(button=button)
            elif was_pressed and not pressed_trigger:
                self.pad.release_button(button=button)
            self._trigger_pressed[side] = pressed_trigger
        self.pad.left_trigger(value=_digital_trigger(packet, left=True))
        self.pad.right_trigger(value=_digital_trigger(packet, left=False))
        self.pad.gyroscope(x_value=packet.gyro_x if packet.gyro_active else 0,
                          y_value=packet.gyro_y if packet.gyro_active else 0,
                          z_value=packet.gyro_z if packet.gyro_active else 0)
        self.pad.accelerometer(x_value=packet.accel_x if packet.accel_active else 0,
                               y_value=packet.accel_y if packet.accel_active else 0,
                               z_value=packet.accel_z if packet.accel_active else 0)
        self.pad.update()

    def release_all(self) -> None:
        if self._closed: return
        self.pad.reset(); self.pad.update()
        self._pressed.clear(); self._guide_pressed = False
        self._trigger_pressed = {"left": False, "right": False}

    def close(self) -> None:
        if not self._closed:
            self.release_all(); self._closed = True

class LinuxGamepadBackend:
    """Xbox-style evdev gamepad exposed through /dev/uinput."""

    def __init__(self, deadzone: int = 8, sensitivity: int = 100, right_deadzone: int = 8, right_sensitivity: int = 100) -> None:
        try:
            from evdev import AbsInfo, UInput, ecodes
        except ImportError as error:
            raise RuntimeError("Falta python-evdev. Instala las dependencias Linux de WAWIctrl Desktop.") from error

        self.ec = ecodes
        self.deadzone = deadzone
        self.sensitivity = sensitivity
        self.right_deadzone = right_deadzone
        self.right_sensitivity = right_sensitivity
        self._closed = False
        self._pressed: set[int] = set()
        self._axes: dict[int, int] = {}
        self._motion_axes = (
            (ecodes.ABS_Z, "gyro_x"), (ecodes.ABS_RZ, "gyro_y"),
            (ecodes.ABS_THROTTLE, "gyro_z"), (ecodes.ABS_RUDDER, "accel_x"),
            (ecodes.ABS_WHEEL, "accel_y"), (ecodes.ABS_GAS, "accel_z"),
        )

        self._buttons = {
            0: ecodes.BTN_SOUTH,
            1: ecodes.BTN_EAST,
            2: ecodes.BTN_WEST,
            3: ecodes.BTN_NORTH,
            4: ecodes.BTN_TL,
            5: ecodes.BTN_TR,
            6: ecodes.BTN_START,
            7: ecodes.BTN_SELECT,
            8: ecodes.BTN_DPAD_UP,
            9: ecodes.BTN_DPAD_DOWN,
            10: ecodes.BTN_DPAD_LEFT,
            11: ecodes.BTN_DPAD_RIGHT,
            12: ecodes.BTN_THUMBL,
            13: ecodes.BTN_THUMBR,
            18: ecodes.BTN_MODE,
        }
        self._trigger_buttons = {
            "left": ecodes.BTN_TL2,
            "right": ecodes.BTN_TR2,
        }

        def abs_info(minimum: int, maximum: int) -> Any:
            return AbsInfo(value=0, min=minimum, max=maximum, fuzz=0, flat=0, resolution=0)

        events = {
            ecodes.EV_KEY: list(self._buttons.values()) + list(self._trigger_buttons.values()),
            ecodes.EV_ABS: [
                (ecodes.ABS_X, abs_info(-32768, 32767)),
                (ecodes.ABS_Y, abs_info(-32768, 32767)),
                (ecodes.ABS_RX, abs_info(-32768, 32767)),
                (ecodes.ABS_RY, abs_info(-32768, 32767)),
                # Linux Gamepad Specification: lower triggers use HAT2Y (L2)
                # and HAT2X (R2), not the legacy Z/RZ axes.
                (ecodes.ABS_HAT2Y, abs_info(0, 255)),
                (ecodes.ABS_HAT2X, abs_info(0, 255)),
                (ecodes.ABS_Z, abs_info(-32768, 32767)),
                (ecodes.ABS_RZ, abs_info(-32768, 32767)),
                (ecodes.ABS_THROTTLE, abs_info(-32768, 32767)),
                (ecodes.ABS_RUDDER, abs_info(-32768, 32767)),
                (ecodes.ABS_WHEEL, abs_info(-32768, 32767)),
                (ecodes.ABS_GAS, abs_info(-32768, 32767)),
            ],
        }
        try:
            self.device = UInput(
                events=events,
                name="WAWIctrl Virtual Gamepad",
                vendor=0x1209,
                product=0x5757,
                version=1,
            )
        except (PermissionError, OSError) as error:
            raise RuntimeError(
                "No se pudo abrir /dev/uinput. Configura el permiso del dispositivo uinput y vuelve a iniciar sesión. "
                f"Detalle: {error}"
            ) from error

    def _write_key(self, code: int, pressed: bool) -> None:
        self.device.write(self.ec.EV_KEY, code, 1 if pressed else 0)

    def _write_axis(self, code: int, value: int) -> None:
        if self._axes.get(code) != value:
            self.device.write(self.ec.EV_ABS, code, value)
            self._axes[code] = value

    def apply(self, packet: ControllerPacket) -> None:
        if self._closed:
            return
        pressed = {code for bit, code in self._buttons.items() if packet.pressed(bit)}
        # In digital mode publish only BTN_TL2/TR2; keep analog trigger axes neutral.
        left_trigger = 0 if packet.left_trigger_digital else packet.left_trigger
        right_trigger = 0 if packet.right_trigger_digital else packet.right_trigger
        if packet.left_trigger_digital and packet.left_trigger_pressed:
            pressed.add(self._trigger_buttons["left"])
        if packet.right_trigger_digital and packet.right_trigger_pressed:
            pressed.add(self._trigger_buttons["right"])

        for code in pressed - self._pressed:
            self._write_key(code, True)
        for code in self._pressed - pressed:
            self._write_key(code, False)
        self._pressed = pressed

        left_x = round(normalize_axis(packet.circle_x, self.deadzone, self.sensitivity) * 32767)
        left_y = round(-normalize_axis(packet.circle_y, self.deadzone, self.sensitivity) * 32767)
        right_x = round(normalize_axis(packet.right_stick_x, self.right_deadzone, self.right_sensitivity) * 32767)
        right_y = round(-normalize_axis(packet.right_stick_y, self.right_deadzone, self.right_sensitivity) * 32767)
        self._write_axis(self.ec.ABS_X, left_x)
        self._write_axis(self.ec.ABS_Y, left_y)
        self._write_axis(self.ec.ABS_RX, right_x)
        self._write_axis(self.ec.ABS_RY, right_y)
        self._write_axis(self.ec.ABS_HAT2Y, left_trigger)
        self._write_axis(self.ec.ABS_HAT2X, right_trigger)
        for code, field in self._motion_axes:
            enabled = packet.gyro_active if field.startswith("gyro_") else packet.accel_active
            self._write_axis(code, int(getattr(packet, field)) if enabled else 0)
        self.device.syn()

    def release_all(self) -> None:
        if self._closed:
            return
        for code in list(self._pressed):
            self._write_key(code, False)
        self._pressed.clear()
        for axis in (self.ec.ABS_X, self.ec.ABS_Y, self.ec.ABS_RX, self.ec.ABS_RY):
            self._write_axis(axis, 0)
        self._write_axis(self.ec.ABS_HAT2Y, 0)
        self._write_axis(self.ec.ABS_HAT2X, 0)
        for code, _field in self._motion_axes:
            self._write_axis(code, 0)
        self.device.syn()

    def close(self) -> None:
        if not self._closed:
            self.release_all()
            self.device.close()
            self._closed = True


class DesktopMouseBackend:
    """Relative OS mouse output, independent of the virtual gamepad."""

    def __init__(self, sensitivity: int = 100) -> None:
        self._closed = False
        self.sensitivity = max(25, min(300, int(sensitivity)))
        self._motion_remainder_x = 0
        self._motion_remainder_y = 0
        if sys.platform == "win32":
            self._user32 = ctypes.WinDLL("user32", use_last_error=True)
            self._user32.mouse_event.argtypes = (ctypes.c_uint, ctypes.c_int, ctypes.c_int, ctypes.c_uint, ctypes.c_size_t)
        elif sys.platform.startswith("linux"):
            try:
                from evdev import UInput, ecodes
            except ImportError as error:
                raise RuntimeError("Falta python-evdev para el ratón virtual.") from error
            self.ec = ecodes
            try:
                self.device = UInput(
                    events={
                        ecodes.EV_REL: [ecodes.REL_X, ecodes.REL_Y],
                        ecodes.EV_KEY: [ecodes.BTN_LEFT, ecodes.BTN_RIGHT],
                    },
                    name="WAWIctrl Virtual Mouse", vendor=0x1209, product=0x5759, version=1,
                )
            except (PermissionError, OSError) as error:
                raise RuntimeError("No se pudo abrir /dev/uinput para el ratón virtual. Revisa sus permisos. Detalle: " + str(error)) from error
        else:
            raise RuntimeError("La salida de ratón solo está implementada para Windows y Linux.")

    def set_sensitivity(self, sensitivity: int) -> None:
        value = max(25, min(300, int(sensitivity)))
        if value != self.sensitivity:
            self.sensitivity = value
            self._motion_remainder_x = 0
            self._motion_remainder_y = 0

    def apply(self, packet: ControllerPacket) -> None:
        if self._closed: return
        dx, self._motion_remainder_x = _scale_relative_axis(
            packet.mouse_dx, self.sensitivity, self._motion_remainder_x
        )
        dy, self._motion_remainder_y = _scale_relative_axis(
            packet.mouse_dy, self.sensitivity, self._motion_remainder_y
        )
        if sys.platform == "win32":
            if dx or dy: self._user32.mouse_event(0x0001, dx, dy, 0, 0)
            if packet.mouse_left_click:
                self._user32.mouse_event(0x0002, 0, 0, 0, 0)
                self._user32.mouse_event(0x0004, 0, 0, 0, 0)
            if packet.mouse_right_click:
                self._user32.mouse_event(0x0008, 0, 0, 0, 0)
                self._user32.mouse_event(0x0010, 0, 0, 0, 0)
        else:
            if dx: self.device.write(self.ec.EV_REL, self.ec.REL_X, dx)
            if dy: self.device.write(self.ec.EV_REL, self.ec.REL_Y, dy)
            if dx or dy: self.device.syn()
            if packet.mouse_left_click:
                self.device.write(self.ec.EV_KEY, self.ec.BTN_LEFT, 1); self.device.syn()
                self.device.write(self.ec.EV_KEY, self.ec.BTN_LEFT, 0); self.device.syn()
            if packet.mouse_right_click:
                self.device.write(self.ec.EV_KEY, self.ec.BTN_RIGHT, 1); self.device.syn()
                self.device.write(self.ec.EV_KEY, self.ec.BTN_RIGHT, 0); self.device.syn()

    def release_all(self) -> None:
        if self._closed or sys.platform != "linux": return
        self.device.write(self.ec.EV_KEY, self.ec.BTN_LEFT, 0)
        self.device.write(self.ec.EV_KEY, self.ec.BTN_RIGHT, 0)
        self.device.syn()

    def close(self) -> None:
        if not self._closed:
            self.release_all()
            if sys.platform.startswith("linux"): self.device.close()
            self._closed = True


def create_mouse_backend(sensitivity: int = 100):
    return DesktopMouseBackend(sensitivity=sensitivity)

def create_gamepad_backend(deadzone: int = 8, sensitivity: int = 100, right_deadzone: int = 8, right_sensitivity: int = 100):
    if sys.platform == "win32":
        return WindowsGamepadBackend(deadzone, sensitivity, right_deadzone, right_sensitivity)
    if sys.platform.startswith("linux"):
        return LinuxGamepadBackend(deadzone, sensitivity, right_deadzone, right_sensitivity)
    raise RuntimeError("WAWIctrl Desktop solo admite Windows y Linux en esta versión.")


class KeyboardBackend:
    """Maps controller state to global keyboard key-down/key-up events."""

    WINDOWS_KEYS = {
        "ESC": 0x1B, "ENTER": 0x0D, "RETURN": 0x0D, "SPACE": 0x20,
        "TAB": 0x09, "BACKSPACE": 0x08, "DELETE": 0x2E, "INSERT": 0x2D,
        "HOME": 0x24, "END": 0x23, "PAGEUP": 0x21, "PAGEDOWN": 0x22,
        "UP": 0x26, "DOWN": 0x28, "LEFT": 0x25, "RIGHT": 0x27,
        "CTRL": 0x11, "CONTROL": 0x11, "ALT": 0x12, "SHIFT": 0x10,
        "LEFTCTRL": 0xA2, "RIGHTCTRL": 0xA3, "LEFTALT": 0xA4, "RIGHTALT": 0xA5,
        "LEFTSHIFT": 0xA0, "RIGHTSHIFT": 0xA1, "META": 0x5B, "WIN": 0x5B,
    }

    LINUX_KEY_ALIASES = {
        "ESC": "ESC", "ENTER": "ENTER", "RETURN": "ENTER", "SPACE": "SPACE",
        "TAB": "TAB", "BACKSPACE": "BACKSPACE", "DELETE": "DELETE", "INSERT": "INSERT",
        "HOME": "HOME", "END": "END", "PAGEUP": "PAGEUP", "PAGEDOWN": "PAGEDOWN",
        "UP": "UP", "DOWN": "DOWN", "LEFT": "LEFT", "RIGHT": "RIGHT",
        "CTRL": "LEFTCTRL", "CONTROL": "LEFTCTRL", "ALT": "LEFTALT",
        "SHIFT": "LEFTSHIFT", "LEFTCTRL": "LEFTCTRL", "RIGHTCTRL": "RIGHTCTRL",
        "LEFTALT": "LEFTALT", "RIGHTALT": "RIGHTALT",
        "LEFTSHIFT": "LEFTSHIFT", "RIGHTSHIFT": "RIGHTSHIFT",
        "META": "LEFTMETA", "WIN": "LEFTMETA",
    }

    def __init__(self, mapping: dict[str, str], macros: dict[str, str]) -> None:
        self.mapping = dict(mapping)
        self.macros = dict(macros)
        self._closed = False
        self._held: set[int] = set()
        self._lock = threading.RLock()
        if sys.platform == "win32":
            self._init_windows()
        elif sys.platform.startswith("linux"):
            self._init_linux()
        else:
            raise RuntimeError("La salida de teclado solo está implementada para Windows y Linux.")

    def _init_windows(self) -> None:
        from ctypes import wintypes

        self._wintypes = wintypes
        self._user32 = ctypes.WinDLL("user32", use_last_error=True)
        ULONG_PTR = ctypes.c_size_t

        class KEYBDINPUT(ctypes.Structure):
            _fields_ = [
                ("wVk", wintypes.WORD),
                ("wScan", wintypes.WORD),
                ("dwFlags", wintypes.DWORD),
                ("time", wintypes.DWORD),
                ("dwExtraInfo", ULONG_PTR),
            ]

        union_size = 32 if ctypes.sizeof(ctypes.c_void_p) == 8 else 24

        class INPUT_UNION(ctypes.Union):
            _fields_ = [("ki", KEYBDINPUT), ("padding", ctypes.c_byte * union_size)]

        class INPUT(ctypes.Structure):
            _anonymous_ = ("u",)
            _fields_ = [("type", wintypes.DWORD), ("u", INPUT_UNION)]

        self._user32.SendInput.argtypes = (
            wintypes.UINT, ctypes.POINTER(INPUT), ctypes.c_int
        )
        self._user32.SendInput.restype = wintypes.UINT
        self._KEYBDINPUT = KEYBDINPUT
        self._INPUT = INPUT
        self._INPUT_KEYBOARD = 1
        self._KEYEVENTF_KEYUP = 0x0002

    def _init_linux(self) -> None:
        try:
            from evdev import UInput, ecodes
        except ImportError as error:
            raise RuntimeError("Falta python-evdev para crear el teclado virtual.") from error
        self._ec = ecodes
        try:
            # A virtual keyboard with the standard key range supports remapping without recreating the device.
            self._keyboard = UInput(
                events={ecodes.EV_KEY: list(range(1, ecodes.KEY_MAX + 1))},
                name="WAWIctrl Virtual Keyboard",
                vendor=0x1209,
                product=0x5758,
                version=1,
            )
        except (PermissionError, OSError) as error:
            raise RuntimeError(
                "No se pudo abrir /dev/uinput para el teclado virtual. Revisa sus permisos. "
                f"Detalle: {error}"
            ) from error

    @classmethod
    def _tokens(cls, binding: str) -> list[str]:
        value = (binding or "").strip().upper()
        if value in ("", "NONE", "NINGUNA", "DESACTIVAR"):
            return []
        return [part.strip() for part in value.split("+") if part.strip()]

    def _resolve_windows(self, token: str) -> int:
        if token in self.WINDOWS_KEYS:
            return self.WINDOWS_KEYS[token]
        if len(token) == 1 and token.isalnum():
            return ord(token)
        if token.startswith("F") and token[1:].isdigit() and 1 <= int(token[1:]) <= 24:
            return 0x70 + int(token[1:]) - 1
        raise ValueError(f"Tecla no reconocida: {token}")

    def _resolve_linux(self, token: str) -> int:
        key_name = self.LINUX_KEY_ALIASES.get(token, token)
        if len(key_name) == 1 and key_name.isalpha():
            key_name = key_name
        if len(key_name) == 1 and key_name.isdigit():
            key_name = key_name
        code_name = "KEY_" + key_name
        code = getattr(self._ec, code_name, None)
        if code is None:
            raise ValueError(f"Tecla no reconocida: {token}")
        return int(code)

    def _resolve(self, token: str) -> int:
        if sys.platform == "win32":
            return self._resolve_windows(token)
        return self._resolve_linux(token)

    def _send_windows(self, code: int, down: bool) -> None:
        flags = 0 if down else self._KEYEVENTF_KEYUP
        event = self._INPUT(
            type=self._INPUT_KEYBOARD,
            ki=self._KEYBDINPUT(
                wVk=code, wScan=0, dwFlags=flags, time=0, dwExtraInfo=0
            ),
        )
        sent = self._user32.SendInput(1, ctypes.byref(event), ctypes.sizeof(self._INPUT))
        if sent != 1:
            raise ctypes.WinError(ctypes.get_last_error())

    def _send(self, code: int, down: bool) -> None:
        if sys.platform == "win32":
            self._send_windows(code, down)
        else:
            self._keyboard.write(self._ec.EV_KEY, code, 1 if down else 0)

    def _desired_controls(self, packet: ControllerPacket, deadzone: int, sensitivity: int) -> set[str]:
        controls = {name for bit, name in enumerate(
            ("A", "B", "X", "Y", "L", "R", "START", "SELECT")
        ) if packet.pressed(bit)}

        threshold_sensitivity = round(78 * (100.0 / max(50, min(150, sensitivity))))
        threshold_deadzone = round(156 * max(0, min(50, deadzone)) / 100.0)
        threshold = max(threshold_sensitivity, threshold_deadzone)
        threshold = max(25, min(145, threshold))

        up = packet.pressed(8) or packet.circle_y >= threshold
        down = packet.pressed(9) or packet.circle_y <= -threshold
        left = packet.pressed(10) or packet.circle_x <= -threshold
        right = packet.pressed(11) or packet.circle_x >= threshold
        if up and not down:
            controls.add("UP")
        if down and not up:
            controls.add("DOWN")
        if left and not right:
            controls.add("LEFT")
        if right and not left:
            controls.add("RIGHT")
        if packet.pressed(12):
            controls.add("L3")
        if packet.pressed(13):
            controls.add("R3")

        if (packet.left_trigger_pressed if packet.left_trigger_digital else packet.left_trigger >= 128):
            controls.add("L2")
        if (packet.right_trigger_pressed if packet.right_trigger_digital else packet.right_trigger >= 128):
            controls.add("R2")
        for index in range(4):
            if packet.macro_pressed(index):
                controls.add(f"M{index + 1}")
        return controls

    def apply(
        self,
        packet: ControllerPacket,
        deadzone: int = 8,
        sensitivity: int = 100,
    ) -> None:
        if self._closed:
            return
        controls = self._desired_controls(packet, deadzone, sensitivity)
        wanted: set[int] = set()
        for control in controls:
            binding = self.macros.get(control, "NONE") if control.startswith("M") else self.mapping.get(control, "NONE")
            for token in self._tokens(binding):
                wanted.add(self._resolve(token))

        with self._lock:
            for code in sorted(wanted - self._held):
                self._send(code, True)
            for code in sorted(self._held - wanted):
                self._send(code, False)
            self._held = wanted
            if sys.platform != "win32":
                self._keyboard.syn()

    def release_all(self) -> None:
        if self._closed:
            return
        with self._lock:
            for code in sorted(self._held):
                self._send(code, False)
            self._held.clear()
            if sys.platform != "win32":
                self._keyboard.syn()

    def close(self) -> None:
        if not self._closed:
            self.release_all()
            if sys.platform != "win32":
                self._keyboard.close()
            self._closed = True
