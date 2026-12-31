import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = (ROOT / "source" / "main.c").read_text(encoding="utf-8")
README = (ROOT / "README.md").read_text(encoding="utf-8")


def function_body(name):
    markers = (f"static void {name}(", f"static bool {name}(")
    starts = [MAIN.rfind(marker) for marker in markers]
    start = max(starts)
    if start < 0:
        raise AssertionError(f"Function not found: {name}")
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
    def test_hud_preference_is_still_saved(self):
        self.assertIn("static bool newHudEnabled = true;", MAIN)
        self.assertIn('fscanf(file, "%u", &hudValue)', MAIN)
        self.assertIn('fprintf(file, "%u\\n", newHudEnabled ? 1u : 0u)', MAIN)

    def test_classic_renderer_remains_available(self):
        self.assertIn("if (!newHudEnabled)", MAIN)
        self.assertIn("draw_status_hud(targetIp, targetPort", MAIN)
        self.assertIn("static void draw_status(const char *targetIp", MAIN)

    def test_standard_console_font_has_valid_rgb_escape(self):
        self.assertIn("static int ui_console_draw_text(", MAIN)
        self.assertIn("consoleSelect(console);", MAIN)
        self.assertIn(r"\x1b[38;2;%u;%u;%u;48;2;%u;%u;%um%.*s", MAIN)
        self.assertNotIn(r"\x1b[38;2;%u;%u;%u;48;2;%u;%u;%u;%.*s", MAIN)
        self.assertIn("fflush(stdout);", MAIN)
        self.assertNotIn("static void ui_font_glyph(", MAIN)

    def test_logo_is_drawn_in_settings_footer_only(self):
        self.assertIn('#include "../build/wawictrl_logo.generated.h"', MAIN)
        self.assertIn("ui_draw_wawictrl_logo", MAIN)
        self.assertIn("draw_settings_footer();", function_body("draw_bottom_controls"))
        self.assertIn('ui_draw_text_scaled(&topConsole, 18, 16, 180, "WAWIctrl"', function_body("draw_status_hud"))

    def test_lower_menu_uses_a_single_inset_panel(self):
        bottom = function_body("draw_bottom_controls")
        self.assertIn("ui_draw_panel(&bottomConsole, 2, 2, 316, 236, UI_PANEL, UI_BORDER);", bottom)
        self.assertNotIn("ui_fill_rect(&bottomConsole, 2, 2, 316, 236, UI_BORDER);", bottom)
        self.assertIn("drawingUiRow = newHudEnabled ? 5 : 4;", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 4, 0, 312, 34", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 8, 40, 304, 192", bottom)

    def test_corner_controls_and_touch_hitboxes_match(self):
        self.assertIn("36, 8, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("120, 8, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("204, 8, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("4, 4, 28, 24", function_body("draw_screen_power_icon"))
        self.assertIn("288, 4, 28, 24", function_body("draw_back_arrow_icon"))
        self.assertIn("touch->py < 32", MAIN)
        self.assertIn("touch->py >= 32", MAIN)
        self.assertIn("touchX >= 64 && touchX < 312", MAIN)
        self.assertIn("touchY >= 176 && touchY < 200", MAIN)

    def test_editor_help_view_is_separate_and_has_no_battery(self):
        help_view = function_body("draw_gamepad_help")
        self.assertIn("draw_gamepad_help_hud();", help_view)
        self.assertNotIn("draw_battery_indicator", help_view)
        self.assertIn("topHudView = 2;", MAIN)

    def test_input_sources_uses_one_panel(self):
        menu = function_body("draw_input_sources_menu")
        self.assertIn("ui_draw_panel(&bottomConsole, 2, 2, 316, 236, UI_PANEL, UI_BORDER);", menu)
        self.assertIn("subtitleWidth, subtitle, UI_MUTED, UI_PANEL);", menu)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 4, 34, 312, 198", menu)

    def test_embedded_audio_and_easter_egg_are_present(self):
        for token in ("soundEnabled", "ndspInit", "ndspExit", "audio_play_random_egg",
                      "SOUND_SEARCH_RECEIVERS", "SOUND_CONNECTION_SUCCESS",
                      "SOUND_GAMEPAD_BUTTON", "SOUND_CLOSE"):
            self.assertIn(token, MAIN)
        self.assertIn("settingsLogoTapCount >= 26u", MAIN)
        self.assertIn('"gracias wiwi<3"', MAIN)
        self.assertIn("wawi_audio_egg1_start", MAIN)
        self.assertIn('.incbin "../assets/egg1.wav"',
                      (ROOT / "source" / "audio_assets.s").read_text(encoding="utf-8"))
        self.assertIn("RGB565", README)
        self.assertFalse((ROOT / "assets" / "sounds").exists())
        self.assertFalse((ROOT / "tools" / "install_sounds_to_sd.sh").exists())

    def test_settings_footer_has_native_size_logo_and_separate_controls(self):
        footer = function_body("draw_settings_footer")
        self.assertIn("ui_draw_wawictrl_logo(&bottomConsole, 8, 188, 48, 48);", footer)
        self.assertIn("ui_draw_button(&bottomConsole, 64, y, 80, 24", footer)
        for token in ("touch_on_settings_logo(&pressedTouch)",
                      "touch_on_settings_sound(&pressedTouch)",
                      "touch_on_settings_tutorial(&pressedTouch)",
                      "touch_on_settings_inputs(&pressedTouch)"):
            self.assertIn(token, MAIN)

    def test_back_and_power_sounds_are_directional(self):
        loop = MAIN[MAIN.index("while (aptMainLoop()) {"):]
        self.assertIn("if (!controllerMode && !tutorialMode &&", loop)
        self.assertIn("touch_on_game_config(&pressedTouch)", loop)
        self.assertIn("const bool poweringOn = controllerMode ? topScreenOff : both_screens_off();", loop)
        self.assertIn("audio_play(poweringOn ? SOUND_CLICK : SOUND_BACK);", loop)
        self.assertIn("if (both_screens_off() && touchPressed) {\n            audio_play(SOUND_CLICK);", loop)

    def test_no_permanent_wawictrl_udp_footer(self):
        hud = function_body("draw_status_hud")
        self.assertIn("diagnostic[0] = '\\0';", hud)
        self.assertNotIn('WAWIctrl  |  UDP 4950', hud)
        self.assertIn("ui_draw_panel(&topConsole, 8, 170, 384, 66", hud)
        self.assertIn("ui_fill_rect(&topConsole, 17, 216, 374, 8, UI_PANEL);", hud)
        self.assertIn("ui_print_centered_label_in(&topConsole, 8, 97, 190", MAIN)

    def test_shared_button_geometry_and_hitboxes_match(self):
        pair = function_body("draw_touch_button_pair")
        full = function_body("draw_touch_button_full")
        rows = function_body("touch_in_rows")
        self.assertIn("150, 24", pair)
        self.assertIn("304, 24", full)
        self.assertIn("top + 24u", rows)
        self.assertIn("+ 8u", rows)

    def test_button_text_is_rounded_to_nearest_console_cell(self):
        self.assertIn("int column = (x + 4) / 8;", MAIN)
        self.assertIn("int row = (y + 4) / 8;", MAIN)
        self.assertIn("int col = (x + 4) / 8 + 1;", MAIN)
        self.assertIn("int row = (y + 4) / 8 + 1;", MAIN)
        self.assertIn("ui_draw_panel(&topConsole, 8, 176, 384, 56, UI_PANEL, UI_BORDER);", MAIN)
        self.assertIn("ui_draw_button(&bottomConsole, 36, 8, 80, 24", MAIN)
        self.assertIn("ui_draw_button(&bottomConsole, 8, y, 150, 24", MAIN)
        self.assertIn("ui_print_centered_label(&bottomConsole, y, label", MAIN)
        self.assertIn("print_ui_centered_line(UI_TEXT(\"AJUSTES\", \"SETTINGS\"))", MAIN)


    def test_supplied_logo_png_generates_rgb565_header(self):
        source = ROOT / "assets" / "wawictrl-hud-logo.png"
        converter = ROOT / "tools" / "png_to_rgb565_header.py"
        with tempfile.TemporaryDirectory() as directory:
            output = pathlib.Path(directory) / "wawictrl_logo.generated.h"
            subprocess.run(
                [sys.executable, str(converter), str(source), str(output)],
                check=True,
            )
            generated = output.read_text(encoding="utf-8")
            self.assertIn("#define WAWICTRL_LOGO_WIDTH 48u", generated)
            self.assertIn("#define WAWICTRL_LOGO_HEIGHT 48u", generated)
            self.assertIn("wawictrlLogoOpaqueMask", generated)


if __name__ == "__main__":
    unittest.main()
