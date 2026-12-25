import unittest

from wawictrl_desktop.motion import (
    MOTION_FLAG_ACCEL_ENABLED, MOTION_FLAG_ACCEL_CALIBRATED, MOTION_FLAG_GYRO_ENABLED, MOTION_FLAG_GYRO_CALIBRATED,
    MOTION_SENSOR_ACCEL, MOTION_SENSOR_GYRO, MotionPacket, MotionSample,
    decode_motion_packet, encode_motion_packet,
)
from wawictrl_desktop.protocol import (
    ACK_MAGIC,
    ControllerPacket,
    SequenceTracker,
    decode_packet,
    encode_ack,
    decode_discovery_request,
    encode_discovery_response,
    DISCOVERY_REQUEST_MAGIC,
    DISCOVERY_RESPONSE_MAGIC,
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


def make_v4(sequence=7, *, source_flags=0x1C, touchpad_flags=0x07,
            dx=-120, dy=90):
    base = make_v2(sequence=sequence, buttons=0x1234, x=12, y=-34,
                   rx=56, ry=-78, lt=99, rt=201, flags=0x1F)
    return (
        base[:4] + bytes([4]) + base[5:26] + bytes([source_flags, touchpad_flags])
        + dx.to_bytes(2, "big", signed=True)
        + dy.to_bytes(2, "big", signed=True)
    )


def make_v5(sequence=8, *, cstick_x=-31, cstick_y=42, new3ds_buttons=0x03, touchpad_flags=0x1F):
    base = make_v4(sequence=sequence, touchpad_flags=touchpad_flags)
    cstick_x_bytes = cstick_x.to_bytes(2, "big", signed=True)
    cstick_y_bytes = cstick_y.to_bytes(2, "big", signed=True)
    return (
        base[:4] + bytes([5]) + base[5:20]
        + cstick_x_bytes + cstick_y_bytes + base[24:32]
        + cstick_x_bytes + cstick_y_bytes + bytes([new3ds_buttons])
    )


class ProtocolTests(unittest.TestCase):
    def test_decodes_3dms_batch_and_preserves_sample_timestamps(self):
        packet = MotionPacket(
            sequence=0x1234,
            flags=MOTION_FLAG_ACCEL_ENABLED | MOTION_FLAG_ACCEL_CALIBRATED | MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED,
            accel_raw_per_g=512,
            gyro_raw_per_dps_x1000=14375,
            samples=(
                MotionSample(123456789, MOTION_SENSOR_ACCEL, 512, -256, 1024),
                MotionSample(123466690, MOTION_SENSOR_GYRO, 14375, -7187, 0),
            ),
        )
        encoded = encode_motion_packet(packet)
        decoded = decode_motion_packet(encoded)
        self.assertEqual(packet, decoded)
        self.assertEqual(44, len(encoded))
        uncalibrated = bytearray(encoded)
        uncalibrated[8:10] = (MOTION_FLAG_ACCEL_ENABLED | MOTION_FLAG_GYRO_ENABLED |
                               MOTION_FLAG_GYRO_CALIBRATED).to_bytes(2, "big")
        self.assertIsNone(decode_motion_packet(uncalibrated))

    def test_rejects_malformed_3dms_packets(self):
        packet = MotionPacket(
            sequence=1,
            flags=MOTION_FLAG_ACCEL_ENABLED | MOTION_FLAG_ACCEL_CALIBRATED,
            accel_raw_per_g=512,
            gyro_raw_per_dps_x1000=14375,
            samples=(MotionSample(1, MOTION_SENSOR_ACCEL, 1, 2, 3),),
        )
        encoded = encode_motion_packet(packet)
        self.assertIsNone(decode_motion_packet(encoded[:-1]))
        self.assertIsNone(decode_motion_packet(b"BAD!" + encoded[4:]))
        self.assertIsNone(decode_motion_packet(encoded[:4] + bytes((2,)) + encoded[5:]))
        bad_type = bytearray(encoded)
        bad_type[22] = 9
        self.assertIsNone(decode_motion_packet(bad_type))
        bad_flags = bytearray(encoded)
        bad_flags[9] = 0x10
        self.assertIsNone(decode_motion_packet(bad_flags))
        uncalibrated_accel = MotionPacket(
            sequence=2,
            flags=MOTION_FLAG_ACCEL_ENABLED,
            accel_raw_per_g=512,
            gyro_raw_per_dps_x1000=14375,
            samples=(MotionSample(2, MOTION_SENSOR_ACCEL, 512, 0, 0),),
        )
        with self.assertRaises(ValueError):
            encode_motion_packet(uncalibrated_accel)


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

    def test_decodes_v4_touchpad_and_new3ds_source_flag(self):
        packet = decode_packet(make_v4())
        self.assertIsNotNone(packet)
        self.assertEqual(packet.protocol_version, 4)
        self.assertTrue(packet.physical_enabled)
        self.assertTrue(packet.touchscreen_enabled)
        self.assertTrue(packet.new3ds_inputs_enabled)
        self.assertTrue(packet.touchpad_contact)
        self.assertTrue(packet.mouse_left_click)
        self.assertTrue(packet.mouse_right_click)
        self.assertFalse(packet.mouse_left_held)
        self.assertFalse(packet.mouse_right_held)
        self.assertEqual((packet.mouse_dx, packet.mouse_dy), (-120, 90))

    def test_decodes_v5_raw_new3ds_controls(self):
        packet = decode_packet(make_v5())
        self.assertIsNotNone(packet)
        self.assertEqual(5, packet.protocol_version)
        self.assertEqual((-31, 42), (packet.new3ds_cstick_x, packet.new3ds_cstick_y))
        self.assertEqual((-31, 42), (packet.right_stick_x, packet.right_stick_y))
        self.assertTrue(packet.new3ds_zl_pressed)
        self.assertTrue(packet.new3ds_zr_pressed)
        self.assertTrue(packet.mouse_left_held)
        self.assertTrue(packet.mouse_right_held)

    def test_v4_can_disable_input_sources(self):
        packet = decode_packet(make_v4(source_flags=0))
        self.assertFalse(packet.physical_enabled)
        self.assertFalse(packet.touchscreen_enabled)
        self.assertFalse(packet.new3ds_inputs_enabled)

    def test_rejects_bad_magic_version_and_size(self):
        self.assertIsNone(decode_packet(b"BAD!" + bytes(22)))
        self.assertIsNone(decode_packet(b"3DCP" + bytes([3]) + bytes(30)))
        self.assertIsNone(decode_packet(make_v1()[:-1]))
        self.assertIsNone(decode_packet(make_v2() + b"\x00"))

    def test_receiver_discovery_request_and_response(self):
        nonce = bytes.fromhex("0123456789abcdef")
        request = DISCOVERY_REQUEST_MAGIC + bytes((1, 0)) + nonce
        self.assertEqual(nonce, decode_discovery_request(request))
        self.assertIsNone(decode_discovery_request(request[:-1]))
        self.assertIsNone(decode_discovery_request(request[:4] + bytes((2, 0)) + nonce))

        response = encode_discovery_response(nonce, 4950, 3, "WAWIctrl Linux")
        self.assertEqual(48, len(response))
        self.assertEqual(DISCOVERY_RESPONSE_MAGIC, response[:4])
        self.assertEqual(bytes((1, 3)), response[4:6])
        self.assertEqual(4950, int.from_bytes(response[6:8], "big"))
        self.assertEqual(nonce, response[8:16])
        self.assertEqual("WAWIctrl Linux", response[16:48].split(bytes(1), 1)[0].decode("ascii"))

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
