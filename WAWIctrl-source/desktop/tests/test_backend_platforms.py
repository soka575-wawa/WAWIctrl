"""Cross-platform gamepad mapping tests with mocked native drivers."""

import sys
import unittest
from types import ModuleType, SimpleNamespace
from unittest.mock import patch

from wawictrl_desktop.backends import LinuxGamepadBackend, WindowsGamepadBackend
from wawictrl_desktop.protocol import ControllerPacket


def make_packet(**overrides):
    values = {
        "sequence": 1, "buttons": 0, "circle_x": 0, "circle_y": 0,
        "touching": False, "touch_x": 0, "touch_y": 0,
        "protocol_version": 4, "right_stick_x": 78, "right_stick_y": -156,
        "left_trigger": 128, "right_trigger": 64,
        "left_trigger_digital": False, "right_trigger_digital": True,
        "left_trigger_pressed": False, "right_trigger_pressed": True,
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

    def reset(self): pass
    def update(self): pass
    def press_button(self, button): self.pressed.append(button)
    def release_button(self, button): self.released.append(button)
    def press_special_button(self, special_button): self.special_pressed.append(special_button)
    def release_special_button(self, special_button): self.special_released.append(special_button)
    def directional_pad(self, direction): self.dpad = direction
    def left_joystick_float(self, **values): self.left_stick = values
    def right_joystick_float(self, **values): self.right_stick = values
    def left_trigger(self, value): self.left_trigger_value = value
    def right_trigger(self, value): self.right_trigger_value = value


def fake_vgamepad_module():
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
    module = ModuleType("vgamepad")
    module.DS4_BUTTONS = buttons
    module.DS4_SPECIAL_BUTTONS = SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
    module.DS4_DPAD_DIRECTIONS = dpad
    module.VDS4Gamepad = FakeXboxPad
    module.XUSB_BUTTON = SimpleNamespace(
        XUSB_GAMEPAD_A=101, XUSB_GAMEPAD_B=102,
        XUSB_GAMEPAD_X=103, XUSB_GAMEPAD_Y=104,
        XUSB_GAMEPAD_LEFT_SHOULDER=105, XUSB_GAMEPAD_RIGHT_SHOULDER=106,
        XUSB_GAMEPAD_START=107, XUSB_GAMEPAD_BACK=108,
        XUSB_GAMEPAD_DPAD_UP=109, XUSB_GAMEPAD_DPAD_DOWN=110,
        XUSB_GAMEPAD_DPAD_LEFT=111, XUSB_GAMEPAD_DPAD_RIGHT=112,
        XUSB_GAMEPAD_LEFT_THUMB=113, XUSB_GAMEPAD_RIGHT_THUMB=114,
        XUSB_GAMEPAD_GUIDE=115,
    )
    module.VX360Gamepad = FakeXboxPad
    return module, buttons


class WindowsGamepadBackendTests(unittest.TestCase):
    def test_right_stick_and_trigger_channels_map_to_ds4(self):
        fake_module, buttons = fake_vgamepad_module()
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = WindowsGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100)
            try:
                backend.apply(make_packet(buttons=1 | (1 << 18)))
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 0.5)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], 1.0)
                self.assertEqual(backend.pad.left_trigger_value, 128)
                self.assertEqual(backend.pad.right_trigger_value, 64)
                self.assertIn(buttons.DS4_BUTTON_TRIGGER_RIGHT, backend.pad.pressed)
                self.assertIn(buttons.DS4_BUTTON_CROSS, backend.pad.pressed)
                self.assertIn(1, backend.pad.special_pressed)
                backend.apply(make_packet(
                    protocol_version=5, right_stick_x=-31, right_stick_y=42,
                    new3ds_inputs_enabled=True, new3ds_cstick_x=-31, new3ds_cstick_y=42,
                    new3ds_zl_pressed=True,
                ))
                self.assertAlmostEqual(-31 / 156, backend.pad.right_stick["x_value_float"])
                self.assertAlmostEqual(-42 / 156, backend.pad.right_stick["y_value_float"])
            finally:
                backend.close()

    def test_windows_xbox_y_axis_and_inversion_options(self):
        fake_module, _ = fake_vgamepad_module()
        xbox = fake_module.XUSB_BUTTON
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = WindowsGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="xbox360",
            )
            try:
                backend.apply(make_packet(circle_x=156, circle_y=156,
                                          right_stick_x=156, right_stick_y=156))
                self.assertAlmostEqual(backend.pad.left_stick["y_value_float"], 1.0)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], 1.0)

                backend.apply(make_packet(
                    buttons=(1 << 8) | (1 << 11),
                    circle_x=156, circle_y=156, right_stick_x=-156, right_stick_y=156,
                ), motion_settings={
                    "invert_stick_x": True, "invert_stick_y": True,
                    "invert_dpad_x": True, "invert_dpad_y": True,
                })
                self.assertAlmostEqual(backend.pad.left_stick["x_value_float"], -1.0)
                self.assertAlmostEqual(backend.pad.left_stick["y_value_float"], -1.0)
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 1.0)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], -1.0)
                self.assertIn(xbox.XUSB_GAMEPAD_DPAD_DOWN, backend.pad.pressed)
                self.assertIn(xbox.XUSB_GAMEPAD_DPAD_LEFT, backend.pad.pressed)
                self.assertNotIn(xbox.XUSB_GAMEPAD_DPAD_UP, backend.pad.pressed)
                self.assertNotIn(xbox.XUSB_GAMEPAD_DPAD_RIGHT, backend.pad.pressed)
            finally:
                backend.close()

    def test_windows_ds4_keeps_its_native_vertical_sign_and_inversion_options(self):
        fake_module, _ = fake_vgamepad_module()
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = WindowsGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="playstation",
            )
            try:
                backend.apply(make_packet(circle_y=156, right_stick_y=156))
                self.assertAlmostEqual(backend.pad.left_stick["y_value_float"], -1.0)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], -1.0)
                backend.apply(make_packet(
                    buttons=(1 << 8) | (1 << 11), circle_y=156, right_stick_y=156,
                ), motion_settings={
                    "invert_stick_y": True, "invert_dpad_x": True, "invert_dpad_y": True,
                })
                self.assertAlmostEqual(backend.pad.left_stick["y_value_float"], 1.0)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], 1.0)
                self.assertEqual(backend.pad.dpad, 5)  # Up+Right becomes Down+Left.
            finally:
                backend.close()


