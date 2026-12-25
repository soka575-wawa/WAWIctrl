import sys
import unittest
import socket
import threading
import struct
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import udp_receiver


class UdpReceiverTests(unittest.TestCase):
    def test_v5_packet_struct_is_exactly_37_bytes(self):
        self.assertEqual(37, udp_receiver.PACKET_V5.size)

    def test_v4_packet_struct_is_exactly_32_bytes(self):
        self.assertEqual(32, udp_receiver.PACKET_V4.size)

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
        self.assertFalse(decoded.mouse_left_held)
        self.assertFalse(decoded.mouse_right_held)
        self.assertEqual((-11, 22), (decoded.mouse_dx, decoded.mouse_dy))

    def test_decodes_v5_raw_new3ds_inputs(self):
        base = udp_receiver.PACKET_V4.pack(
            b"3DCP", 4, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x1C, 0x18, 0, 0
        )
        packet = base[:4] + bytes((5,)) + base[5:] + struct.pack(">hhB", -31, 42, 3)
        decoded = udp_receiver.decode(packet)
        self.assertIsNotNone(decoded)
        self.assertEqual(5, decoded.protocol_version)
        self.assertTrue(decoded.new3ds_inputs_enabled)
        self.assertEqual((-31, 42), (decoded.new3ds_cstick_x, decoded.new3ds_cstick_y))
        self.assertTrue(decoded.new3ds_zl_pressed)
        self.assertTrue(decoded.new3ds_zr_pressed)
        self.assertTrue(decoded.mouse_left_held)
        self.assertTrue(decoded.mouse_right_held)

    def test_rejects_v4_wrong_size_and_version(self):
        base = udp_receiver.PACKET_V2.pack(b"3DCP", 2, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        packet = base[:4] + bytes((4,)) + base[5:26] + bytes((0x1C, 0)) + bytes(4)
        self.assertEqual(32, len(packet))
        self.assertIsNone(udp_receiver.decode(packet[:-1]))
        self.assertIsNone(udp_receiver.decode(packet[:4] + bytes((3,)) + packet[5:]))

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

    def test_discovery_request_receives_matching_response(self):
        nonce = bytes.fromhex("0123456789abcdef")
        request = udp_receiver.DISCOVERY_REQUEST.pack(b"3DCD", 1, 0, nonce)
        response = udp_receiver.encode_discovery_response(request, 4950)
        self.assertEqual(48, len(response))
        magic, version, platform_id, port, response_nonce, name = struct.unpack(">4sBBH8s32s", response)
        self.assertEqual(b"3DCR", magic)
        self.assertEqual(1, version)
        self.assertEqual(3, platform_id)
        self.assertEqual(4950, port)
        self.assertEqual(nonce, response_nonce)
        self.assertEqual(b"WAWIctrl Python diagnostic", name.split(bytes(1), 1)[0])
        self.assertIsNone(udp_receiver.encode_discovery_response(request[:-1], 4950))
        self.assertIsNone(udp_receiver.encode_discovery_response(
            udp_receiver.DISCOVERY_REQUEST.pack(b"3DCD", 2, 0, nonce), 4950
        ))

    def test_encodes_ack_with_wrapping_sequence(self):
        self.assertEqual(
            b"3DCA\x01\x00\x12\x34",
            udp_receiver.encode_ack(0x1234),
        )
        self.assertEqual(
            b"3DCA\x01\x00\x00\x01",
            udp_receiver.encode_ack(0x10001),
        )


    def test_invalid_datagram_reason_identifies_header_and_size_errors(self):
        self.assertEqual("too_short", udp_receiver.invalid_datagram_reason(b"3D"))
        self.assertEqual("bad_magic", udp_receiver.invalid_datagram_reason(b"BAD!!"))
        self.assertEqual("unsupported_version_3", udp_receiver.invalid_datagram_reason(b"3DCP\x03"))
        valid_v5 = udp_receiver.PACKET_V5.pack(
            b"3DCP", 5, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
        )
        self.assertEqual("wrong_size_v5", udp_receiver.invalid_datagram_reason(valid_v5[:-1]))

    def test_diagnostics_tracks_ack_loss_wrap_stale_state_and_v5_inputs(self):
        diagnostics = udp_receiver.ReceiverDiagnostics(4950, "192.0.2.11")
        start = time.monotonic()
        diagnostics.started_at = start - 2.0
        diagnostics.record_socket_listening()
        sender = ("192.0.2.10", 40000)
        packet = udp_receiver.DecodedPacket(
            5, 0xFFFE, ["A", "ZL"], -100, 50, True, 120, 220,
            -31, 42, 200, 255, False, True, False, True,
            True, True, True, True, -4, 5, True, False,
            -31, 42, True, False,
        )
        diagnostics.record_datagram(start)
        diagnostics.record_packet(packet, start, sender)
        diagnostics.record_ack_success()
        diagnostics.record_datagram(start + 0.02)
        diagnostics.record_packet(packet._replace(sequence=1), start + 0.02, sender)
        diagnostics.record_ack_success()
        diagnostics.record_datagram(start + 0.03)
        diagnostics.record_packet(packet._replace(sequence=1), start + 0.03, sender)
        diagnostics.record_datagram(start + 0.04)
        diagnostics.record_packet(packet._replace(sequence=0), start + 0.04, sender)
        diagnostics.record_datagram(start + 0.05)
        diagnostics.record_invalid_packet("wrong_size_v5")
        diagnostics.record_ack_error("test send failure")

        report = diagnostics.report(now=start + 0.06)
        self.assertIn("Datagrams received: 5", report)
        self.assertIn("Valid 3DCP packets: 2", report)
        self.assertIn("Invalid datagrams: 1", report)
        self.assertIn("Stale packets (duplicate/out-of-order): 2", report)
        self.assertIn("wrong_size_v5=1", report)
        self.assertIn("ACK packets sent: 2", report)
        self.assertIn("ACK send errors: 1", report)
        self.assertIn("Duplicate sequences: 1", report)
        self.assertIn("Out-of-order sequences: 1", report)
        self.assertIn("Estimated missing sequence numbers: 2 (50.0%)", report)
        self.assertIn("Protocol version: 5", report)
        self.assertIn("Protocol versions: v1=0, v2=0, v4=0, v5=2", report)
        self.assertIn("New 3DS C-stick: -31,42", report)
        self.assertIn("New 3DS ZL/ZR: True/False", report)
        self.assertIn("Touchpad: contact=True", report)
        self.assertIn("Connected (valid packet within 1.8s): True", report)
        self.assertNotIn("192.0.2.10", report)
        self.assertNotIn("40000", report)
        self.assertIn("UDP bind scope: specific local IPv4 interface (address redacted)", report)
        self.assertNotIn("192.0.2.11", report)
        self.assertIn("RTT: unavailable", report)

    def test_diagnostic_receiver_replies_to_unicast_probe(self):
        receiver = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        receiver.bind(("127.0.0.1", 0))
        port = receiver.getsockname()[1]
        receiver.settimeout(2.0)
        ready = threading.Event()
        stop = threading.Event()

        def serve_once():
            ready.set()
            try:
                data, address = receiver.recvfrom(64)
                self.assertTrue(udp_receiver.reply_to_discovery(receiver, data, address, port))
            finally:
                stop.set()

        worker = threading.Thread(target=serve_once, daemon=True)
        worker.start()
        try:
            self.assertTrue(ready.wait(1.0))
            nonce = bytes.fromhex("0123456789abcdef")
            request = udp_receiver.DISCOVERY_REQUEST.pack(b"3DCD", 1, 0, nonce)
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sender:
                sender.settimeout(2.0)
                sender.sendto(request, ("127.0.0.1", port))
                response, source = sender.recvfrom(64)

            self.assertEqual(48, len(response))
            self.assertEqual(b"3DCR", response[:4])
            self.assertEqual(3, response[5])
            self.assertEqual(port, int.from_bytes(response[6:8], "big"))
            self.assertEqual(nonce, response[8:16])
            self.assertEqual(port, source[1])
            self.assertTrue(stop.wait(1.0))
            worker.join(timeout=1.0)
            self.assertFalse(worker.is_alive())
        finally:
            receiver.close()


if __name__ == "__main__":
    unittest.main()
