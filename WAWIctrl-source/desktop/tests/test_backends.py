import ctypes
import sys
import types
import unittest
from unittest.mock import Mock, patch
from wawictrl_desktop.backends import DesktopMouseBackend, KeyboardBackend, LinuxGamepadBackend, WindowsGamepadBackend, normalize_axis
from wawictrl_desktop.protocol import ControllerPacket


def packet(**kwargs):
    values = dict(sequence=1, buttons=0, circle_x=0, circle_y=0,
                  touching=False, touch_x=0, touch_y=0, protocol_version=2)
    values.update(kwargs)
    return ControllerPacket(**values)


class FakeAbsInfo:
    def __init__(self, value, min, max, fuzz, flat, resolution):
        self.value, self.min, self.max = value, min, max
        self.fuzz, self.flat, self.resolution = fuzz, flat, resolution


class FakeUInput:
    instance = None
    def __init__(self, events, **kwargs):
        self.events, self.kwargs, self.writes, self.syn_count = events, kwargs, [], 0
        FakeUInput.instance = self
    def write(self, event_type, code, value):
        self.writes.append((event_type, code, value))
    def syn(self):
        self.syn_count += 1
    def close(self):
        pass


def fake_ecodes():
    values = {
        "EV_KEY": 1, "EV_ABS": 3,
        "BTN_SOUTH": 304, "BTN_EAST": 305, "BTN_WEST": 306, "BTN_NORTH": 307,
        "BTN_TL": 310, "BTN_TR": 311, "BTN_START": 315, "BTN_SELECT": 314,
        "BTN_DPAD_UP": 544, "BTN_DPAD_DOWN": 545, "BTN_DPAD_LEFT": 546, "BTN_DPAD_RIGHT": 547,
        "BTN_THUMBL": 317, "BTN_THUMBR": 318, "BTN_TL2": 312, "BTN_TR2": 313, "BTN_MODE": 316,
        "ABS_X": 0, "ABS_Y": 1, "ABS_Z": 2, "ABS_RX": 3, "ABS_RY": 4, "ABS_RZ": 5,
        "ABS_HAT2X": 10, "ABS_HAT2Y": 11,
        "ABS_THROTTLE": 12, "ABS_RUDDER": 13, "ABS_WHEEL": 14, "ABS_GAS": 15,
        "EV_REL": 2, "REL_X": 0, "REL_Y": 1, "BTN_LEFT": 272, "BTN_RIGHT": 273,
    }
    return types.SimpleNamespace(**values)


class LinuxGamepadBackendTests(unittest.TestCase):
    def setUp(self):
        self.ec = fake_ecodes()
        self.patch = patch.dict(sys.modules, {"evdev": types.SimpleNamespace(
            AbsInfo=FakeAbsInfo, UInput=FakeUInput, ecodes=self.ec)})
        self.patch.start()
        self.addCleanup(self.patch.stop)
        self.backend = LinuxGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100)
        self.device = FakeUInput.instance

    def tearDown(self):
        self.backend.close()

    def test_capabilities_follow_linux_gamepad_spec(self):
        axes = dict(self.device.events[self.ec.EV_ABS])
        for code in (self.ec.ABS_X, self.ec.ABS_Y, self.ec.ABS_RX, self.ec.ABS_RY,
                     self.ec.ABS_HAT2X, self.ec.ABS_HAT2Y):
            self.assertIn(code, axes)
        for code in (self.ec.ABS_Z, self.ec.ABS_RZ, self.ec.ABS_THROTTLE,
                     self.ec.ABS_RUDDER, self.ec.ABS_WHEEL, self.ec.ABS_GAS):
            self.assertIn(code, axes)
        self.assertEqual((0, 255), (axes[self.ec.ABS_HAT2Y].min, axes[self.ec.ABS_HAT2Y].max))

    def test_home_button_is_exposed_as_guide(self):
        self.backend.apply(packet(buttons=(1 << 18)))
        self.assertIn((self.ec.EV_KEY, self.ec.BTN_MODE, 1), self.device.writes)

    def test_right_stick_and_analog_triggers_are_separate(self):
        self.backend.apply(packet(right_stick_x=78, right_stick_y=-156,
                                  left_trigger=96, right_trigger=213))
        values = {code: value for typ, code, value in self.device.writes if typ == self.ec.EV_ABS}
        self.assertEqual(round(normalize_axis(78, 0, 100) * 32767), values[self.ec.ABS_RX])
        self.assertEqual(32767, values[self.ec.ABS_RY])
        self.assertEqual(96, values[self.ec.ABS_HAT2Y])
        self.assertEqual(213, values[self.ec.ABS_HAT2X])
        self.assertEqual(0, values[self.ec.ABS_Z])
        self.assertEqual(0, values[self.ec.ABS_RZ])

    def test_motion_axes_are_transmitted_and_zeroed_when_disabled(self):
        self.backend.apply(packet(protocol_version=3, gyro_active=True, accel_active=True,
                                  gyro_x=100, gyro_y=-200, gyro_z=300,
                                  accel_x=-400, accel_y=500, accel_z=-600))
        expected = {
            self.ec.ABS_Z: 100, self.ec.ABS_RZ: -200, self.ec.ABS_THROTTLE: 300,
            self.ec.ABS_RUDDER: -400, self.ec.ABS_WHEEL: 500, self.ec.ABS_GAS: -600,
        }
        for code, value in expected.items():
            self.assertIn((self.ec.EV_ABS, code, value), self.device.writes)
        self.backend.apply(packet(protocol_version=3, gyro_active=False, accel_active=False))
        for code in expected:
            self.assertIn((self.ec.EV_ABS, code, 0), self.device.writes)

    def test_digital_triggers_are_independent_buttons(self):
        self.backend.apply(packet(left_trigger_digital=True, left_trigger_pressed=True,
                                  right_trigger_digital=True, right_trigger_pressed=False))
        self.assertIn((self.ec.EV_KEY, self.ec.BTN_TL2, 1), self.device.writes)
        self.assertNotIn((self.ec.EV_KEY, self.ec.BTN_TR2, 1), self.device.writes)
        digital_axes = {
            code: value for typ, code, value in self.device.writes if typ == self.ec.EV_ABS
        }
        self.assertEqual(0, digital_axes[self.ec.ABS_HAT2Y])
        self.assertEqual(0, digital_axes[self.ec.ABS_HAT2X])
        self.backend.apply(packet(left_trigger_digital=True, left_trigger_pressed=False))
        self.assertIn((self.ec.EV_KEY, self.ec.BTN_TL2, 0), self.device.writes)


