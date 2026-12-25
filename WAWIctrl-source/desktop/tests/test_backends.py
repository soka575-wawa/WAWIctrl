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
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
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
        self.patch = patch.dict(sys.modules, {"vgamepad": fake})
        self.patch.start()
        self.addCleanup(self.patch.stop)
        self.backend = LinuxGamepadBackend(
            deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100
        )
        self.buttons = buttons

    def tearDown(self):
        self.backend.close()

    def test_linux_keeps_gamepad_controls_on_ds4_device(self):
        self.backend.apply(packet(
            circle_x=-156, circle_y=78, right_stick_x=156, right_stick_y=-78,
            left_trigger_digital=True, left_trigger_pressed=True,
            right_trigger=124, buttons=(1 << 18) | (1 << 8) | (1 << 11),
        ))
        calls = self.backend.pad.calls
        self.assertIn(("press_special_button", {"special_button": 1}), calls)
        self.assertIn(("left_trigger", {"value": 0}), calls)
        self.assertIn(("right_trigger", {"value": 124}), calls)
        self.assertIn(("press_button", {"button": self.buttons.DS4_BUTTON_TRIGGER_LEFT}), calls)
        self.assertNotIn(("press_button", {"button": self.buttons.DS4_BUTTON_TRIGGER_RIGHT}), calls)
        self.assertIn(("directional_pad", {"direction": 1}), calls)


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
                backend.apply(packet(protocol_version=4, mouse_dx=1, mouse_dy=-1))
                self.assertEqual([], FakeUInput.instance.writes)
                backend.apply(packet(protocol_version=3, mouse_dx=1, mouse_dy=-1))
                self.assertIn((ec.EV_REL, ec.REL_X, 1), FakeUInput.instance.writes)
                self.assertIn((ec.EV_REL, ec.REL_Y, -1), FakeUInput.instance.writes)

                backend.set_sensitivity(200)
                backend.apply(packet(protocol_version=4, mouse_dx=2, mouse_dy=-3))
                self.assertIn((ec.EV_REL, ec.REL_X, 4), FakeUInput.instance.writes)
                self.assertIn((ec.EV_REL, ec.REL_Y, -6), FakeUInput.instance.writes)

                backend.set_sensitivity(400)
                backend.apply(packet(protocol_version=4, mouse_dx=2, mouse_dy=-3))
                self.assertIn((ec.EV_REL, ec.REL_X, 8), FakeUInput.instance.writes)
                self.assertIn((ec.EV_REL, ec.REL_Y, -12), FakeUInput.instance.writes)
            finally:
                backend.close()

    def test_tap_drag_keeps_left_and_right_buttons_down_until_release(self):
        ec = fake_ecodes()
        fake_evdev = types.SimpleNamespace(UInput=FakeUInput, ecodes=ec)
        with patch.dict(sys.modules, {"evdev": fake_evdev}), patch("wawictrl_desktop.backends.sys.platform", "linux"):
            backend = DesktopMouseBackend()
            try:
                backend.apply(packet(protocol_version=4, mouse_dx=5, mouse_left_held=True))
                writes = FakeUInput.instance.writes
                self.assertIn((ec.EV_REL, ec.REL_X, 5), writes)
                self.assertIn((ec.EV_KEY, ec.BTN_LEFT, 1), writes)
                self.assertLess(
                    writes.index((ec.EV_KEY, ec.BTN_LEFT, 1)),
                    writes.index((ec.EV_REL, ec.REL_X, 5)),
                )
                self.assertNotIn((ec.EV_KEY, ec.BTN_LEFT, 0), writes)

                FakeUInput.instance.writes.clear()
                backend.apply(packet(protocol_version=4, mouse_dx=2, mouse_left_held=True))
                self.assertIn((ec.EV_REL, ec.REL_X, 2), FakeUInput.instance.writes)
                self.assertNotIn((ec.EV_KEY, ec.BTN_LEFT, 1), FakeUInput.instance.writes)

                backend.apply(packet(protocol_version=4, mouse_right_held=True))
                self.assertIn((ec.EV_KEY, ec.BTN_LEFT, 0), FakeUInput.instance.writes)
                self.assertIn((ec.EV_KEY, ec.BTN_RIGHT, 1), FakeUInput.instance.writes)

                backend.apply(packet(protocol_version=4))
                self.assertEqual((ec.EV_KEY, ec.BTN_RIGHT, 0), FakeUInput.instance.writes[-1])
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


