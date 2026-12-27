import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from wawictrl_desktop.motion import MotionControlSettings
from wawictrl_desktop.settings import DEFAULT_KEY_MAP, DEFAULT_MACRO_MAP, SettingsStore, defaults


class SettingsStoreTests(unittest.TestCase):
    def _store_in(self, directory: str) -> SettingsStore:
        with patch("wawictrl_desktop.settings.config_directory", return_value=Path(directory)):
            return SettingsStore()

    def test_motion_defaults_to_gravity_referenced_tilt(self):
        self.assertEqual(defaults()["motion_mode"], "tilt")
        self.assertEqual(MotionControlSettings().mode, "tilt")
        self.assertEqual(MotionControlSettings.from_mapping({}).mode, "tilt")
        self.assertEqual(
            MotionControlSettings.from_mapping({"motion_mode": "invalid"}).mode,
            "tilt",
        )

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text(json.dumps({"motion_mode": "invalid"}), encoding="utf-8")
            store = self._store_in(directory)
            self.assertEqual(store.data["motion_mode"], "tilt")

    def test_axis_inversion_settings_default_false_and_persist(self):
        with tempfile.TemporaryDirectory() as directory:
            store = self._store_in(directory)
            for key in ("invert_stick_x", "invert_stick_y", "invert_dpad_x", "invert_dpad_y"):
                self.assertFalse(store.data[key])
            store.data["invert_stick_x"] = True
            store.data["invert_dpad_y"] = True
            store.save()
            reloaded = self._store_in(directory)
            self.assertTrue(reloaded.data["invert_stick_x"])
            self.assertTrue(reloaded.data["invert_dpad_y"])
            self.assertFalse(reloaded.data["invert_stick_y"])
            self.assertFalse(reloaded.data["invert_dpad_x"])

    def test_motion_axis_disable_settings_default_false_and_persist(self):
        with tempfile.TemporaryDirectory() as directory:
            store = self._store_in(directory)
            self.assertFalse(store.data["motion_disable_x"])
            self.assertFalse(store.data["motion_disable_y"])
            store.data["motion_disable_x"] = True
            store.data["motion_disable_y"] = True
            store.save()
            reloaded = self._store_in(directory)
            self.assertTrue(reloaded.data["motion_disable_x"])
            self.assertTrue(reloaded.data["motion_disable_y"])

    def test_controller_type_is_persisted_and_invalid_values_fall_back(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text(json.dumps({"gamepad_type": "xbox360"}), encoding="utf-8")
            store = self._store_in(directory)
            self.assertEqual(store.data["gamepad_type"], "xbox360")
            store.save()
            path.write_text(json.dumps({"gamepad_type": "switch_pro"}), encoding="utf-8")
            reloaded = self._store_in(directory)
            self.assertEqual(reloaded.data["gamepad_type"], "playstation")

    def test_non_object_json_recovers_to_defaults(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text("[]", encoding="utf-8")
            store = self._store_in(directory)
            self.assertEqual(store.data, defaults())

    def test_non_object_profiles_field_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text(json.dumps({"profiles": []}), encoding="utf-8")
            store = self._store_in(directory)
            self.assertEqual(store.data["profiles"], {"1": None, "2": None, "3": None})

    def test_malformed_maps_and_profiles_are_ignored_safely(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text(json.dumps({
                "keyboard_mapping": None,
                "macro_mapping": ["invalid"],
                "profiles": {
                    "1": "not a profile",
                    "2": {
                        "keyboard_mapping": None,
                        "macro_mapping": [],
                        "deadzone": "bad",
                        "sensitivity": None,
                    },
                    "unknown": {"keyboard_mapping": {"A": "X"}},
                },
            }), encoding="utf-8")
            store = self._store_in(directory)

            self.assertEqual(store.data["keyboard_mapping"], DEFAULT_KEY_MAP)
            self.assertEqual(store.data["macro_mapping"], DEFAULT_MACRO_MAP)
            self.assertIsNone(store.data["profiles"]["1"])
            self.assertFalse(store.load_profile(1))
            self.assertTrue(store.load_profile(2))
            self.assertEqual(store.data["keyboard_mapping"], DEFAULT_KEY_MAP)
            self.assertEqual(store.data["macro_mapping"], DEFAULT_MACRO_MAP)
            self.assertEqual(store.data["deadzone"], 8)
            self.assertEqual(store.data["sensitivity"], 100)
            self.assertEqual(store.data["right_deadzone"], 8)
            self.assertEqual(store.data["right_sensitivity"], 100)

    def test_profiles_persist_independent_right_stick_tuning(self):
        with tempfile.TemporaryDirectory() as directory:
            store = self._store_in(directory)
            store.data["deadzone"] = 4
            store.data["sensitivity"] = 115
            store.data["right_deadzone"] = 22
            store.data["right_sensitivity"] = 145
            store.save_profile(1)
            store.data["right_deadzone"] = 0
            store.data["right_sensitivity"] = 50
            self.assertTrue(store.load_profile(1))
            self.assertEqual(store.data["deadzone"], 4)
            self.assertEqual(store.data["sensitivity"], 115)
            self.assertEqual(store.data["right_deadzone"], 22)
            self.assertEqual(store.data["right_sensitivity"], 145)

    def test_touchpad_sensitivity_supports_400_percent_and_clamps_above(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "settings.json"
            path.write_text(json.dumps({"touchpad_sensitivity": 450}), encoding="utf-8")
            store = self._store_in(directory)
            self.assertEqual(store.data["touchpad_sensitivity"], 400)
            store.save()
            reloaded = self._store_in(directory)
            self.assertEqual(reloaded.data["touchpad_sensitivity"], 400)

    def test_reset_persists_defaults_and_clears_profiles(self):
        with tempfile.TemporaryDirectory() as directory:
            store = self._store_in(directory)
            store.data["theme"] = "Rosa"
            store.data["keyboard_mapping"]["A"] = "Q"
            store.save_profile(1)

            reset = store.reset()
            self.assertEqual(reset, defaults())
            reloaded = self._store_in(directory)
            self.assertEqual(reloaded.data, defaults())


if __name__ == "__main__":
    unittest.main()
