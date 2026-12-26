import unittest
from types import SimpleNamespace

from wawictrl_desktop.backends import WindowsGamepadBackend
from wawictrl_desktop.motion import MotionFrame


class FakePad:
    def __init__(self): self.events = []
    def reset(self): self.events.append(("reset",))
    def update(self): self.events.append(("update",))
    def press_button(self, **kw): self.events.append(("press", kw["button"]))
    def release_button(self, **kw): self.events.append(("release", kw["button"]))
    def directional_pad(self, **kw): self.events.append(("dpad", kw["direction"]))
    def left_joystick_float(self, **kw): self.events.append(("left", kw["x_value_float"], kw["y_value_float"]))
    def right_joystick_float(self, **kw): self.events.append(("right", kw["x_value_float"], kw["y_value_float"]))
    def left_trigger(self, **kw): self.events.append(("lt", kw["value"]))
    def right_trigger(self, **kw): self.events.append(("rt", kw["value"]))


class MotionBackendTests(unittest.TestCase):
    def _backend(self):
        backend = WindowsGamepadBackend.__new__(WindowsGamepadBackend)
        backend._closed = False
        backend.gamepad_type = "playstation"
        backend.deadzone = backend.right_deadzone = 0
        backend.sensitivity = backend.right_sensitivity = 100
        backend.pad = FakePad()
        backend.vg = SimpleNamespace(
            DS4_DPAD_DIRECTIONS=SimpleNamespace(
                DS4_BUTTON_DPAD_NONE=0, DS4_BUTTON_DPAD_NORTH=1,
                DS4_BUTTON_DPAD_SOUTH=2, DS4_BUTTON_DPAD_WEST=3,
                DS4_BUTTON_DPAD_EAST=4, DS4_BUTTON_DPAD_NORTHEAST=5,
                DS4_BUTTON_DPAD_NORTHWEST=6, DS4_BUTTON_DPAD_SOUTHEAST=7,
                DS4_BUTTON_DPAD_SOUTHWEST=8,
            ),
            DS4_SPECIAL_BUTTONS=SimpleNamespace(DS4_SPECIAL_BUTTON_PS=0),
        )
        backend._buttons = {}
        backend._trigger_buttons = {"left": 1, "right": 2}
        backend._pressed = set()
        backend._trigger_pressed = {"left": False, "right": False}
        backend._guide_pressed = False
        return backend

    def test_motion_overlay_combines_stick_and_dpad(self):
        backend = self._backend()
        packet = SimpleNamespace(
            pressed=lambda bit: False,
            left_trigger_digital=False, right_trigger_digital=False,
            left_trigger_pressed=False, right_trigger_pressed=False,
            left_trigger=0, right_trigger=0, circle_x=0, circle_y=0,
            right_stick_x=0, right_stick_y=0,
        )
        frame = MotionFrame(stick_x=78, stick_y=-78, directions=frozenset({"MOTION_UP", "MOTION_RIGHT"}))
        backend.apply(packet, frame, {"motion_enabled": True, "motion_gamepad": True,
                                      "motion_dpad": True, "motion_target_stick": "left"})
        self.assertIn(("left", 0.5, 0.5), backend.pad.events)
        self.assertIn(("dpad", 5), backend.pad.events)

    def test_keyboard_mode_motion_backend_outputs_stick_only(self):
        backend = self._backend()
        backend.apply_motion(MotionFrame(stick_x=156), {
            "motion_gamepad": True, "motion_dpad": False, "motion_target_stick": "right"
        })
        self.assertIn(("right", 1.0, 0.0), backend.pad.events)
        self.assertIn(("left", 0.0, 0.0), backend.pad.events)


if __name__ == "__main__":
    unittest.main()
