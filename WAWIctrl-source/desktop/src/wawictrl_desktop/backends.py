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
    factor = max(25, min(400, int(sensitivity)))
    total = int(value) * factor + int(remainder)
    scaled = total // 100 if total >= 0 else -((-total) // 100)
    return scaled, total - scaled * 100


def _trigger_axis_value(packet: ControllerPacket, left: bool) -> int:
    """Preserve analog trigger pressure independently from digital button state."""
    return packet.left_trigger if left else packet.right_trigger


def _xbox_trigger(packet: ControllerPacket, left: bool) -> int:
    """Combine analog pressure and digital presses on XInput's single trigger axis."""
    if left:
        analog_value = packet.left_trigger
        digital_value = 255 if packet.left_trigger_digital and packet.left_trigger_pressed else 0
    else:
        analog_value = packet.right_trigger
        digital_value = 255 if packet.right_trigger_digital and packet.right_trigger_pressed else 0
    return max(analog_value, digital_value)


class WindowsGamepadBackend:
    """Virtual DualShock 4 or Xbox 360 gamepad controller."""

    def __init__(
        self,
        deadzone: int = 8,
        sensitivity: int = 100,
        right_deadzone: int = 8,
        right_sensitivity: int = 100,
        gamepad_type: str = "playstation",
    ) -> None:
        if gamepad_type not in ("playstation", "xbox360"):
            raise ValueError("Tipo de mando no compatible. Usa 'playstation' o 'xbox360'.")
        self.gamepad_type = gamepad_type
        try:
            import vgamepad as vg
        except ImportError as error:
            if sys.platform.startswith("linux"):
                message = "Falta vgamepad>=0.2 para crear el mando virtual."
            else:
                message = "Falta vgamepad 0.2 o posterior para el mando virtual."
            raise RuntimeError(message) from error
        self.vg = vg
        try:
            self.pad = vg.VX360Gamepad() if gamepad_type == "xbox360" else vg.VDS4Gamepad()
        except Exception as error:
            detail = ("Revisa /dev/uinput y los permisos del dispositivo de entrada. " if sys.platform.startswith("linux")
                      else "Comprueba ViGEmBus. ")
            identity = "Xbox 360" if gamepad_type == "xbox360" else "DualShock 4"
            raise RuntimeError(f"No se pudo crear el mando {identity} virtual. " + detail + "Detalle: " + str(error)) from error

        self.deadzone, self.sensitivity = deadzone, sensitivity
        self.right_deadzone, self.right_sensitivity = right_deadzone, right_sensitivity
        if gamepad_type == "xbox360":
            xb = vg.XUSB_BUTTON
            self._buttons = {
                0: xb.XUSB_GAMEPAD_A, 1: xb.XUSB_GAMEPAD_B,
                2: xb.XUSB_GAMEPAD_X, 3: xb.XUSB_GAMEPAD_Y,
                4: xb.XUSB_GAMEPAD_LEFT_SHOULDER, 5: xb.XUSB_GAMEPAD_RIGHT_SHOULDER,
                6: xb.XUSB_GAMEPAD_START, 7: xb.XUSB_GAMEPAD_BACK,
                8: xb.XUSB_GAMEPAD_DPAD_UP, 9: xb.XUSB_GAMEPAD_DPAD_DOWN,
                10: xb.XUSB_GAMEPAD_DPAD_LEFT, 11: xb.XUSB_GAMEPAD_DPAD_RIGHT,
                12: xb.XUSB_GAMEPAD_LEFT_THUMB, 13: xb.XUSB_GAMEPAD_RIGHT_THUMB,
                18: xb.XUSB_GAMEPAD_GUIDE,
            }
            self._trigger_buttons = {}
        else:
            self._buttons = {
                0: vg.DS4_BUTTONS.DS4_BUTTON_CROSS, 1: vg.DS4_BUTTONS.DS4_BUTTON_CIRCLE,
                2: vg.DS4_BUTTONS.DS4_BUTTON_SQUARE, 3: vg.DS4_BUTTONS.DS4_BUTTON_TRIANGLE,
                4: vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_LEFT, 5: vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_RIGHT,
                6: vg.DS4_BUTTONS.DS4_BUTTON_OPTIONS, 7: vg.DS4_BUTTONS.DS4_BUTTON_SHARE,
                12: vg.DS4_BUTTONS.DS4_BUTTON_THUMB_LEFT, 13: vg.DS4_BUTTONS.DS4_BUTTON_THUMB_RIGHT,
            }
            self._trigger_buttons = {
                "left": vg.DS4_BUTTONS.DS4_BUTTON_TRIGGER_LEFT,
                "right": vg.DS4_BUTTONS.DS4_BUTTON_TRIGGER_RIGHT,
            }
        self._pressed: set[int] = set()
        self._trigger_pressed = {"left": False, "right": False}
        self._guide_pressed = False
        self._closed = False
        self.pad.reset()
        self.pad.update()

    def _dpad_direction(self, packet: ControllerPacket | None, motion_directions=(),
                        invert_x: bool = False, invert_y: bool = False):
        motion_directions = set(motion_directions)
        up = (packet.pressed(8) if packet is not None else False) or "MOTION_UP" in motion_directions
        down = (packet.pressed(9) if packet is not None else False) or "MOTION_DOWN" in motion_directions
        left = (packet.pressed(10) if packet is not None else False) or "MOTION_LEFT" in motion_directions
        right = (packet.pressed(11) if packet is not None else False) or "MOTION_RIGHT" in motion_directions
        if invert_y:
            up, down = down, up
        if invert_x:
            left, right = right, left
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

    def apply(self, packet: ControllerPacket, motion_frame=None, motion_settings=None) -> None:
        if self._closed:
            return
        settings = motion_settings or {}
        motion_enabled = bool(settings.get("motion_enabled", False)) and motion_frame is not None
        use_motion_stick = motion_enabled and bool(settings.get("motion_gamepad", True))
        use_motion_dpad = motion_enabled and bool(settings.get("motion_dpad", False))
        invert_stick_x = bool(settings.get("invert_stick_x", False))
        invert_stick_y = bool(settings.get("invert_stick_y", False))
        invert_dpad_x = bool(settings.get("invert_dpad_x", False))
        invert_dpad_y = bool(settings.get("invert_dpad_y", False))
        raw_motion_directions = set(motion_frame.directions if use_motion_dpad else ())
        motion_directions = set(raw_motion_directions)
        if invert_dpad_y:
            motion_directions = {
                ("MOTION_DOWN" if name == "MOTION_UP" else
                 "MOTION_UP" if name == "MOTION_DOWN" else name)
                for name in motion_directions
            }
        if invert_dpad_x:
            motion_directions = {
                ("MOTION_LEFT" if name == "MOTION_RIGHT" else
                 "MOTION_RIGHT" if name == "MOTION_LEFT" else name)
                for name in motion_directions
            }
        pressed = {bit for bit in self._buttons if packet.pressed(bit)}
        if invert_dpad_y:
            up, down = 8 in pressed, 9 in pressed
            pressed.discard(8); pressed.discard(9)
            if up: pressed.add(9)
            if down: pressed.add(8)
        if invert_dpad_x:
            left, right = 10 in pressed, 11 in pressed
            pressed.discard(10); pressed.discard(11)
            if left: pressed.add(11)
            if right: pressed.add(10)
        if use_motion_dpad:
            for bit, name in ((8, "MOTION_UP"), (9, "MOTION_DOWN"),
                              (10, "MOTION_LEFT"), (11, "MOTION_RIGHT")):
                if name in motion_directions and bit in self._buttons:
                    pressed.add(bit)
        for bit, button in self._buttons.items():
            if bit in pressed and bit not in self._pressed:
                self.pad.press_button(button=button)
            elif bit not in pressed and bit in self._pressed:
                self.pad.release_button(button=button)
        self._pressed = pressed

        if self.gamepad_type == "playstation":
            guide = packet.pressed(18)
            special = self.vg.DS4_SPECIAL_BUTTONS.DS4_SPECIAL_BUTTON_PS
            if guide and not self._guide_pressed:
                self.pad.press_special_button(special_button=special)
            elif not guide and self._guide_pressed:
                self.pad.release_special_button(special_button=special)
            self._guide_pressed = guide
            self.pad.directional_pad(direction=self._dpad_direction(
                packet, raw_motion_directions, invert_x=invert_dpad_x, invert_y=invert_dpad_y
            ))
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
            left_trigger = _trigger_axis_value(packet, left=True)
            right_trigger = _trigger_axis_value(packet, left=False)
        else:
            self._guide_pressed = packet.pressed(18)
            left_trigger = _xbox_trigger(packet, left=True)
            right_trigger = _xbox_trigger(packet, left=False)

        # vgamepad's DS4 native Y direction is opposite to XInput's Y direction.
        # The 3DS positive Y points up, so adapt the sign to the selected virtual pad.
        vertical_sign = 1.0 if self.gamepad_type == "xbox360" else -1.0
        left_x = normalize_axis(packet.circle_x, self.deadzone, self.sensitivity)
        left_y = vertical_sign * normalize_axis(packet.circle_y, self.deadzone, self.sensitivity)
        right_x = normalize_axis(packet.right_stick_x, self.right_deadzone, self.right_sensitivity)
        right_y = vertical_sign * normalize_axis(packet.right_stick_y, self.right_deadzone, self.right_sensitivity)
        if invert_stick_x:
            left_x, right_x = -left_x, -right_x
        if invert_stick_y:
            left_y, right_y = -left_y, -right_y
        if use_motion_stick:
            motion_x = max(-1.0, min(1.0, motion_frame.stick_x / 156.0))
            motion_y = max(-1.0, min(1.0, motion_frame.stick_y / 156.0))
            if invert_stick_x: motion_x = -motion_x
            if invert_stick_y: motion_y = -motion_y
            if settings.get("motion_target_stick", "right") == "left":
                left_x = max(-1.0, min(1.0, left_x + motion_x))
                left_y = max(-1.0, min(1.0, left_y + vertical_sign * motion_y))
            else:
                right_x = max(-1.0, min(1.0, right_x + motion_x))
                right_y = max(-1.0, min(1.0, right_y + vertical_sign * motion_y))
        self.pad.left_joystick_float(x_value_float=left_x, y_value_float=left_y)
        self.pad.right_joystick_float(x_value_float=right_x, y_value_float=right_y)
        self.pad.left_trigger(value=left_trigger)
        self.pad.right_trigger(value=right_trigger)
        self.pad.update()

    def apply_motion(self, motion_frame, motion_settings: dict) -> None:
        """Drive a virtual gamepad from IMU only when the selected output mode is Keyboard."""
        if self._closed:
            return
        self.pad.reset()
        self._pressed.clear()
        self._guide_pressed = False
        self._trigger_pressed = {"left": False, "right": False}
        raw_directions = set(motion_frame.directions if motion_settings.get("motion_dpad", False) else ())
        directions = set(raw_directions)
        invert_dpad_x = bool(motion_settings.get("invert_dpad_x", False))
        invert_dpad_y = bool(motion_settings.get("invert_dpad_y", False))
        if invert_dpad_y:
            directions = {("MOTION_DOWN" if name == "MOTION_UP" else
                           "MOTION_UP" if name == "MOTION_DOWN" else name) for name in directions}
        if invert_dpad_x:
            directions = {("MOTION_LEFT" if name == "MOTION_RIGHT" else
                           "MOTION_RIGHT" if name == "MOTION_LEFT" else name) for name in directions}
        if self.gamepad_type == "playstation":
            self.pad.directional_pad(direction=self._dpad_direction(
                None, raw_directions, invert_x=invert_dpad_x, invert_y=invert_dpad_y
            ))
        else:
            for bit, name in ((8, "MOTION_UP"), (9, "MOTION_DOWN"),
                              (10, "MOTION_LEFT"), (11, "MOTION_RIGHT")):
                if name in directions:
                    button = self._buttons.get(bit)
                    if button is not None:
                        self.pad.press_button(button=button)
                        self._pressed.add(bit)

        x = y = 0.0
        if motion_settings.get("motion_gamepad", True):
            x = max(-1.0, min(1.0, motion_frame.stick_x / 156.0))
            vertical_sign = 1.0 if self.gamepad_type == "xbox360" else -1.0
            y = vertical_sign * max(-1.0, min(1.0, motion_frame.stick_y / 156.0))
            if motion_settings.get("invert_stick_x", False): x = -x
            if motion_settings.get("invert_stick_y", False): y = -y
        if motion_settings.get("motion_target_stick", "right") == "left":
            self.pad.left_joystick_float(x_value_float=x, y_value_float=y)
            self.pad.right_joystick_float(x_value_float=0.0, y_value_float=0.0)
        else:
            self.pad.left_joystick_float(x_value_float=0.0, y_value_float=0.0)
            self.pad.right_joystick_float(x_value_float=x, y_value_float=y)
        self.pad.left_trigger(value=0)
        self.pad.right_trigger(value=0)
        self.pad.update()


    def release_all(self) -> None:
        if self._closed:
            return
        self.pad.reset()
        self.pad.update()
        self._pressed.clear()
        self._guide_pressed = False
        self._trigger_pressed = {"left": False, "right": False}

    def close(self) -> None:
        if not self._closed:
            self.release_all()
            self._closed = True


