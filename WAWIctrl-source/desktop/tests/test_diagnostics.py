import time
import unittest

from wawictrl_desktop.diagnostics import Diagnostics
from wawictrl_desktop.motion import (
    MOTION_FLAG_ACCEL_CALIBRATED,
    MOTION_FLAG_ACCEL_ENABLED,
    MOTION_FLAG_GYRO_CALIBRATED,
    MOTION_FLAG_GYRO_ENABLED,
    MOTION_SENSOR_ACCEL,
    MOTION_SENSOR_GYRO,
    MotionPacket,
    MotionSample,
)
from wawictrl_desktop.protocol import ControllerPacket
from wawictrl_desktop.receiver import invalid_datagram_reason


class ReceiverDiagnosticsTests(unittest.TestCase):
    def test_invalid_datagram_reason_is_specific(self):
        self.assertEqual("too_short", invalid_datagram_reason(b"3D"))
        self.assertEqual("bad_magic", invalid_datagram_reason(b"NOPE!"))
        self.assertEqual("unsupported_version_3", invalid_datagram_reason(b"3DCP\x03"))
        self.assertEqual("wrong_size_v5", invalid_datagram_reason(b"3DCP\x05" + bytes(31)))

    def test_receiver_restart_clears_previous_interval_window(self):
        diagnostics = Diagnostics()
        now = time.monotonic()
        packet = ControllerPacket(
            sequence=1, buttons=0, circle_x=0, circle_y=0,
            touching=False, touch_x=0, touch_y=0,
        )
        diagnostics.receiver_started(4950)
        diagnostics.accepted_packet(packet, now, gap=0, session_reset=True)
        diagnostics.accepted_packet(
            ControllerPacket(
                sequence=2, buttons=0, circle_x=0, circle_y=0,
                touching=False, touch_x=0, touch_y=0,
            ),
            now + 0.02, gap=0,
        )
        self.assertAlmostEqual(20.0, diagnostics.snapshot()["average_interval_ms"], places=6)

        diagnostics.receiver_started(4950)
        snapshot = diagnostics.snapshot()
        self.assertEqual(0.0, snapshot["average_interval_ms"])
        self.assertEqual(0.0, snapshot["jitter_ms"])
        self.assertIsNone(snapshot["last_controller_packet"])
        self.assertEqual(0, snapshot["interval_sample_count"])

    def test_motion_receive_and_output_diagnostics(self):
        diagnostics = Diagnostics()
        diagnostics.receiver_started(4950)
        packet = MotionPacket(
            sequence=17,
            flags=(
                MOTION_FLAG_ACCEL_ENABLED
                | MOTION_FLAG_GYRO_ENABLED
                | MOTION_FLAG_ACCEL_CALIBRATED
                | MOTION_FLAG_GYRO_CALIBRATED
            ),
            accel_raw_per_g=16384,
            gyro_raw_per_dps_x1000=14375,
            samples=(
                MotionSample(1000, MOTION_SENSOR_ACCEL, 10, -20, 16380),
                MotionSample(2000, MOTION_SENSOR_GYRO, 100, -200, 300),
            ),
        )

        diagnostics.motion_packet_received(packet)
        diagnostics.motion_output(2, "Backend DS4 recibió 2/2 muestras")
        snapshot = diagnostics.snapshot()

        self.assertEqual(1, snapshot["motion_packets"])
        self.assertEqual(2, snapshot["motion_samples"])
        self.assertEqual(17, snapshot["motion_sequence"])
        self.assertTrue(snapshot["motion_accel_enabled"])
        self.assertTrue(snapshot["motion_gyro_enabled"])
        self.assertTrue(snapshot["motion_accel_calibrated"])
        self.assertTrue(snapshot["motion_gyro_calibrated"])
        self.assertEqual((10, -20, 16380), (
            snapshot["motion_latest_accel"].x,
            snapshot["motion_latest_accel"].y,
            snapshot["motion_latest_accel"].z,
        ))
        self.assertEqual((100, -200, 300), (
            snapshot["motion_latest_gyro"].x,
            snapshot["motion_latest_gyro"].y,
            snapshot["motion_latest_gyro"].z,
        ))
        self.assertEqual(2, snapshot["motion_output_samples"])
        self.assertEqual(0, snapshot["motion_output_errors"])
        self.assertIn("Motion datagrams received: 1", diagnostics.report())
        self.assertIn("Motion output status: Backend DS4 recibió 2/2 muestras", diagnostics.report())

    def test_report_contains_runtime_network_and_last_controller_state(self):
        diagnostics = Diagnostics()
        start = time.monotonic()
        diagnostics.started_at = start - 2.0
        diagnostics.receiver_started(4950, "192.168.1.24")
        diagnostics.receiver_listening()
        packet = ControllerPacket(
            sequence=65_534,
            buttons=(1 << 0) | (1 << 14),
            circle_x=-12,
            circle_y=34,
            touching=True,
            touch_x=200,
            touch_y=100,
            protocol_version=5,
            right_stick_x=-31,
            right_stick_y=42,
            left_trigger=123,
            right_trigger=222,
            new3ds_inputs_enabled=True,
            new3ds_cstick_x=-31,
            new3ds_cstick_y=42,
            new3ds_zl_pressed=True,
            physical_enabled=True,
            touchscreen_enabled=True,
            touchpad_contact=True,
            mouse_dx=-4,
            mouse_dy=5,
            mouse_left_click=True,
        )
        diagnostics.datagram_received()
        diagnostics.accepted_packet(packet, start, gap=0, session_reset=True)
        diagnostics.ack_sent()
        diagnostics.datagram_received()
        diagnostics.accepted_packet(packet.__class__(**{
            **{name: getattr(packet, name) for name in packet.__dataclass_fields__},
            "sequence": 1,
        }), start + 0.02, gap=2)
        diagnostics.ack_sent()
        diagnostics.datagram_received()
        diagnostics.stale_packet(1)
        diagnostics.datagram_received()
        diagnostics.stale_packet(0)
        diagnostics.datagram_received()
        diagnostics.invalid_packet("wrong_size_v5")
        diagnostics.ack_error("test ACK failure")

        snapshot = diagnostics.snapshot()
        self.assertEqual(5, snapshot["received_datagrams"])
        self.assertEqual(2, snapshot["valid_packets"])
        self.assertEqual(1, snapshot["invalid_packets"])
        self.assertEqual(1, snapshot["duplicate_sequences"])
        self.assertEqual(1, snapshot["out_of_order_sequences"])
        self.assertEqual(2, snapshot["stale_packets"])
        self.assertEqual(2, snapshot["lost_packets"])
        self.assertAlmostEqual(50.0, snapshot["loss_percent"])

        report = diagnostics.report()
        self.assertIn("Python runtime:", report)
        self.assertIn("Machine architecture:", report)
        self.assertIn("UDP bind scope: specific local IPv4 interface (address redacted)", report)
        self.assertNotIn("192.168.1.24", report)
        self.assertIn("UDP datagrams received: 5", report)
        self.assertIn("ACK packets sent: 2", report)
        self.assertIn("ACK send errors: 1", report)
        self.assertIn("Invalid packet reasons: wrong_size_v5=1", report)
        self.assertIn("Estimated missing sequence numbers: 2 (50.0%)", report)
        self.assertIn("Pressed controls: A,M1", report)
        self.assertIn("New 3DS C-stick: (-31, 42)", report)
        self.assertIn("New 3DS ZL/ZR: (True, False)", report)
        self.assertIn("Touchpad contact: True", report)
        self.assertNotIn("192.0.2.10", report)


if __name__ == "__main__":
    unittest.main()
