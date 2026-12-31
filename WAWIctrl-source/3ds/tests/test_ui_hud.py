import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = (ROOT / "source" / "main.c").read_text(encoding="utf-8")
README = (ROOT / "README.md").read_text(encoding="utf-8")


def function_body(name):
    marker = f"static void {name}("
    start = MAIN.rindex(marker)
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

    def test_logo_implementation_is_removed(self):
        self.assertNotIn('#include "ui_logo.h"', MAIN)
        self.assertNotIn("ui_draw_logo", MAIN)
        self.assertNotIn("WAWI_UI_LOGO", MAIN)
        self.assertNotIn("ui_logo.h", README)
        self.assertIn('ui_draw_text_scaled(&topConsole, 18, 16, 180, "WAWIctrl"', function_body("draw_status_hud"))

    def test_lower_menu_uses_a_single_inset_panel(self):
        bottom = function_body("draw_bottom_controls")
        self.assertIn("ui_fill_rect(&bottomConsole, 2, 2, 316, 236, UI_BORDER);", bottom)
        self.assertIn("ui_fill_rect(&bottomConsole, 3, 3, 314, 234, UI_PANEL);", bottom)
        self.assertIn("drawingUiRow = newHudEnabled ? 5 : 4;", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 4, 0, 312, 34", bottom)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 8, 40, 304, 192", bottom)

    def test_corner_controls_and_touch_hitboxes_match(self):
        self.assertIn("36, 4, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("120, 4, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("204, 4, 80, 24", function_body("draw_config_tabs"))
        self.assertIn("4, 4, 28, 24", function_body("draw_screen_power_icon"))
        self.assertIn("288, 4, 28, 24", function_body("draw_back_arrow_icon"))
        self.assertIn("touch->py < 32", MAIN)
        self.assertIn("touch->py >= 32", MAIN)
        self.assertIn("touch_on_full_width_row(&pressedTouch, TOUCH_ROW_INTERFACE, 4)", MAIN)

    def test_editor_help_view_is_separate_and_has_no_battery(self):
        help_view = function_body("draw_gamepad_help")
        self.assertIn("draw_gamepad_help_hud();", help_view)
        self.assertNotIn("draw_battery_indicator", help_view)
        self.assertIn("topHudView = 2;", MAIN)

    def test_input_sources_uses_one_panel(self):
        menu = function_body("draw_input_sources_menu")
        self.assertIn("ui_fill_rect(&bottomConsole, 2, 2, 316, 236, UI_BORDER);", menu)
        self.assertIn("subtitleWidth, subtitle, UI_MUTED, UI_PANEL);", menu)
        self.assertNotIn("ui_draw_panel(&bottomConsole, 4, 34, 312, 198", menu)

    def test_temporary_audio_subsystem_and_logo_files_are_gone(self):
        for token in ("soundEnabled", "uiSound", "ui_sound", "ui_play_sound",
                      "UI_SOUND", "ndspInit", "ndspExit", "TOUCH_ROW_UI_SOUNDS"):
            self.assertNotIn(token, MAIN)
        self.assertIn("UI sounds are not implemented in this branch yet", README)
        self.assertFalse((ROOT / "assets" / "sounds").exists())
        self.assertFalse((ROOT / "tools" / "install_sounds_to_sd.sh").exists())
        self.assertFalse((ROOT / "source" / "ui_logo.h").exists())


if __name__ == "__main__":
    unittest.main()