class LinuxGamepadBackend(WindowsGamepadBackend):
    """Linux uinput virtual gamepad backend."""

    def __init__(self, deadzone: int = 8, sensitivity: int = 100,
                 right_deadzone: int = 8, right_sensitivity: int = 100,
                 gamepad_type: str = "playstation") -> None:
        super().__init__(deadzone, sensitivity, right_deadzone, right_sensitivity, gamepad_type)

class DesktopMouseBackend:
    """Relative OS mouse output, independent of the virtual gamepad."""

    def __init__(self, sensitivity: int = 100) -> None:
        self._closed = False
        self.sensitivity = max(25, min(400, int(sensitivity)))
        self._motion_remainder_x = 0
        self._motion_remainder_y = 0
        self._sensor_remainder_x = 0
        self._sensor_remainder_y = 0
        self._left_held = False
        self._right_held = False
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
        value = max(25, min(400, int(sensitivity)))
        if value != self.sensitivity:
            self.sensitivity = value
            self._motion_remainder_x = 0
            self._motion_remainder_y = 0

    def _set_button(self, *, left: bool, pressed: bool) -> None:
        attribute = "_left_held" if left else "_right_held"
        previous = bool(getattr(self, attribute))
        if previous == pressed:
            return
        setattr(self, attribute, pressed)
        if sys.platform == "win32":
            down_flag, up_flag = (0x0002, 0x0004) if left else (0x0008, 0x0010)
            self._user32.mouse_event(down_flag if pressed else up_flag, 0, 0, 0, 0)
        else:
            code = self.ec.BTN_LEFT if left else self.ec.BTN_RIGHT
            self.device.write(self.ec.EV_KEY, code, 1 if pressed else 0)
            self.device.syn()

    def _click_button(self, *, left: bool) -> None:
        # A click pulse must not release a button already held for tap-drag.
        held = self._left_held if left else self._right_held
        if held:
            return
        if sys.platform == "win32":
            down_flag, up_flag = (0x0002, 0x0004) if left else (0x0008, 0x0010)
            self._user32.mouse_event(down_flag, 0, 0, 0, 0)
            self._user32.mouse_event(up_flag, 0, 0, 0, 0)
        else:
            code = self.ec.BTN_LEFT if left else self.ec.BTN_RIGHT
            self.device.write(self.ec.EV_KEY, code, 1)
            self.device.syn()
            self.device.write(self.ec.EV_KEY, code, 0)
            self.device.syn()

    def apply(self, packet: ControllerPacket) -> None:
        if self._closed:
            return
        dx, self._motion_remainder_x = _scale_relative_axis(
            packet.mouse_dx, self.sensitivity, self._motion_remainder_x
        )
        dy, self._motion_remainder_y = _scale_relative_axis(
            packet.mouse_dy, self.sensitivity, self._motion_remainder_y
        )

        # Apply held-button transitions before movement so the first drag delta
        # is already interpreted as a drag by the operating system.
        self._set_button(left=True, pressed=packet.mouse_left_held)
        self._set_button(left=False, pressed=packet.mouse_right_held)

        if sys.platform == "win32":
            if dx or dy:
                self._user32.mouse_event(0x0001, dx, dy, 0, 0)
        else:
            if dx:
                self.device.write(self.ec.EV_REL, self.ec.REL_X, dx)
            if dy:
                self.device.write(self.ec.EV_REL, self.ec.REL_Y, dy)
            if dx or dy:
                self.device.syn()

        if packet.mouse_left_click:
            self._click_button(left=True)
        if packet.mouse_right_click:
            self._click_button(left=False)

    def apply_motion(self, dx: int, dy: int, sensitivity: int = 100) -> None:
        """Emit relative IMU mouse movement with independent sensitivity/remainder state."""
        if self._closed:
            return
        dx, self._sensor_remainder_x = _scale_relative_axis(dx, sensitivity, self._sensor_remainder_x)
        dy, self._sensor_remainder_y = _scale_relative_axis(dy, sensitivity, self._sensor_remainder_y)
        if sys.platform == "win32":
            if dx or dy:
                self._user32.mouse_event(0x0001, dx, dy, 0, 0)
        else:
            if dx:
                self.device.write(self.ec.EV_REL, self.ec.REL_X, dx)
            if dy:
                self.device.write(self.ec.EV_REL, self.ec.REL_Y, dy)
            if dx or dy:
                self.device.syn()

    def release_all(self) -> None:
        if self._closed:
            return
        self._set_button(left=True, pressed=False)
        self._set_button(left=False, pressed=False)
        self._sensor_remainder_x = 0
        self._sensor_remainder_y = 0

    def close(self) -> None:
        if not self._closed:
            self.release_all()
            if sys.platform.startswith("linux"): self.device.close()
            self._closed = True


