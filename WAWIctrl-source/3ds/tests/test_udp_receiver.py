import sys
import unittest
import struct
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import udp_receiver


class UdpReceiverTests(unittest.TestCase):
    def test_v4_packet_struct_is_32_bytes_and_legacy_v3_is_44_bytes(self):
        self.assertEqual(32, udp_receiver.PACKET_V4.size)
        self.assertEqual(44, udp_receiver.PACKET_V3_LEGACY_SIZE)

    def test_decodes_valid_legacy_v1_packet(self):
        packet = udp_receiver.PACKET_V1.pack(
            b"3DCP", 1, 1, 0x1234, 0x0000000F, -156, 156, 400, 240
        )
        decoded = udp_receiver.decode(packet)
        self.assertIsNotNone(decoded)
        self.assertEqual(1, decoded.protocol_version)
        self.assertEqual(
            (0x1234, ["A", "B", "X", "Y"], -156, 156, True, 400, 240),
            (
                decoded.sequence,
                decoded.pressed,
                decoded.circle_x,
                decoded.circle_y,
                decoded.touch_active,
                decoded.touch_x,
                decoded.touch_y,
            ),
        )
        self.assertEqual((0, 0, 0, 0), (
            decoded.right_stick_x,
            decoded.right_stick_y,
            decoded.left_trigger,
            decoded.right_trigger,
        ))

    def test_decodes_current_v2_packet_and_trigger_flags(self):
        flags = (1 << 0) | (1 << 1) | (1 << 2) | (1 << 3)
        packet = udp_receiver.PACKET_V2.pack(
            b"3DCP", 2, flags, 0xBEEF, 0x0000300F,
            -156, 156, 320, 239, -120, 120, 255, 128,
        )
        decoded = udp_receiver.decode(packet)
        self.assertIsNotNone(decoded)
        self.assertEqual(2, decoded.protocol_version)
        self.assertEqual(0xBEEF, decoded.sequence)
        self.assertEqual(["A", "B", "X", "Y", "L3", "R3"], decoded.pressed)
        self.assertEqual((-156, 156, 320, 239), (
            decoded.circle_x, decoded.circle_y, decoded.touch_x, decoded.touch_y
        ))
        self.assertTrue(decoded.touch_active)
        self.assertEqual((-120, 120, 255, 128), (
            decoded.right_stick_x,
            decoded.right_stick_y,
            decoded.left_trigger,
            decoded.right_trigger,
        ))
        self.assertTrue(decoded.left_trigger_digital)
        self.assertTrue(decoded.right_trigger_digital)
        self.assertTrue(decoded.left_trigger_pressed)
        self.assertFalse(decoded.right_trigger_pressed)

    def test_decodes_v4_touchpad_and_new3ds_source_flags(self):
        base = udp_receiver.PACKET_V2.pack(
            b"3DCP", 2, 0x1F, 5, 0x1234, -20, 35, 100, 200, -50, 60, 123, 234
        )
        packet = (
            base[:4] + bytes((4,)) + base[5:26] + bytes((0x1C, 0x07))
            + struct.pack(">hh", -11, 22)
        )
        decoded = udp_receiver.decode(packet)
        self.assertIsNotNone(decoded)
        self.assertEqual(4, decoded.protocol_version)
        self.assertTrue(decoded.new3ds_inputs_enabled)
        self.assertTrue(decoded.physical_enabled)
        self.assertTrue(decoded.touchscreen_enabled)
        self.assertTrue(decoded.touchpad_contact)
        self.assertTrue(decoded.mouse_left_click)
        self.assertTrue(decoded.mouse_right_click)
        self.assertEqual((-11, 22), (decoded.mouse_dx, decoded.mouse_dy))

    def test_legacy_v3_packet_is_accepted_and_obsolete_tail_ignored(self):
        base = udp_receiver.PACKET_V2.pack(
            b"3DCP", 2, 0x1F, 5, 0x1234, -20, 35, 100, 200, -50, 60, 123, 234
        )
        packet = (
            base[:4] + bytes((3,)) + base[5:26] + bytes((0x0F, 0x07))
            + struct.pack(">hh", -11, 22) + bytes(12)
        )
        decoded = udp_receiver.decode(packet)
        self.assertIsNotNone(decoded)
        self.assertEqual(3, decoded.protocol_version)
        self.assertFalse(decoded.new3ds_inputs_enabled)
        self.assertEqual((-11, 22), (decoded.mouse_dx, decoded.mouse_dy))

    def test_rejects_v3_wrong_size_and_version(self):
        base = udp_receiver.PACKET_V2.pack(b"3DCP", 2, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        packet = base[:4] + bytes((3,)) + base[5:26] + bytes((0x0C, 0)) + bytes(16)
        self.assertEqual(44, len(packet))
        self.assertIsNone(udp_receiver.decode(packet[:-1]))
        self.assertIsNone(udp_receiver.decode(packet[:4] + bytes((4,)) + packet[5:]))

    def test_rejects_wrong_size_magic_and_version(self):
        v1 = udp_receiver.PACKET_V1.pack(b"3DCP", 1, 0, 1, 0, 0, 0, 0, 0)
        v2 = udp_receiver.PACKET_V2.pack(
            b"3DCP", 2, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0
        )
        self.assertIsNone(udp_receiver.decode(v1[:-1]))
        self.assertIsNone(udp_receiver.decode(v2[:-1]))
        self.assertIsNone(udp_receiver.decode(b"BAD!" + v1[4:]))
        self.assertIsNone(udp_receiver.decode(b"BAD!" + v2[4:]))
        self.assertIsNone(udp_receiver.decode(v1[:4] + b"\x02" + v1[5:]))
        self.assertIsNone(udp_receiver.decode(v2[:4] + b"\x01" + v2[5:]))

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
