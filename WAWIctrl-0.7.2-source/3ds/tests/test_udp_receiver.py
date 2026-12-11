import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import udp_receiver


class UdpReceiverTests(unittest.TestCase):
    def test_decodes_valid_3dcp_packet(self):
        packet = udp_receiver.PACKET.pack(
            b"3DCP", 1, 1, 0x1234, 0x0000000F, -156, 156, 400, 240
        )
        self.assertEqual(
            (0x1234, ["A", "B", "X", "Y"], -156, 156, True, 400, 240),
            udp_receiver.decode(packet),
        )

    def test_rejects_wrong_size_magic_and_version(self):
        valid = udp_receiver.PACKET.pack(b"3DCP", 1, 0, 1, 0, 0, 0, 0, 0)
        self.assertIsNone(udp_receiver.decode(valid[:-1]))
        self.assertIsNone(udp_receiver.decode(b"BAD!" + valid[4:]))
        self.assertIsNone(udp_receiver.decode(valid[:4] + b"\x02" + valid[5:]))

    def test_encodes_ack_with_wrapping_sequence(self):
        self.assertEqual(
            b"3DCA\x01\x00\x12\x34",
            udp_receiver.encode_ack(0x1234),
        )
        self.assertEqual(
            b"3DCA\x01\x00\x00\x01",
            udp_receiver.encode_ack(0x10001),
        )


if __name__ == "__main__":
    unittest.main()
