import socket
import threading
import time
import unittest
from wawictrl_desktop.diagnostics import Diagnostics
from wawictrl_desktop.receiver import UdpReceiver
from wawictrl_desktop.motion import (
    MOTION_FLAG_GYRO_ENABLED, MOTION_FLAG_GYRO_CALIBRATED, MOTION_SENSOR_GYRO,
    MotionPacket, MotionSample, encode_motion_packet,
)


def make_packet(sequence=1):
    return (
        b"3DCP" + bytes((2, 0)) + sequence.to_bytes(2, "big") + bytes(4)
        + (0).to_bytes(2, "big", signed=True) * 2 + bytes(4)
        + (0).to_bytes(2, "big", signed=True) * 2 + bytes((0, 0))
    )


class ReceiverAckIntegrationTests(unittest.TestCase):
    def test_3dms_motion_is_delivered_without_controller_ack(self):
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
        probe.close()

        diagnostics = Diagnostics()
        received = threading.Event()
        motion_packets = []
        receiver = UdpReceiver(
            diagnostics,
            lambda _packet: self.fail("3DMS must not be routed as a 3DCP controller packet"),
            on_motion=lambda source, packet: (motion_packets.append((source, packet)), received.set()),
        )
        sender = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sender.settimeout(0.25)
        motion = MotionPacket(
            sequence=0x1234,
            flags=MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED,
            accel_raw_per_g=512,
            gyro_raw_per_dps_x1000=14375,
            samples=(MotionSample(123456789, MOTION_SENSOR_GYRO, 14375, -7187, 0),),
        )
        try:
            receiver.start(port, "127.0.0.1")
            deadline = time.monotonic() + 2
            while not diagnostics.snapshot()["listening"] and time.monotonic() < deadline:
                time.sleep(0.01)
            self.assertTrue(diagnostics.snapshot()["listening"])

            sender.sendto(encode_motion_packet(motion), ("127.0.0.1", port))
            self.assertTrue(received.wait(1))
            self.assertEqual(1, len(motion_packets))
            self.assertEqual("127.0.0.1", motion_packets[0][0])
            self.assertEqual(motion, motion_packets[0][1])

            with self.assertRaises(socket.timeout):
                sender.recvfrom(64)
            snapshot = diagnostics.snapshot()
            self.assertEqual(0, snapshot["ack_sent_packets"])
            self.assertEqual(0, snapshot["ack_errors"])
            self.assertEqual(0, snapshot["valid_packets"])
        finally:
            sender.close()
            receiver.stop()

    def test_ack_returns_from_selected_ip_and_receiver_port(self):
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
        probe.close()
        diagnostics = Diagnostics()
        received = threading.Event()
        receiver = UdpReceiver(diagnostics, lambda _packet: received.set())
        sender = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sender.settimeout(2.0)
        try:
            receiver.start(port, "127.0.0.1")
            deadline = time.monotonic() + 2
            while not diagnostics.snapshot()["listening"] and time.monotonic() < deadline:
                time.sleep(0.01)
            self.assertTrue(diagnostics.snapshot()["listening"])
            sender.sendto(make_packet(0x1234), ("127.0.0.1", port))
            ack, source = sender.recvfrom(64)
            self.assertEqual(b"3DCA\x01\x00\x12\x34", ack)
            self.assertEqual(("127.0.0.1", port), source)
            self.assertTrue(received.wait(1))
            self.assertEqual(1, diagnostics.snapshot()["ack_sent_packets"])
            self.assertEqual(0, diagnostics.snapshot()["ack_errors"])
        finally:
            sender.close()
            receiver.stop()


if __name__ == "__main__":
    unittest.main()
