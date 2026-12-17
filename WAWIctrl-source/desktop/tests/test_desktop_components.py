import unittest

from wawictrl_desktop.backends import KeyboardBackend, normalize_axis
from wawictrl_desktop.diagnostics import Diagnostics
from wawictrl_desktop.protocol import ControllerPacket


def packet(buttons=0, circle_x=0, circle_y=0, macro_flags=0, left_trigger=0, right_trigger=0):
    return ControllerPacket(
        sequence=1,
        buttons=buttons | macro_flags,
        circle_x=circle_x,
        circle_y=circle_y,
        touching=False,
        touch_x=0,
        touch_y=0,
        protocol_version=2,
        left_trigger=left_trigger,
        right_trigger=right_trigger,
    )


class DiagnosticsTests(unittest.TestCase):
    def test_reports_socket_and_packet_state_without_network_identity(self):
        diagnostics = Diagnostics()
        diagnostics.receiver_started(4950, "192.168.1.20")
        diagnostics.receiver_listening()
        diagnostics.ack_sent()
        diagnostics.accepted_packet(packet(buttons=1), 100.0, 0)
        diagnostics.socket_error("OSError: Network is down", 1.0)

        report = diagnostics.report()
        self.assertIn("UDP port: 4950", report)
        self.assertIn("ACK packets sent: 1", report)
        self.assertIn("Network is down", report)
        self.assertIn("Valid packets: 1", report)
        self.assertNotIn("192.168.", report)
        self.assertNotIn("192.168.1.20", report)
        self.assertNotIn("MAC address:", report)


class SessionDiagnosticsTests(unittest.TestCase):
    def test_new_sender_session_resets_interval_window_and_jitter(self):
        diagnostics = Diagnostics()
        diagnostics.receiver_started(4950)
        diagnostics.receiver_listening()
        diagnostics.accepted_packet(packet(buttons=1), 10.0, 0, session_reset=True)
        diagnostics.accepted_packet(packet(buttons=2), 10.02, 0, session_reset=False)
        self.assertGreater(diagnostics.average_interval_ms, 0)
        diagnostics.accepted_packet(packet(buttons=1), 50.0, 0, session_reset=True)
        self.assertEqual(diagnostics.average_interval_ms, 0)
        self.assertEqual(diagnostics.jitter_ms, 0)


class MappingTests(unittest.TestCase):
    def setUp(self):
        self.backend = KeyboardBackend.__new__(KeyboardBackend)

    def test_dpad_and_circle_pad_share_direction_mappings(self):
        state = packet(circle_x=0, circle_y=156)
        controls = self.backend._desired_controls(state, deadzone=8, sensitivity=100)
        self.assertIn("UP", controls)

    def test_macro_bits_are_exposed_as_m1_to_m4(self):
        state = packet(macro_flags=(1 << 14) | (1 << 17))
        controls = self.backend._desired_controls(state, deadzone=8, sensitivity=100)
        self.assertIn("M1", controls)
        self.assertIn("M4", controls)
        self.assertNotIn("M2", controls)

    def test_analog_trigger_threshold_maps_to_keyboard_control(self):
        state = packet(left_trigger=200)
        controls = self.backend._desired_controls(state, deadzone=8, sensitivity=100)
        self.assertIn("L2", controls)

    def test_normalize_axis_respects_deadzone_and_sensitivity(self):
        self.assertEqual(normalize_axis(0), 0.0)
        self.assertEqual(normalize_axis(156, deadzone_percent=0, sensitivity_percent=100), 1.0)
        self.assertEqual(normalize_axis(156, deadzone_percent=0, sensitivity_percent=50), 0.5)


if __name__ == "__main__":
    unittest.main()
