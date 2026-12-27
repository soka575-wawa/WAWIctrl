import unittest

from wawictrl_desktop.motion import (
    MOTION_FLAG_ACCEL_CALIBRATED, MOTION_FLAG_ACCEL_ENABLED,
    MOTION_FLAG_GYRO_CALIBRATED, MOTION_FLAG_GYRO_ENABLED,
    MOTION_SENSOR_ACCEL, MOTION_SENSOR_GYRO,
    MotionControlEngine, MotionControlSettings, MotionPacket, MotionSample,
)


def packet(samples, sequence=1):
    return MotionPacket(
        sequence=sequence,
        flags=(MOTION_FLAG_ACCEL_ENABLED | MOTION_FLAG_ACCEL_CALIBRATED |
               MOTION_FLAG_GYRO_ENABLED | MOTION_FLAG_GYRO_CALIBRATED),
        accel_raw_per_g=1000,
        gyro_raw_per_dps_x1000=1000,
        samples=tuple(samples),
    )


class MotionControlEngineTests(unittest.TestCase):
    def test_gyro_maps_rate_to_right_stick(self):
        engine = MotionControlEngine()
        settings = MotionControlSettings(enabled=True, mode="gyroscope", x_axis=0, y_axis=1,
                                          deadzone=0, sensitivity=100)
        frame = engine.process(packet([
            MotionSample(100_000, MOTION_SENSOR_GYRO, 90, -45, 0),
        ]), settings)
        self.assertGreater(frame.stick_x, 0)
        self.assertLess(frame.stick_y, 0)

    def test_gyro_calibration_completes_after_requested_samples(self):
        engine = MotionControlEngine()
        engine.begin_gyro_calibration(8)
        samples = [MotionSample(10_000 * i, MOTION_SENSOR_GYRO, 3, -2, 1) for i in range(1, 9)]
        disabled = MotionControlSettings(enabled=False)
        frame = engine.process(packet(samples), disabled)
        self.assertEqual(frame.stick_x, 0)
        self.assertTrue(engine.consume_gyro_calibration_completed())
        self.assertFalse(engine.consume_gyro_calibration_completed())

    def test_tilt_first_sample_is_neutral_and_recenter_can_be_deferred(self):
        engine = MotionControlEngine()
        settings = MotionControlSettings(enabled=True, mode="tilt", deadzone=0)
        self.assertFalse(engine.recenter_tilt())
        frame = engine.process(packet([
            MotionSample(10_000, MOTION_SENSOR_ACCEL, 0, 0, 1000),
        ]), settings)
        self.assertEqual((frame.stick_x, frame.stick_y), (0, 0))
        self.assertTrue(engine.consume_tilt_recenter_completed())

    def test_direction_hysteresis_activates_and_releases(self):
        engine = MotionControlEngine()
        settings = MotionControlSettings(enabled=True, mode="gyroscope", x_axis=0, y_axis=1,
                                          deadzone=0, button_threshold=55)
        frame = engine.process(packet([MotionSample(100_000, MOTION_SENSOR_GYRO, 150, 0, 0)]), settings)
        self.assertIn("MOTION_RIGHT", frame.directions)
        frame = engine.process(packet([MotionSample(120_000, MOTION_SENSOR_GYRO, 30, 0, 0)], 2), settings)
        self.assertNotIn("MOTION_RIGHT", frame.directions)


    def test_disabling_horizontal_axis_suppresses_stick_dpad_and_mouse(self):
        engine = MotionControlEngine()
        settings = MotionControlSettings(
            enabled=True, mode="gyroscope", x_axis=0, y_axis=1,
            disable_x=True, deadzone=0, sensitivity=100, button_threshold=55,
        )
        frame = engine.process(packet([
            MotionSample(10_000, MOTION_SENSOR_GYRO, 150, 150, 0),
            MotionSample(20_000, MOTION_SENSOR_GYRO, 150, 150, 0),
        ]), settings)
        self.assertEqual(frame.stick_x, 0)
        self.assertEqual(frame.mouse_dx, 0)
        self.assertNotIn("MOTION_RIGHT", frame.directions)
        self.assertIn("MOTION_UP", frame.directions)
        self.assertGreater(frame.stick_y, 0)

    def test_disabling_vertical_axis_suppresses_stick_dpad_and_mouse(self):
        engine = MotionControlEngine()
        settings = MotionControlSettings(
            enabled=True, mode="gyroscope", x_axis=0, y_axis=1,
            disable_y=True, deadzone=0, sensitivity=100, button_threshold=55,
        )
        frame = engine.process(packet([
            MotionSample(10_000, MOTION_SENSOR_GYRO, 150, 150, 0),
            MotionSample(20_000, MOTION_SENSOR_GYRO, 150, 150, 0),
        ]), settings)
        self.assertEqual(frame.stick_y, 0)
        self.assertEqual(frame.mouse_dy, 0)
        self.assertNotIn("MOTION_UP", frame.directions)
        self.assertIn("MOTION_RIGHT", frame.directions)
        self.assertGreater(frame.stick_x, 0)

    def test_settings_mapping_clamps_and_validates_enums(self):
        settings = MotionControlSettings.from_mapping({
            "motion_enabled": True, "motion_mode": "bad", "motion_target_stick": "none",
            "motion_sensitivity": 900, "motion_deadzone": -5, "motion_x_axis": 99,
        })
        self.assertTrue(settings.enabled)
        self.assertEqual(settings.mode, "tilt")
        self.assertEqual(settings.target_stick, "right")
        self.assertEqual(settings.sensitivity, 400)
        self.assertEqual(settings.deadzone, 0)
        self.assertEqual(settings.x_axis, 2)


if __name__ == "__main__":
    unittest.main()