class WindowsGamepadBackendTests(unittest.TestCase):
    def test_windows_xbox360_profile_maps_controls_and_binary_triggers(self):
        names = (
            "XUSB_GAMEPAD_A XUSB_GAMEPAD_B XUSB_GAMEPAD_X XUSB_GAMEPAD_Y "
            "XUSB_GAMEPAD_LEFT_SHOULDER XUSB_GAMEPAD_RIGHT_SHOULDER "
            "XUSB_GAMEPAD_START XUSB_GAMEPAD_BACK XUSB_GAMEPAD_DPAD_UP "
            "XUSB_GAMEPAD_DPAD_DOWN XUSB_GAMEPAD_DPAD_LEFT XUSB_GAMEPAD_DPAD_RIGHT "
            "XUSB_GAMEPAD_LEFT_THUMB XUSB_GAMEPAD_RIGHT_THUMB XUSB_GAMEPAD_GUIDE"
        ).split()
        xusb = types.SimpleNamespace(**{name: index + 1 for index, name in enumerate(names)})
        fake = types.SimpleNamespace(XUSB_BUTTON=xusb, VX360Gamepad=FakeXboxPad)
        with patch.dict(sys.modules, {"vgamepad": fake}):
            backend = WindowsGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0, right_sensitivity=100,
                gamepad_type="xbox360",
            )
            backend.apply(packet(
                left_trigger_digital=True, left_trigger_pressed=True,
                right_trigger=124, buttons=(1 << 0) | (1 << 8) | (1 << 18),
            ))
            calls = backend.pad.calls
            self.assertIn(("press_button", {"button": xusb.XUSB_GAMEPAD_A}), calls)
            self.assertIn(("press_button", {"button": xusb.XUSB_GAMEPAD_DPAD_UP}), calls)
            self.assertIn(("press_button", {"button": xusb.XUSB_GAMEPAD_GUIDE}), calls)
            self.assertIn(("left_trigger", {"value": 255}), calls)
            self.assertIn(("right_trigger", {"value": 124}), calls)

            backend.pad.calls.clear()
            backend.apply(packet(left_trigger=91, right_trigger_digital=True, right_trigger_pressed=False))
            self.assertIn(("left_trigger", {"value": 91}), backend.pad.calls)
            self.assertIn(("right_trigger", {"value": 0}), backend.pad.calls)
            backend.close()

    def test_windows_ds4_maps_normal_controls(self):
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
                                 buttons=(1 << 18) | (1 << 8) | (1 << 11)))
            calls = backend.pad.calls
            left = next(call[1] for call in calls if call[0] == "left_joystick_float")
            right = next(call[1] for call in calls if call[0] == "right_joystick_float")
            self.assertEqual(-1.0, left["x_value_float"])
            self.assertAlmostEqual(-normalize_axis(78, 0, 100), left["y_value_float"])
            self.assertAlmostEqual(1.0, right["x_value_float"], places=5)
            self.assertAlmostEqual(normalize_axis(78, 0, 150), right["y_value_float"])
            self.assertIn(("press_special_button", {"special_button": 1}), calls)
            self.assertIn(("directional_pad", {"direction": 1}), calls)
            self.assertIn(("left_trigger", {"value": 0}), calls)
            self.assertIn(("right_trigger", {"value": 124}), calls)
            self.assertIn(("press_button", {"button": buttons.DS4_BUTTON_TRIGGER_LEFT}), calls)
            self.assertNotIn(("press_button", {"button": buttons.DS4_BUTTON_TRIGGER_RIGHT}), calls)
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



class FakeExtendedReport:
    def __init__(self):
        self.wTimestamp = 0


class FakeExtendedReportContainer:
    def __init__(self):
        self.Report = FakeExtendedReport()


