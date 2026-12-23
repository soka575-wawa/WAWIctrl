import unittest

from wawictrl_desktop.protocol import (
    ACK_MAGIC,
    ControllerPacket,
    SequenceTracker,
    decode_packet,
    encode_ack,
)


def make_v1(sequence=1, buttons=0, x=0, y=0):
    return (
        b"3DCP" + bytes([1, 0])
        + sequence.to_bytes(2, "big")
        + buttons.to_bytes(4, "big")
        + x.to_bytes(2, "big", signed=True)
        + y.to_bytes(2, "big", signed=True)
        + (0).to_bytes(2, "big")
        + (0).to_bytes(2, "big")
    )


def make_v2(sequence=1, buttons=0, x=0, y=0, rx=0, ry=0, lt=0, rt=0, flags=0):
    return (
        b"3DCP" + bytes([2, flags])
        + sequence.to_bytes(2, "big")
        + buttons.to_bytes(4, "big")
        + x.to_bytes(2, "big", signed=True)
        + y.to_bytes(2, "big", signed=True)
        + (0).to_bytes(2, "big")
        + (0).to_bytes(2, "big")
        + rx.to_bytes(2, "big", signed=True)
        + ry.to_bytes(2, "big", signed=True)
        + bytes([lt, rt])
    )


def make_v3(sequence=7, *, source_flags=0x0F, touchpad_flags=0x07,
            dx=-120, dy=90, gyro=(100, -200, 300), accel=(-400, 500, -600)):
    base = make_v2(sequence=sequence, buttons=0x1234, x=12, y=-34,
                   rx=56, ry=-78, lt=99, rt=201, flags=0x1F)
    return (
        base[:4] + bytes([3]) + base[5:26] + bytes([source_flags, touchpad_flags])
        + dx.to_bytes(2, "big", signed=True)
        + dy.to_bytes(2, "big", signed=True)
        + b"".join(value.to_bytes(2, "big", signed=True) for value in (*gyro, *accel))
    )


class ProtocolTests(unittest.TestCase):
    def test_decodes_v1_and_keeps_new_controls_neutral(self):
        packet = decode_packet(make_v1(sequence=19, buttons=(1 << 0) | (1 << 11), x=-120, y=90))
        self.assertIsNotNone(packet)
        self.assertEqual(packet.protocol_version, 1)
        self.assertEqual(packet.sequence, 19)
        self.assertTrue(packet.pressed(0))
        self.assertTrue(packet.pressed(11))
        self.assertEqual(packet.right_stick_x, 0)
        self.assertEqual(packet.left_trigger, 0)

    def test_decodes_v2_extended_inputs_and_macro_bits(self):
        packet = decode_packet(make_v2(
            sequence=65535,
            buttons=(1 << 12) | (1 << 14) | (1 << 17) | (1 << 18),
            x=156, y=-156, rx=-77, ry=88, lt=204, rt=255,
            flags=(1 << 1) | (1 << 2) | (1 << 4),
        ))
        self.assertIsNotNone(packet)
        self.assertEqual(packet.protocol_version, 2)
        self.assertEqual(packet.right_stick_x, -77)
        self.assertEqual(packet.right_stick_y, 88)
        self.assertEqual(packet.left_trigger, 204)
        self.assertTrue(packet.left_trigger_digital)
        self.assertTrue(packet.right_trigger_digital)
        self.assertTrue(packet.right_trigger_pressed)
        self.assertTrue(packet.macro_pressed(0))
        self.assertTrue(packet.macro_pressed(3))
        self.assertTrue(packet.pressed(18))

    def test_decodes_v3_motion_touchpad_and_source_flags(self):
        packet = decode_packet(make_v3())
        self.assertIsNotNone(packet)
        self.assertEqual(packet.protocol_version, 3)
        self.assertTrue(packet.gyro_active)
        self.assertTrue(packet.accel_active)
        self.assertTrue(packet.physical_enabled)
        self.assertTrue(packet.touchscreen_enabled)
        self.assertTrue(packet.touchpad_contact)
        self.assertTrue(packet.mouse_left_click)
        self.assertTrue(packet.mouse_right_click)
        self.assertEqual((packet.mouse_dx, packet.mouse_dy), (-120, 90))
        self.assertEqual((packet.gyro_x, packet.gyro_y, packet.gyro_z), (100, -200, 300))
        self.assertEqual((packet.accel_x, packet.accel_y, packet.accel_z), (-400, 500, -600))

    def test_v3_can_disable_each_input_source_independently(self):
        packet = decode_packet(make_v3(source_flags=0))
        self.assertFalse(packet.gyro_active)
        self.assertFalse(packet.accel_active)
        self.assertFalse(packet.physical_enabled)
        self.assertFalse(packet.touchscreen_enabled)

    def test_rejects_bad_magic_version_and_size(self):
        self.assertIsNone(decode_packet(b"BAD!" + bytes(22)))
        self.assertIsNone(decode_packet(b"3DCP" + bytes([3]) + bytes(30)))
        self.assertIsNone(decode_packet(make_v1()[:-1]))
        self.assertIsNone(decode_packet(make_v2() + b"\x00"))

    def test_ack_matches_protocol_v1(self):
        ack = encode_ack(0xABCD)
        self.assertEqual(ack, ACK_MAGIC + bytes([1, 0, 0xAB, 0xCD]))

    def test_sequence_tracker_accepts_wrap_and_counts_gaps(self):
        tracker = SequenceTracker()
        self.assertEqual(tracker.accept(("192.168.1.2", 40000), 65534, 1.0), (True, 0, True))
        self.assertEqual(tracker.accept(("192.168.1.2", 40000), 65535, 1.016), (True, 0, False))
        self.assertEqual(tracker.accept(("192.168.1.2", 40000), 1, 1.048), (True, 1, False))
        self.assertEqual(tracker.accept(("192.168.1.2", 40000), 1, 1.064), (False, 0, False))

    def test_sequence_tracker_resets_on_sender_or_idle(self):
        tracker = SequenceTracker()
        tracker.accept(("192.168.1.2", 40000), 600, 1.0)
        self.assertEqual(tracker.accept(("192.168.1.3", 40000), 3, 1.1), (True, 0, True))
        self.assertEqual(tracker.accept(("192.168.1.3", 40000), 2, 3.1), (True, 0, True))


if __name__ == "__main__":
    unittest.main()
