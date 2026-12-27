import unittest

from wawictrl_desktop.backends import KeyboardBackend
from wawictrl_desktop.protocol import ControllerPacket


class KeyboardNew3DSTests(unittest.TestCase):
    def make_packet(self, **overrides):
        values = dict(
            sequence=1, buttons=0, circle_x=0, circle_y=0,
            touching=False, touch_x=0, touch_y=0,
            protocol_version=5, new3ds_inputs_enabled=True,
        )
        values.update(overrides)
        return ControllerPacket(**values)

    def desired(self, packet):
        backend = object.__new__(KeyboardBackend)
        return KeyboardBackend._desired_controls(backend, packet, deadzone=8, sensitivity=100)

    def test_new3ds_buttons_and_cstick_are_exposed_in_keyboard_mode(self):
        packet = self.make_packet(
            new3ds_cstick_x=140,
            new3ds_cstick_y=0,
            new3ds_zl_pressed=True,
            new3ds_zr_pressed=True,
        )
        controls = self.desired(packet)
        self.assertIn("ZL", controls)
        self.assertIn("ZR", controls)
        self.assertIn("CSTICK_RIGHT", controls)

    def test_cstick_diagonals_are_independent_and_not_opposed(self):
        packet = self.make_packet(new3ds_cstick_x=-140, new3ds_cstick_y=140)
        controls = self.desired(packet)
        self.assertIn("CSTICK_LEFT", controls)
        self.assertIn("CSTICK_UP", controls)
        self.assertNotIn("CSTICK_RIGHT", controls)
        self.assertNotIn("CSTICK_DOWN", controls)

    def test_controls_are_suppressed_when_new3ds_source_is_disabled(self):
        packet = self.make_packet(
            new3ds_inputs_enabled=False,
            new3ds_cstick_x=140,
            new3ds_zl_pressed=True,
        )
        controls = self.desired(packet)
        self.assertNotIn("ZL", controls)
        self.assertFalse(any(name.startswith("CSTICK_") for name in controls))

    def test_legacy_protocol_never_exposes_new3ds_controls(self):
        packet = self.make_packet(
            protocol_version=4,
            new3ds_cstick_x=140,
            new3ds_zl_pressed=True,
        )
        controls = self.desired(packet)
        self.assertNotIn("ZL", controls)
        self.assertFalse(any(name.startswith("CSTICK_") for name in controls))


if __name__ == "__main__":
    unittest.main()
