import socket
import threading
import time
import unittest
from wawictrl_desktop.diagnostics import Diagnostics
from wawictrl_desktop.receiver import UdpReceiver


def make_packet(sequence=1):
    return (
        b"3DCP" + bytes((2, 0)) + sequence.to_bytes(2, "big") + bytes(4)
        + (0).to_bytes(2, "big", signed=True) * 2 + bytes(4)
        + (0).to_bytes(2, "big", signed=True) * 2 + bytes((0, 0))
    )


class ReceiverAckIntegrationTests(unittest.TestCase):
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