class FakeXboxPad:
    def __init__(self): self.calls = []
    def reset(self): self.calls.append(("reset",))
    def update(self): self.calls.append(("update",))
    def press_button(self, **kw): self.calls.append(("press_button", kw))
    def release_button(self, **kw): self.calls.append(("release_button", kw))
    def left_joystick_float(self, **kw): self.calls.append(("left_joystick_float", kw))
    def right_joystick_float(self, **kw): self.calls.append(("right_joystick_float", kw))
    def left_trigger(self, **kw): self.calls.append(("left_trigger", kw))
    def right_trigger(self, **kw): self.calls.append(("right_trigger", kw))


class LinuxMouseBackendTests(unittest.TestCase):
    def test_touchpad_sensitivity_scales_motion_and_carries_fractional_deltas(self):
        ec = fake_ecodes()
        fake_evdev = types.SimpleNamespace(UInput=FakeUInput, ecodes=ec)
        with patch.dict(sys.modules, {"evdev": fake_evdev}), patch("wawictrl_desktop.backends.sys.platform", "linux"):
            backend = DesktopMouseBackend(sensitivity=50)
            try:
                backend.apply(packet(protocol_version=3, mouse_dx=1, mouse_dy=-1))
                self.assertEqual([], FakeUInput.instance.writes)
                backend.apply(packet(protocol_version=3, mouse_dx=1, mouse_dy=-1))
                self.assertIn((ec.EV_REL, ec.REL_X, 1), FakeUInput.instance.writes)
                self.assertIn((ec.EV_REL, ec.REL_Y, -1), FakeUInput.instance.writes)

                backend.set_sensitivity(200)
                backend.apply(packet(protocol_version=3, mouse_dx=2, mouse_dy=-3))
                self.assertIn((ec.EV_REL, ec.REL_X, 4), FakeUInput.instance.writes)
                self.assertIn((ec.EV_REL, ec.REL_Y, -6), FakeUInput.instance.writes)
            finally:
                backend.close()

    def test_relative_motion_and_left_right_clicks(self):
        ec = fake_ecodes()
        fake_evdev = types.SimpleNamespace(UInput=FakeUInput, ecodes=ec)
        with patch.dict(sys.modules, {"evdev": fake_evdev}), patch("wawictrl_desktop.backends.sys.platform", "linux"):
            backend = DesktopMouseBackend()
            backend.apply(packet(protocol_version=3, mouse_dx=7, mouse_dy=-9,
                                 mouse_left_click=True, mouse_right_click=True))
            writes = FakeUInput.instance.writes
            self.assertIn((ec.EV_REL, ec.REL_X, 7), writes)
            self.assertIn((ec.EV_REL, ec.REL_Y, -9), writes)
            self.assertIn((ec.EV_KEY, ec.BTN_LEFT, 1), writes)
            self.assertIn((ec.EV_KEY, ec.BTN_LEFT, 0), writes)
            self.assertIn((ec.EV_KEY, ec.BTN_RIGHT, 1), writes)
            self.assertIn((ec.EV_KEY, ec.BTN_RIGHT, 0), writes)
            backend.close()

class FakeDS4Pad(FakeXboxPad):
    def press_special_button(self, **kw): self.calls.append(("press_special_button", kw))
    def release_special_button(self, **kw): self.calls.append(("release_special_button", kw))
    def directional_pad(self, **kw): self.calls.append(("directional_pad", kw))
    def gyroscope(self, **kw): self.calls.append(("gyroscope", kw))
    def accelerometer(self, **kw): self.calls.append(("accelerometer", kw))