def create_mouse_backend(sensitivity: int = 100):
    return DesktopMouseBackend(sensitivity=sensitivity)

def create_gamepad_backend(
    deadzone: int = 8,
    sensitivity: int = 100,
    right_deadzone: int = 8,
    right_sensitivity: int = 100,
    gamepad_type: str = "playstation",
):
    if sys.platform == "win32":
        return WindowsGamepadBackend(deadzone, sensitivity, right_deadzone, right_sensitivity, gamepad_type)
    if sys.platform.startswith("linux"):
        return LinuxGamepadBackend(deadzone, sensitivity, right_deadzone, right_sensitivity, gamepad_type)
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

    def _desired_controls(
        self, packet: ControllerPacket, deadzone: int, sensitivity: int,
        invert_stick_x: bool = False, invert_stick_y: bool = False,
        invert_dpad_x: bool = False, invert_dpad_y: bool = False,
    ) -> set[str]:
        controls = {name for bit, name in enumerate(
            ("A", "B", "X", "Y", "L", "R", "START", "SELECT")
        ) if packet.pressed(bit)}

        threshold_sensitivity = round(78 * (100.0 / max(50, min(150, sensitivity))))
        threshold_deadzone = round(156 * max(0, min(50, deadzone)) / 100.0)
        threshold = max(threshold_sensitivity, threshold_deadzone)
        threshold = max(25, min(145, threshold))

        dpad_up, dpad_down = packet.pressed(8), packet.pressed(9)
        dpad_left, dpad_right = packet.pressed(10), packet.pressed(11)
        if invert_dpad_y: dpad_up, dpad_down = dpad_down, dpad_up
        if invert_dpad_x: dpad_left, dpad_right = dpad_right, dpad_left
        circle_x = -packet.circle_x if invert_stick_x else packet.circle_x
        circle_y = -packet.circle_y if invert_stick_y else packet.circle_y
        up = dpad_up or circle_y >= threshold
        down = dpad_down or circle_y <= -threshold
        left = dpad_left or circle_x <= -threshold
        right = dpad_right or circle_x >= threshold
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
        if packet.pressed(18):
            controls.add("HOME")
        if packet.left_trigger_pressed or packet.left_trigger >= 128:
            controls.add("L2")
        if packet.right_trigger_pressed or packet.right_trigger >= 128:
            controls.add("R2")
        for index in range(4):
            if packet.macro_pressed(index):
                controls.add(f"M{index + 1}")

        # Expose New 3DS controls only while the sender advertises that source.
        if packet.new3ds_inputs_enabled and packet.protocol_version >= 5:
            if packet.new3ds_zl_pressed:
                controls.add("ZL")
            if packet.new3ds_zr_pressed:
                controls.add("ZR")
            cstick_x = -packet.new3ds_cstick_x if invert_stick_x else packet.new3ds_cstick_x
            cstick_y = -packet.new3ds_cstick_y if invert_stick_y else packet.new3ds_cstick_y
            cstick_up = cstick_y >= threshold
            cstick_down = cstick_y <= -threshold
            cstick_left = cstick_x <= -threshold
            cstick_right = cstick_x >= threshold
            if cstick_up and not cstick_down:
                controls.add("CSTICK_UP")
            if cstick_down and not cstick_up:
                controls.add("CSTICK_DOWN")
            if cstick_left and not cstick_right:
                controls.add("CSTICK_LEFT")
            if cstick_right and not cstick_left:
                controls.add("CSTICK_RIGHT")

        if packet.left_trigger_pressed or packet.left_trigger >= 128:
            controls.add("L2")
        if packet.right_trigger_pressed or packet.right_trigger >= 128:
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
        invert_stick_x: bool = False,
        invert_stick_y: bool = False,
        invert_dpad_x: bool = False,
        invert_dpad_y: bool = False,
    ) -> None:
        if self._closed:
            return
        controls = self._desired_controls(
            packet, deadzone, sensitivity, invert_stick_x, invert_stick_y,
            invert_dpad_x, invert_dpad_y
        )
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