class FakeDS4MotionPad(FakeDS4Pad):
    def __init__(self):
        super().__init__()
        self.report = object()
        self.extended_report = FakeExtendedReportContainer()
    def _sync_extended_report(self):
        self.calls.append(("sync_extended_report",))
    def gyroscope(self, x_value, y_value, z_value):
        self.calls.append(("gyroscope", (x_value, y_value, z_value)))
    def accelerometer(self, x_value, y_value, z_value):
        self.calls.append(("accelerometer", (x_value, y_value, z_value)))
    def update_from_report(self, report):
        self.calls.append(("update_from_report",))
    def update_from_extended_report(self, report):
        self.calls.append(("update_from_extended_report", report.Report.wTimestamp))


class MotionBackendTests(unittest.TestCase):
    def test_ds4_motion_is_scaled_and_axes_are_reordered(self):
        from wawictrl_desktop.motion import (
            MOTION_FLAG_ACCEL_ENABLED, MOTION_FLAG_ACCEL_CALIBRATED, MOTION_FLAG_GYRO_ENABLED,
            MOTION_FLAG_GYRO_CALIBRATED, MOTION_SENSOR_ACCEL,
            MOTION_SENSOR_GYRO, MotionPacket, MotionSample,
        )
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = types.SimpleNamespace(**{name: index for index, name in enumerate(button_names)})
        special = types.SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        dpad = types.SimpleNamespace(DS4_BUTTON_DPAD_NONE=8)
        fake = types.SimpleNamespace(
            DS4_BUTTONS=buttons, DS4_SPECIAL_BUTTONS=special,
            DS4_DPAD_DIRECTIONS=dpad, VDS4Gamepad=FakeDS4MotionPad,
        )
        packet_value = MotionPacket(
            sequence=4,
            flags=MOTION_FLAG_ACCEL_ENABLED | MOTION_FLAG_ACCEL_CALIBRATED | MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED,
            accel_raw_per_g=512,
            gyro_raw_per_dps_x1000=14375,
            samples=(
                MotionSample(1_000_000, MOTION_SENSOR_ACCEL, 512, -256, 1024),
                MotionSample(1_010_000, MOTION_SENSOR_GYRO, 14375, -7187, 0),
            ),
        )
        with patch.dict(sys.modules, {"vgamepad": fake}):
            backend = WindowsGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="playstation",
            )
            try:
                self.assertTrue(backend.supports_motion_output())
                self.assertEqual(2, backend.apply_motion(packet_value))
                calls = backend.pad.calls
                self.assertIn(("accelerometer", (8192, -4096, 16384)), calls)
                self.assertIn(("gyroscope", (-8191, 0, 16384)), calls)
                timestamps = [
                    item[1] for item in calls if item[0] == "update_from_extended_report"
                ]
                self.assertEqual(2, len(timestamps))
                # The DS4 extended report timestamp is an unsigned 16-bit counter
                # at 187500 ticks/second and therefore wraps approximately every
                # 349 ms. Compare the modular delta, not the absolute values.
                delta = (timestamps[1] - timestamps[0]) & 0xFFFF
                self.assertGreater(delta, 0)
                self.assertLess(delta, 2500)
            finally:
                backend.close()


    def test_sensor_timestamp_reset_after_3ds_reboot_reanchors_ds4_clock(self):
        from wawictrl_desktop.motion import (
            MOTION_FLAG_GYRO_ENABLED, MOTION_FLAG_GYRO_CALIBRATED, MOTION_SENSOR_GYRO,
            MotionPacket, MotionSample,
        )
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = types.SimpleNamespace(**{name: index for index, name in enumerate(button_names)})
        special = types.SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        dpad = types.SimpleNamespace(DS4_BUTTON_DPAD_NONE=8)
        fake = types.SimpleNamespace(
            DS4_BUTTONS=buttons, DS4_SPECIAL_BUTTONS=special,
            DS4_DPAD_DIRECTIONS=dpad, VDS4Gamepad=FakeDS4MotionPad,
        )

        with patch.dict(sys.modules, {"vgamepad": fake}), patch(
            "wawictrl_desktop.backends.time.monotonic",
            side_effect=[1000.0, 1000.01, 1000.02],
        ):
            backend = WindowsGamepadBackend(gamepad_type="playstation")
            try:
                def motion(timestamp):
                    return MotionPacket(
                        sequence=1, flags=MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED,
                        accel_raw_per_g=512, gyro_raw_per_dps_x1000=14375,
                        samples=(MotionSample(
                            timestamp, MOTION_SENSOR_GYRO, 14375, 0, 0
                        ),),
                    )

                backend.apply_motion(motion(8_000_000_000))
                first_report_time = backend._last_motion_report_time_us
                backend.apply_motion(motion(1_000))

                self.assertEqual(1_000_010_000, backend._last_motion_report_time_us)
                self.assertGreater(
                    backend._last_motion_report_time_us,
                    first_report_time,
                )
                self.assertEqual(1_000_009_000, backend._motion_clock_offset_us)
            finally:
                backend.close()


    def test_controller_reports_do_not_emit_fake_imu_samples(self):
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = types.SimpleNamespace(**{name: index for index, name in enumerate(button_names)})
        special = types.SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        dpad = types.SimpleNamespace(
            DS4_BUTTON_DPAD_NONE=8, DS4_BUTTON_DPAD_NORTH=0, DS4_BUTTON_DPAD_NORTHEAST=1,
            DS4_BUTTON_DPAD_EAST=2, DS4_BUTTON_DPAD_SOUTHEAST=3, DS4_BUTTON_DPAD_SOUTH=4,
            DS4_BUTTON_DPAD_SOUTHWEST=5, DS4_BUTTON_DPAD_WEST=6, DS4_BUTTON_DPAD_NORTHWEST=7,
        )
        fake = types.SimpleNamespace(
            DS4_BUTTONS=buttons, DS4_SPECIAL_BUTTONS=special,
            DS4_DPAD_DIRECTIONS=dpad, VDS4Gamepad=FakeDS4MotionPad,
        )
        with patch.dict(sys.modules, {"vgamepad": fake}):
            backend = WindowsGamepadBackend(
                deadzone=0, sensitivity=100, right_deadzone=0,
                right_sensitivity=100, gamepad_type="playstation",
            )
            try:
                backend.pad.calls.clear()
                backend.apply(packet(circle_x=32, circle_y=-16))
                self.assertIn(("update_from_report",), backend.pad.calls)
                self.assertFalse(any(call[0] == "update_from_extended_report" for call in backend.pad.calls))
            finally:
                backend.close()




    def test_linux_ds4_profile_uses_extended_reports_for_motion(self):
        from wawictrl_desktop.motion import (
            MOTION_FLAG_GYRO_ENABLED, MOTION_FLAG_GYRO_CALIBRATED, MOTION_SENSOR_GYRO,
            MotionPacket, MotionSample,
        )
        button_names = (
            "DS4_BUTTON_CROSS DS4_BUTTON_CIRCLE DS4_BUTTON_SQUARE DS4_BUTTON_TRIANGLE "
            "DS4_BUTTON_SHOULDER_LEFT DS4_BUTTON_SHOULDER_RIGHT DS4_BUTTON_OPTIONS "
            "DS4_BUTTON_SHARE DS4_BUTTON_THUMB_LEFT DS4_BUTTON_THUMB_RIGHT "
            "DS4_BUTTON_TRIGGER_LEFT DS4_BUTTON_TRIGGER_RIGHT"
        ).split()
        buttons = types.SimpleNamespace(**{name: index for index, name in enumerate(button_names)})
        special = types.SimpleNamespace(DS4_SPECIAL_BUTTON_PS=1)
        dpad = types.SimpleNamespace(DS4_BUTTON_DPAD_NONE=8)
        fake = types.SimpleNamespace(
            DS4_BUTTONS=buttons, DS4_SPECIAL_BUTTONS=special,
            DS4_DPAD_DIRECTIONS=dpad, VDS4Gamepad=FakeDS4MotionPad,
        )
        with patch.dict(sys.modules, {"vgamepad": fake}):
            backend = LinuxGamepadBackend(gamepad_type="playstation")
            try:
                backend.apply_motion(MotionPacket(
                    sequence=5, flags=MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED,
                    accel_raw_per_g=512, gyro_raw_per_dps_x1000=14375,
                    samples=(MotionSample(2_000_000, MOTION_SENSOR_GYRO, 14375, 0, -14375),),
                ))
                self.assertTrue(any(call[0] == "update_from_extended_report" for call in backend.pad.calls))
                self.assertIn(("gyroscope", (0, -16384, 16384)), backend.pad.calls)
            finally:
                backend.close()




if __name__ == "__main__":
    unittest.main()
