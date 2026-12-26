import socket
import sys
import threading
import unittest

from wawictrl_desktop.diagnostics import Diagnostics
from wawictrl_desktop.receiver import UdpReceiver


class ReceiverDiscoveryIntegrationTests(unittest.TestCase):
    def test_receiver_answers_unicast_probe_on_specific_interface(self):
        reservation = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        reservation.bind(("127.0.0.1", 0))
        port = reservation.getsockname()[1]
        reservation.close()

        listening = threading.Event()
        receiver = UdpReceiver(
            Diagnostics(),
            lambda _packet: None,
            lambda status: listening.set() if status.startswith("ESCUCHANDO EN") else None,
        )
        receiver.start(port, "127.0.0.1")

        try:
            self.assertTrue(listening.wait(2.0), "desktop UDP receiver did not bind")
            nonce = bytes.fromhex("0123456789abcdef")
            request = b"3DCD" + bytes((1, 0)) + nonce

            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as probe:
                probe.settimeout(2.0)
                probe.sendto(request, ("127.0.0.1", port))
                response, source = probe.recvfrom(64)

            self.assertEqual(48, len(response))
            self.assertEqual(b"3DCR", response[:4])
            self.assertEqual((1, 2 if sys.platform == "win32" else 3), tuple(response[4:6]))
            self.assertEqual(port, int.from_bytes(response[6:8], "big"))
            self.assertEqual(nonce, response[8:16])
            self.assertEqual(port, source[1])
        finally:
            receiver.stop()


if __name__ == "__main__":
    unittest.main()
