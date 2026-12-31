import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = (ROOT / "source" / "main.c").read_text(encoding="utf-8")


def function_body(name):
    marker = f"static void {name}("
    start = MAIN.index(marker)
    opening = MAIN.index("{", start)
    depth = 0
    for offset in range(opening, len(MAIN)):
        if MAIN[offset] == "{":
            depth += 1
        elif MAIN[offset] == "}":
            depth -= 1
            if depth == 0:
                return MAIN[start:offset + 1]
    raise AssertionError(f"Unclosed C function: {name}")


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

    def test_status_hud_is_retained_and_uses_project_logo(self):
        self.assertIn('#include "ui_logo.h"', MAIN)
        self.assertIn("static void ui_draw_logo(", MAIN)
        self.assertIn("ui_draw_logo(&topConsole", MAIN)
        self.assertIn("if (topHudView != 1 || topUiNeedsRedraw)", MAIN)
        self.assertNotIn("ui_fill_rect(&topConsole, 0, 0, 400, 3, UI_ACCENT);", MAIN)
        self.assertIn('ui_draw_text_scaled(&topConsole, 48, 16, 120, "WAWIctrl"', MAIN)
        hud = function_body("draw_status_hud")
        self.assertEqual(hud.count("ui_fill_rect(&topConsole, 0, 0, 400, 240, UI_BACKGROUND);"), 1)

    def test_all_new_hud_text_uses_standard_console_font(self):
        self.assertIn("static int ui_console_draw_text(", MAIN)
        self.assertIn("consoleSelect(console);", MAIN)
        self.assertNotIn("static void ui_font_glyph(", MAIN)
        self.assertIn("const int charWidth = 8;", MAIN)
        tutorial = function_body("draw_tutorial_page")
        self.assertIn("ui_draw_text_scaled(&bottomConsole, 16, 44", tutorial)
        self.assertIn("UI_TEXT_COLOR, 1u, 8u, 14u", tutorial)

    def test_bottom_tabs_use_one_full_panel_and_aligned_copy(self):
        bottom = function_body("draw_bottom_controls")
        self.assertIn("ui_draw_panel(&bottomConsole, 2, 0, 316, 238", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 4, 0, 312, 34", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 8, 40, 304, 192", bottom)
        line_renderer = function_body("print_ui_line")
        self.assertIn("drawingBottomUi ? 16 : 8", line_renderer)
        self.assertIn("width > 36", line_renderer)
        self.assertIn("IP/puerto en la misma red local.", bottom)
        self.assertIn("Captura combinaciones de botones.", bottom)
        self.assertIn("Idioma, brillo y paleta.", bottom)
        self.assertIn('UI_TEXT("INTERFAZ: CLASICA", "CLASSIC INTERFACE")', bottom)
        self.assertNotIn("Los atajos no se envian al juego.", bottom)

    def test_editor_has_own_top_view_and_never_draws_battery(self):
        help_renderer = function_body("draw_gamepad_help")
        self.assertIn("draw_gamepad_help_hud();", help_renderer)
        self.assertNotIn("draw_battery_indicator", help_renderer)
        self.assertIn("topHudView = 2;", MAIN)
        self.assertIn("invalidate_ui_cache();", MAIN)

    def test_audio_is_optional_loud_normalized_and_globally_toggleable(self):
        for sound in (
            "UI_SOUND_SUCCESS", "UI_SOUND_DISCONNECT", "UI_SOUND_SEARCH",
            "UI_SOUND_CLICK", "UI_SOUND_BACK", "UI_SOUND_GAMEPAD", "UI_SOUND_CLOSE",
        ):
            self.assertIn(sound, MAIN)
        self.assertIn("if (!soundEnabled) return;", MAIN)
        self.assertIn('CONFIG_DIR "/sounds/%s"', MAIN)
        self.assertIn("static bool ui_sound_load_custom(UiSoundId sound)", MAIN)
        self.assertIn("ndspSetMasterVol(1.0f);", MAIN)
        self.assertIn("sinf(phase) * 22000.0f * envelope", MAIN)
        self.assertIn("normalized = ((int32_t)uiSoundBuffer[i] * 24000) / peak", MAIN)
        self.assertIn("static void ui_sound_shutdown(void)", MAIN)
        self.assertIn("toggle_sound_setting(statusMessage)", MAIN)
        for filename in (
            "connection_success.wav", "disconnect.wav", "search_receivers.wav",
            "click.wav", "back.wav", "gamepad_button.wav", "close.wav",
        ):
            self.assertIn(filename, MAIN)

    def test_gamepad_sounds_include_physical_and_touch_buttons(self):
        self.assertIn("uint32_t gamepadSoundMask = buttons;", MAIN)
        self.assertIn("previousGamepadSoundMask", MAIN)
        self.assertIn("ui_play_sound(UI_SOUND_GAMEPAD);", MAIN)

    def test_settings_keep_touch_targets_for_tutorial_and_input_sources(self):
        self.assertIn("touch_in_rows(touchY, TOUCH_ROW_TUTORIAL, 4)", MAIN)
        self.assertIn('UI_TEXT("FUENTES ENTRADA", "INPUT SOURCES")', MAIN)
        self.assertIn("touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, true)", MAIN)


if __name__ == "__main__":
    unittest.main()
