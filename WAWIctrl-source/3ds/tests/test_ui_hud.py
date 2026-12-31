import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = (ROOT / "source" / "main.c").read_text(encoding="utf-8")


class HudUiTests(unittest.TestCase):
    def test_hud_is_default_and_persisted(self):
        self.assertIn("static bool newHudEnabled = true;", MAIN)
        self.assertIn("static void load_ui_preferences(void)", MAIN)
        self.assertIn("static bool save_ui_preferences(void)", MAIN)
        self.assertIn('UI_PREFERENCES_CONFIG_FILE CONFIG_DIR "/ui_preferences.txt"', MAIN)

    def test_classic_renderer_remains_available(self):
        self.assertIn("if (!newHudEnabled)", MAIN)
        self.assertIn("draw_status_hud(targetIp, targetPort", MAIN)
        self.assertIn("static void draw_status(const char *targetIp", MAIN)

    def test_audio_is_optional_and_globally_toggleable(self):
        for sound in (
            "UI_SOUND_SUCCESS", "UI_SOUND_DISCONNECT", "UI_SOUND_SEARCH",
            "UI_SOUND_CLICK", "UI_SOUND_BACK", "UI_SOUND_GAMEPAD", "UI_SOUND_CLOSE",
        ):
            self.assertIn(sound, MAIN)
        self.assertIn("if (!soundEnabled) return;", MAIN)
        self.assertIn('CONFIG_DIR "/sounds/%s"', MAIN)
        self.assertIn("static bool ui_sound_load_custom(UiSoundId sound)", MAIN)
        for filename in (
            "connection_success.wav", "disconnect.wav", "search_receivers.wav",
            "click.wav", "back.wav", "gamepad_button.wav", "close.wav",
        ):
            self.assertIn(filename, MAIN)
        self.assertIn("TOUCH_ROW_UI_SOUNDS", MAIN)
        self.assertIn("toggle_sound_setting(statusMessage)", MAIN)

    def test_settings_keep_touch_targets_for_tutorial_and_input_sources(self):
        self.assertIn("touch_in_rows(touchY, TOUCH_ROW_TUTORIAL, 4)", MAIN)
        self.assertIn('UI_TEXT("FUENTES ENTRADA", "INPUT SOURCES")', MAIN)
        self.assertIn("touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, true)", MAIN)


if __name__ == "__main__":
    unittest.main()
