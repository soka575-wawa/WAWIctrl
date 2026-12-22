"""Cross-platform gamepad mapping tests with mocked native drivers."""

import sys
import unittest
from types import ModuleType, SimpleNamespace
from unittest.mock import patch

from wawictrl_desktop.backends import LinuxGamepadBackend, WindowsGamepadBackend
from wawictrl_desktop.protocol import ControllerPacket


def make_packet(**overrides):
    values = {
        "sequence": 1,
        "buttons": 0,
        "circle_x": 0,
        "circle_y": 0,
        "touching": False,
        "touch_x": 0,
        "touch_y": 0,
        "protocol_version": 2,
        "right_stick_x": 78,
        "right_stick_y": -156,
        "left_trigger": 128,
        "right_trigger": 64,
        "left_trigger_digital": False,
        "right_trigger_digital": True,
        "left_trigger_pressed": False,
        "right_trigger_pressed": True,
    }
    values.update(overrides)
    return ControllerPacket(**values)


class FakeXboxPad:
    def __init__(self):
        self.left_stick = None
        self.right_stick = None
        self.left_trigger_value = None
        self.right_trigger_value = None
        self.pressed = []
        self.released = []

    def reset(self):
        pass

    def update(self):
        pass

    def press_button(self, button):
        self.pressed.append(button)

    def release_button(self, button):
        self.released.append(button)

    def left_joystick_float(self, **values):
        self.left_stick = values

    def right_joystick_float(self, **values):
        self.right_stick = values

    def left_trigger(self, value):
        self.left_trigger_value = value

    def right_trigger(self, value):
        self.right_trigger_value = value


class WindowsGamepadBackendTests(unittest.TestCase):
    def test_right_stick_axes_and_both_trigger_channels_are_independent(self):
        button_names = (
            "A", "B", "X", "Y", "LEFT_SHOULDER", "RIGHT_SHOULDER",
            "START", "BACK", "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT",
            "DPAD_RIGHT", "LEFT_THUMB", "RIGHT_THUMB", "GUIDE",
        )
        buttons = SimpleNamespace(**{
            f"XUSB_GAMEPAD_{name}": index + 1
            for index, name in enumerate(button_names)
        })
        fake_module = ModuleType("vgamepad")
        fake_module.XUSB_BUTTON = buttons
        fake_module.VX360Gamepad = FakeXboxPad

        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = WindowsGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100)
            try:
                backend.apply(make_packet(buttons=1 | (1 << 18)))
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 0.5)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], -1.0)
                self.assertEqual(backend.pad.left_trigger_value, 128)
                self.assertEqual(backend.pad.right_trigger_value, 255)
                self.assertIn(buttons.XUSB_GAMEPAD_A, backend.pad.pressed)
                self.assertIn(buttons.XUSB_GAMEPAD_GUIDE, backend.pad.pressed)
            finally:
                backend.close()


class FakeAbsInfo:
    def __init__(self, value, min, max, fuzz, flat, resolution):
        self.value = value
        self.min = min
        self.max = max
        self.fuzz = fuzz
        self.flat = flat
        self.resolution = resolution


class FakeUInput:
    instances = []

    def __init__(self, **kwargs):
        self.options = kwargs
        self.writes = []
        self.closed = False
        self.__class__.instances.append(self)

    def write(self, event_type, code, value):
        self.writes.append((event_type, code, value))

    def syn(self):
        pass

    def close(self):
        self.closed = True


class LinuxGamepadBackendTests(unittest.TestCase):
    def setUp(self):
        FakeUInput.instances = []
        names = (
            "EV_KEY", "EV_ABS", "BTN_SOUTH", "BTN_EAST", "BTN_WEST",
            "BTN_NORTH", "BTN_TL", "BTN_TR", "BTN_START", "BTN_SELECT",
            "BTN_DPAD_UP", "BTN_DPAD_DOWN", "BTN_DPAD_LEFT", "BTN_DPAD_RIGHT",
            "BTN_THUMBL", "BTN_THUMBR", "BTN_TL2", "BTN_TR2", "BTN_MODE",
            "ABS_X", "ABS_Y", "ABS_RX", "ABS_RY", "ABS_HAT2Y", "ABS_HAT2X",
        )
        values = {name: index + 1 for index, name in enumerate(names)}
        self.ecodes = SimpleNamespace(**values)
        fake_module = ModuleType("evdev")
        fake_module.AbsInfo = FakeAbsInfo
        fake_module.UInput = FakeUInput
        fake_module.ecodes = self.ecodes
        self.patch = patch.dict(sys.modules, {"evdev": fake_module})
        self.patch.start()
        self.addCleanup(self.patch.stop)

    def test_axes_and_analog_digital_triggers_use_separate_linux_events(self):
        backend = LinuxGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100)
        try:
            backend.apply(make_packet(buttons=1 | (1 << 18)))
            written = {
                (event_type, code): value
                for event_type, code, value in backend.device.writes
            }
            self.assertEqual(written[(self.ecodes.EV_ABS, self.ecodes.ABS_RX)], 16384)
            self.assertEqual(written[(self.ecodes.EV_ABS, self.ecodes.ABS_RY)], 32767)
            self.assertEqual(written[(self.ecodes.EV_ABS, self.ecodes.ABS_HAT2Y)], 128)
            self.assertEqual(written[(self.ecodes.EV_ABS, self.ecodes.ABS_HAT2X)], 0)
            self.assertEqual(written[(self.ecodes.EV_KEY, self.ecodes.BTN_TR2)], 1)
            self.assertEqual(written[(self.ecodes.EV_KEY, self.ecodes.BTN_SOUTH)], 1)
            self.assertEqual(written[(self.ecodes.EV_KEY, self.ecodes.BTN_MODE)], 1)
        finally:
            backend.close()


if __name__ == "__main__":
    unittest.main()