class WindowsGamepadBackendTests(unittest.TestCase):
    def test_windows_ds4_maps_normal_controls_and_motion_axes(self):
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = types.SimpleNamespace(**{name: index for index, name in enumerate(button_names)})
        special = types.SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        dpad = types.SimpleNamespace(
            DS4_BUTTON_DPAD_NONE=8, DS4_BUTTON_DPAD_NORTH=0, DS4_BUTTON_DPAD_NORTHEAST=1,
            DS4_BUTTON_DPAD_EAST=2, DS4_BUTTON_DPAD_SOUTHEAST=3, DS4_BUTTON_DPAD_SOUTH=4,
            DS4_BUTTON_DPAD_SOUTHWEST=5, DS4_BUTTON_DPAD_WEST=6, DS4_BUTTON_DPAD_NORTHWEST=7,
        )
        fake = types.SimpleNamespace(DS4_BUTTONS=buttons, DS4_SPECIAL_BUTTONS=special,
                                     DS4_DPAD_DIRECTIONS=dpad, VDS4Gamepad=FakeDS4Pad)
        with patch.dict(sys.modules, {"vgamepad": fake}):
            backend = WindowsGamepadBackend(deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=150)
            backend.apply(packet(circle_x=-156, circle_y=78, right_stick_x=156, right_stick_y=-78,
                                 left_trigger_digital=True, left_trigger_pressed=True, right_trigger=124,
                                 buttons=(1 << 18) | (1 << 8) | (1 << 11),
                                 gyro_active=True, accel_active=True,
                                 gyro_x=101, gyro_y=-202, gyro_z=303,
                                 accel_x=-404, accel_y=505, accel_z=-606))
            calls = backend.pad.calls
            left = next(call[1] for call in calls if call[0] == "left_joystick_float")
            right = next(call[1] for call in calls if call[0] == "right_joystick_float")
            self.assertEqual(-1.0, left["x_value_float"])
            self.assertAlmostEqual(-normalize_axis(78, 0, 100), left["y_value_float"])
            self.assertAlmostEqual(1.0, right["x_value_float"], places=5)
            self.assertAlmostEqual(normalize_axis(78, 0, 150), right["y_value_float"])
            self.assertIn(("press_special_button", {"special_button": 1}), calls)
            self.assertIn(("directional_pad", {"direction": 1}), calls)
            self.assertIn(("left_trigger", {"value": 255}), calls)
            self.assertIn(("right_trigger", {"value": 124}), calls)
            self.assertIn(("press_button", {"button": buttons.DS4_BUTTON_TRIGGER_LEFT}), calls)
            self.assertNotIn(("press_button", {"button": buttons.DS4_BUTTON_TRIGGER_RIGHT}), calls)
            self.assertIn(("gyroscope", {"x_value": 101, "y_value": -202, "z_value": 303}), calls)
            self.assertIn(("accelerometer", {"x_value": -404, "y_value": 505, "z_value": -606}), calls)
            backend.apply(packet(gyro_active=False, accel_active=False))
            self.assertIn(("gyroscope", {"x_value": 0, "y_value": 0, "z_value": 0}), backend.pad.calls)
            self.assertIn(("accelerometer", {"x_value": 0, "y_value": 0, "z_value": 0}), backend.pad.calls)
            backend.apply(packet(left_trigger_digital=True, left_trigger_pressed=False))
            self.assertIn(("release_button", {"button": buttons.DS4_BUTTON_TRIGGER_LEFT}), backend.pad.calls)
            backend.close()

@unittest.skipUnless(sys.platform == "win32", "Win32 SendInput API only")
class WindowsKeyboardBackendTests(unittest.TestCase):
    def test_sendinput_uses_correct_structure_size_without_injecting_keys(self):
        send_input = Mock(return_value=1)
        fake_user32 = types.SimpleNamespace(SendInput=send_input)
        backend = KeyboardBackend.__new__(KeyboardBackend)

        with patch("ctypes.WinDLL", return_value=fake_user32):
            backend._init_windows()
            self.assertEqual(backend._resolve_windows("A"), ord("A"))
            self.assertEqual(backend._resolve_windows("ENTER"), 0x0D)
            self.assertEqual(backend._resolve_windows("F24"), 0x87)
            self.assertEqual(backend._tokens("CTRL+ALT+1"), ["CTRL", "ALT", "1"])
            backend._send_windows(backend._resolve_windows("A"), down=True)
            backend._send_windows(backend._resolve_windows("A"), down=False)

        expected_size = 40 if ctypes.sizeof(ctypes.c_void_p) == 8 else 28
        self.assertEqual(ctypes.sizeof(backend._INPUT), expected_size)
        self.assertEqual(send_input.call_count, 2)
        for call in send_input.call_args_list:
            self.assertEqual(call.args[0], 1)
            self.assertEqual(call.args[2], expected_size)




if __name__ == "__main__":
    unittest.main()