class LinuxGamepadBackendTests(unittest.TestCase):
    def test_linux_backend_maps_gamepad_controls(self):
        fake_module, buttons = fake_vgamepad_module()
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = LinuxGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100
            )
            try:
                backend.apply(make_packet(buttons=1 | (1 << 18)))
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 0.5)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], 1.0)
                self.assertEqual(backend.pad.left_trigger_value, 128)
                self.assertEqual(backend.pad.right_trigger_value, 64)
                self.assertIn(buttons.DS4_BUTTON_TRIGGER_RIGHT, backend.pad.pressed)
                self.assertIn(buttons.DS4_BUTTON_CROSS, backend.pad.pressed)
                self.assertIn(1, backend.pad.special_pressed)
                backend.apply(make_packet(
                    protocol_version=5, right_stick_x=-31, right_stick_y=42,
                    new3ds_inputs_enabled=True, new3ds_cstick_x=-31, new3ds_cstick_y=42,
                    new3ds_zr_pressed=True,
                ))
                self.assertAlmostEqual(-31 / 156, backend.pad.right_stick["x_value_float"])
                self.assertAlmostEqual(-42 / 156, backend.pad.right_stick["y_value_float"])
            finally:
                backend.close()

    def test_linux_ds4_vertical_direction_and_dpad_inversion(self):
        fake_module, _ = fake_vgamepad_module()
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = LinuxGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="playstation",
            )
            try:
                backend.apply(make_packet(circle_y=156, right_stick_y=156))
                self.assertAlmostEqual(backend.pad.left_stick["y_value_float"], -1.0)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], -1.0)
                backend.apply(make_packet(buttons=(1 << 8) | (1 << 11)),
                              motion_settings={"invert_dpad_x": True, "invert_dpad_y": True})
                self.assertEqual(backend.pad.dpad, 5)
            finally:
                backend.close()

    def test_linux_xbox360_profile_maps_buttons_axes_and_digital_triggers(self):
        fake_module, _ = fake_vgamepad_module()
        xbox = fake_module.XUSB_BUTTON
        with patch.dict(sys.modules, {"vgamepad": fake_module}):
            backend = LinuxGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="xbox360",
            )
            try:
                backend.apply(make_packet(buttons=(1 << 0) | (1 << 8) | (1 << 18)))
                self.assertIn(xbox.XUSB_GAMEPAD_A, backend.pad.pressed)
                self.assertIn(xbox.XUSB_GAMEPAD_DPAD_UP, backend.pad.pressed)
                self.assertIn(xbox.XUSB_GAMEPAD_GUIDE, backend.pad.pressed)
                self.assertAlmostEqual(backend.pad.right_stick["x_value_float"], 0.5)
                self.assertAlmostEqual(backend.pad.right_stick["y_value_float"], -1.0)
                self.assertEqual(backend.pad.left_trigger_value, 128)
                self.assertEqual(backend.pad.right_trigger_value, 255)

                backend.apply(make_packet(
                    buttons=0, left_trigger=0, right_trigger=64,
                    left_trigger_digital=True, left_trigger_pressed=True,
                    right_trigger_digital=False, right_trigger_pressed=False,
                ))
                self.assertEqual(backend.pad.left_trigger_value, 255)
                self.assertEqual(backend.pad.right_trigger_value, 64)
            finally:
                backend.close()


if __name__ == "__main__":
    unittest.main()
