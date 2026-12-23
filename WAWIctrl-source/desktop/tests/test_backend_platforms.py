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
        self.special_pressed = []
        self.special_released = []
        self.motion = {}

    def reset(self): pass
    def update(self): pass
    def press_button(self, button): self.pressed.append(button)
    def release_button(self, button): self.released.append(button)
    def press_special_button(self, special_button): self.special_pressed.append(special_button)
    def release_special_button(self, special_button): self.special_released.append(special_button)
    def directional_pad(self, direction): self.dpad = direction
    def gyroscope(self, **values): self.motion['gyro'] = values
    def accelerometer(self, **values): self.motion['accel'] = values
    def left_joystick_float(self, **values): self.left_stick = values
    def right_joystick_float(self, **values): self.right_stick = values
    def left_trigger(self, value): self.left_trigger_value = value
    def right_trigger(self, value): self.right_trigger_value = value


class WindowsGamepadBackendTests(unittest.TestCase):
    def test_right_stick_axes_and_both_trigger_channels_are_independent(self):
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = SimpleNamespace(**{name: index + 1 for index, name in enumerate(button_names)})
        dpad = SimpleNamespace(DS4_BUTTON_DPAD_NONE=8, DS4_BUTTON_DPAD_NORTH=0,
                               DS4_BUTTON_DPAD_NORTHEAST=1, DS4_BUTTON_DPAD_EAST=2,
                               DS4_BUTTON_DPAD_SOUTHEAST=3, DS4_BUTTON_DPAD_SOUTH=4,
                               DS4_BUTTON_DPAD_SOUTHWEST=5, DS4_BUTTON_DPAD_WEST=6,
                               DS4_BUTTON_DPAD_NORTHWEST=7)
        fake_module = ModuleType("vgamepad")
        fake_module.DS4_BUTTONS = buttons
        fake_module.DS4_SPECIAL_BUTTONS = SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        fake_module.DS4_DPAD_DIRECTIONS = dpad
        fake_module.VDS4Gamepad = FakeXboxPad

        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = WindowsGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100)
            try:
                backend.apply(make_packet(buttons=1 | (1 << 18)))
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 0.5)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], 1.0)  # DS4 Y axis is inverted relative to X360.
                self.assertEqual(backend.pad.left_trigger_value, 128)
                self.assertEqual(backend.pad.right_trigger_value, 255)
                self.assertIn(buttons.DS4_BUTTON_CROSS, backend.pad.pressed)
                self.assertIn(1, backend.pad.special_pressed)
            finally:
                backend.close()


class LinuxGamepadBackendTests(unittest.TestCase):
    def setUp(self):
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = SimpleNamespace(**{name: index + 1 for index, name in enumerate(button_names)})
        dpad = SimpleNamespace(
            DS4_BUTTON_DPAD_NONE=8, DS4_BUTTON_DPAD_NORTH=0,
            DS4_BUTTON_DPAD_NORTHEAST=1, DS4_BUTTON_DPAD_EAST=2,
            DS4_BUTTON_DPAD_SOUTHEAST=3, DS4_BUTTON_DPAD_SOUTH=4,
            DS4_BUTTON_DPAD_SOUTHWEST=5, DS4_BUTTON_DPAD_WEST=6,
            DS4_BUTTON_DPAD_NORTHWEST=7,
        )
        fake_module = ModuleType("vgamepad")
        fake_module.DS4_BUTTONS = buttons
        fake_module.DS4_SPECIAL_BUTTONS = SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        fake_module.DS4_DPAD_DIRECTIONS = dpad
        fake_module.VDS4Gamepad = FakeXboxPad
        self.patch = patch.dict(sys.modules, {"vgamepad": fake_module})
        self.patch.start()
        self.addCleanup(self.patch.stop)
        self.buttons = buttons
        self.backend = LinuxGamepadBackend(
            deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100
        )
        self.addCleanup(self.backend.close)

    def test_linux_ds4_keeps_gamepad_controls_and_publishes_motion(self):
        self.backend.apply(make_packet(
            buttons=1 | (1 << 18),
            gyro_active=True, accel_active=True,
            gyro_x=111, gyro_y=-222, gyro_z=333,
            accel_x=-444, accel_y=555, accel_z=-666,
        ))
        pad = self.backend.pad
        self.assertAlmostEqual(pad.right_stick["x_value_float"], 0.5)
        self.assertAlmostEqual(pad.right_stick["y_value_float"], 1.0)
        self.assertEqual(pad.left_trigger_value, 128)
        self.assertEqual(pad.right_trigger_value, 255)
        self.assertIn(self.buttons.DS4_BUTTON_CROSS, pad.pressed)
        self.assertIn(1, pad.special_pressed)
        self.assertEqual(pad.motion["gyro"], {"x_value": 111, "y_value": -222, "z_value": 333})
        self.assertEqual(pad.motion["accel"], {"x_value": -444, "y_value": 555, "z_value": -666})


if __name__ == "__main__":
    unittest.main()
