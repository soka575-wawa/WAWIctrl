import pathlib
import subprocess
import sys
import tempfile
import unittest
import wave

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
    def test_classic_interface_and_preference_are_removed(self):
        for token in ("newHudEnabled", "toggle_hud_style", "ui_preferences.txt",
                      "load_ui_preferences", "save_ui_preferences",
                      "draw_battery_indicator", "ui_draw_top_base"):
            self.assertNotIn(token, MAIN)
        self.assertNotIn("INTERFAZ:", MAIN)
        self.assertNotIn("CLASSIC INTERFACE", MAIN)

    def test_status_and_help_always_use_hud_renderers(self):
        self.assertIn("draw_status_hud(targetIp, targetPort", function_body("draw_status"))
        self.assertIn("draw_gamepad_help_hud();", function_body("draw_gamepad_help"))

    def test_standard_console_font_has_valid_rgb_escape(self):
        self.assertIn("static int ui_console_draw_text(", MAIN)
        self.assertIn("consoleSelect(console);", MAIN)
        self.assertIn(r"\x1b[38;2;%u;%u;%u;48;2;%u;%u;%um%.*s", MAIN)
        self.assertNotIn(r"\x1b[38;2;%u;%u;%u;48;2;%u;%u;%u;%.*s", MAIN)
        self.assertIn("fflush(stdout);", MAIN)
        self.assertNotIn("static void ui_font_glyph(", MAIN)

    def test_logo_is_drawn_in_credits_screen(self):
        self.assertIn('#include "../build/wawictrl_logo.generated.h"', MAIN)
        self.assertIn("ui_draw_wawictrl_logo", MAIN)
        self.assertIn("draw_credits_screen();", function_body("draw_bottom_controls"))
        self.assertIn('ui_draw_text_scaled(&topConsole, 18, 16, 180, "WAWIctrl"', function_body("draw_status_hud"))

    def test_lower_menu_uses_a_single_inset_panel(self):
        bottom = function_body("draw_bottom_controls")
        self.assertIn("ui_draw_panel(&bottomConsole, 2, 2, 316, 236, UI_PANEL, UI_BORDER);", bottom)
        self.assertNotIn("ui_fill_rect(&bottomConsole, 2, 2, 316, 236, UI_BORDER);", bottom)
        self.assertIn("drawingUiRow = 5;", bottom)
        self.assertNotIn("newHudEnabled", bottom)

    def test_corner_controls_and_touch_hitboxes_match(self):
        tabs = function_body("draw_config_tabs")
        self.assertIn("36, 8, 80, 24", tabs)
        self.assertIn("120, 8, 80, 24", tabs)
        self.assertIn("204, 8, 80, 24", tabs)
        self.assertIn("4, 4, 28, 24", function_body("draw_screen_power_icon"))
        self.assertIn("288, 4, 28, 24", function_body("draw_back_arrow_icon"))
        self.assertIn('UI_TEXT("MANDO", "GAMEPAD")', function_body("draw_config_tabs"))
        self.assertNotIn("draw_back_arrow_icon();", function_body("draw_config_tabs"))
        self.assertIn("requestedTab == 1", MAIN)
        self.assertIn("touch_on_brightness_step(&pressedTouch, false)", MAIN)
        self.assertIn("touch_on_brightness_step(&pressedTouch, true)", MAIN)
        self.assertIn("TOUCH_ROW_SETTINGS_FOOTER", MAIN)

    def test_shortcuts_and_credits_are_settings_subpages(self):
        settings = function_body("draw_bottom_controls")
        self.assertIn("shortcutsMenuMode && comboCaptureMode == CAPTURE_NONE", settings)
        self.assertIn("if (creditsMode)", settings)
        self.assertIn("draw_shortcuts_menu(void)", MAIN)
        self.assertIn("draw_credits_screen(void)", MAIN)
        self.assertIn("TOUCH_ROW_SETTINGS_MIDDLE 20", MAIN)
        self.assertIn("TOUCH_ROW_SETTINGS_FOOTER 24", MAIN)

    def test_section_subtitles_have_a_small_gap_before_buttons(self):
        settings = function_body("draw_bottom_controls")
        self.assertNotIn('UI_TEXT("AJUSTES", "SETTINGS")', settings)
        self.assertNotIn('UI_TEXT("RED Y CONEXION", "NETWORK AND CONNECTION")', settings)
        self.assertIn('UI_TEXT("Idioma, editor y preferencias.",', settings)
        self.assertIn('UI_TEXT("IP/puerto en la misma red local.",', settings)
        self.assertIn("drawingUiRow++;", function_body("draw_shortcuts_menu"))

    def test_editor_help_view_uses_hud_renderer(self):
        self.assertIn("draw_gamepad_help_hud();", function_body("draw_gamepad_help"))
        self.assertIn("topHudView = 2;", MAIN)

    def test_input_sources_uses_one_panel(self):
        menu = function_body("draw_input_sources_menu")
        self.assertIn("ui_draw_panel(&bottomConsole, 2, 2, 316, 236, UI_PANEL, UI_BORDER);", menu)
        self.assertIn("subtitleWidth, subtitle, UI_MUTED, UI_PANEL);", menu)

    def test_embedded_audio_and_easter_egg_are_present(self):
        for token in ("soundEnabled", "ndspInit", "ndspExit", "audio_play_random_egg",
                      "SOUND_SEARCH_RECEIVERS", "SOUND_CONNECTION_SUCCESS",
                      "SOUND_GAMEPAD_BUTTON", "SOUND_CLOSE"):
            self.assertIn(token, MAIN)
        self.assertIn("creditsLogoTapCount >= 26u", MAIN)
        self.assertIn('"gracias wiwi<3"', MAIN)
        self.assertIn("wawi_audio_egg1_start", MAIN)
        audio_assembly = (ROOT / "source" / "audio_assets.s").read_text(encoding="utf-8")
        audio_dir = ROOT.parent / "assets" / "audio"
        effect_names = (
            "back", "click", "close", "connection_success", "disconnect",
            "egg1", "egg2", "egg3", "gamepad_button", "search_receivers"
        )
        for name in effect_names:
            self.assertIn(f'.incbin "../../assets/audio/{name}.wav"', audio_assembly)
            audio_path = audio_dir / f"{name}.wav"
            self.assertTrue(audio_path.is_file(), audio_path)
            with wave.open(str(audio_path), "rb") as clip:
                self.assertIn(clip.getnchannels(), (1, 2), name)
                self.assertEqual(clip.getsampwidth(), 2, name)
                self.assertGreaterEqual(clip.getframerate(), 8000, name)
                self.assertLessEqual(clip.getframerate(), 48000, name)
                self.assertGreater(clip.getnframes(), 0, name)
        self.assertTrue((audio_dir / "banner.wav").is_file())
        self.assertFalse(any((ROOT / "assets").glob("*.wav")))
        self.assertIn("RGB565", README)
        self.assertFalse((ROOT / "assets" / "sounds").exists())
        self.assertFalse((ROOT / "tools" / "install_sounds_to_sd.sh").exists())

    def test_credits_page_uses_transparent_hd_logo_and_tap_easter_egg(self):
        credits = function_body("draw_credits_screen")
        self.assertIn("ui_draw_panel(&bottomConsole, 6, 176, 57, 57", credits)
        self.assertIn("ui_draw_wawictrl_logo(&bottomConsole, 8, 178, 54, 54);", credits)
        self.assertNotIn('"GRAFICOS Y SONIDOS"', credits)
        self.assertNotIn('"CREADOS CON:"', credits)
        self.assertNotIn('"Ibis Paint, FL Studio y"', credits)
        self.assertNotIn('"KROG DSN 12 for 3DS"', credits)
        self.assertIn("ui_print_label(&bottomConsole, 92, 232, 216,", credits)
        self.assertIn("android_foreground.png", (ROOT / "Makefile").read_text(encoding="utf-8"))
        self.assertIn("touch_on_credits_logo(&pressedTouch)", MAIN)
        self.assertIn("creditsLogoTapCount >= 26u", MAIN)
        self.assertIn('"gracias wiwi<3"', credits)
        hitbox = function_body("touch_on_credits_logo")
        self.assertIn("t->px < 63 && t->py >= 176 && t->py < 233", hitbox)

    def test_settings_grid_order_and_single_brightness_control(self):
        settings = function_body("draw_bottom_controls")
        self.assertIn('draw_touch_button_pair(currentLanguage == LANG_ES ? "IDIOMA: ESPANOL" : "LANG: ENGLISH",', settings)
        self.assertIn('UI_TEXT("EDITAR MANDO", "EDIT GAMEPAD")', settings)
        self.assertIn("draw_brightness_control();", settings)
        self.assertIn('UI_TEXT("SONIDO: SI", "SOUND: ON")', settings)
        self.assertIn('draw_touch_button_pair(themeLabel, UI_TEXT("ATAJOS", "SHORTCUTS"));', settings)
        self.assertIn('draw_touch_button_pair(UI_TEXT("FUENTES", "INPUTS"),', settings)
        self.assertIn('UI_TEXT("TUTORIAL", "TUTORIAL")', settings)
        self.assertIn('draw_touch_button_pair(UI_TEXT("RESTABLECER", "RESET"),', settings)
        self.assertIn('UI_TEXT("CREDITOS", "CREDITS")', settings)
        self.assertIn("shortcutsMenuMode = true;", MAIN)
        self.assertIn("creditsMode = true;", MAIN)
        self.assertNotIn("BRILLO DE PANTALLA", settings)
        self.assertNotIn("INTERFAZ:", settings)
        normal = settings[settings.index("char themeLabel[32];"):]
        self.assertNotIn("print_ui_wrapped(40, statusMessage)", normal)

    def test_brightness_control_has_distinct_left_and_right_hitboxes(self):
        button = function_body("draw_brightness_control")
        hitbox = function_body("touch_on_brightness_step")
        self.assertIn('UI_TEXT("BRILLO", "BRIGHTNESS")', button)
        self.assertIn("ui_draw_panel(&bottomConsole, 13, y + 3, 22, 18", button)
        self.assertIn("ui_draw_panel(&bottomConsole, 131, y + 3, 22, 18", button)
        self.assertIn("ui_fill_rect(&bottomConsole, 20, y + 11, 8, 2", button)
        self.assertIn("ui_fill_rect(&bottomConsole, 138, y + 11, 8, 2", button)
        self.assertIn("ui_fill_rect(&bottomConsole, 141, y + 8, 2, 8", button)
        self.assertIn("t->px >= 131 && t->px < 153", hitbox)
        self.assertIn("t->px >= 13 && t->px < 35", hitbox)
        self.assertIn("set_display_brightness(brightnessLevel - 1", MAIN)
        self.assertIn("set_display_brightness(brightnessLevel + 1", MAIN)

    def test_back_and_power_sounds_are_directional(self):
        loop = MAIN[MAIN.index("while (aptMainLoop()) {"):]
        self.assertIn("if (!controllerMode && !tutorialMode &&", loop)
        self.assertIn("touch_on_game_config(&pressedTouch)", loop)
        self.assertIn("const bool poweringOn = controllerMode ? topScreenOff : both_screens_off();", loop)
        self.assertIn("audio_play(poweringOn ? SOUND_CLICK : SOUND_BACK);", loop)
        self.assertIn("if (both_screens_off() && touchPressed)", loop)

    def test_no_permanent_wawictrl_udp_footer(self):
        hud = function_body("draw_status_hud")
        self.assertIn("diagnostic[0]", hud)
        self.assertNotIn('WAWIctrl  |  UDP 4950', hud)
        self.assertIn("ui_draw_panel(&topConsole, 8, 170, 384, 66", hud)
        self.assertIn("ui_fill_rect(&topConsole, 17, 216, 374, 8, UI_PANEL);", hud)

    def test_status_message_is_not_duplicated_in_settings(self):
        settings = function_body("draw_bottom_controls")
        normal = settings[settings.index("char themeLabel[32];"):]
        self.assertNotIn("print_ui_wrapped(40, statusMessage)", normal)

    def test_top_hud_titles_are_left_aligned_and_status_is_near_indicator(self):
        hud = function_body("draw_status_hud")
        self.assertIn('ui_print_label(&topConsole, 18, 45, 360,', hud)
        self.assertIn('ui_print_label(&topConsole, 18, 97, 174,', hud)
        self.assertIn('ui_print_label(&topConsole, 214, 97, 170,', hud)
        self.assertIn('ui_print_label(&topConsole, 18, 177, 360,', hud)
        self.assertIn('ui_print_label(&topConsole, 32, 64, 354, status', hud)
        self.assertIn('ui_shift_console_line_up(&topConsole, 32, 64, 354, 4, UI_PANEL);', hud)
        shift = function_body("ui_shift_console_line_up")
        self.assertIn("sourceY - pixelsUp + dy", shift)
        self.assertIn("for (int dy = 8 - pixelsUp; dy < 8; ++dy)", shift)

    def test_physical_input_buttons_are_centered_in_their_panel(self):
        hud = function_body("draw_status_hud")
        self.assertIn("case 0u: buttonX = 24; buttonWidth = 24;", hud)
        self.assertIn("case 2u: buttonX = 80; buttonWidth = 24;", hud)
        self.assertIn("case 3u: buttonX = 104; buttonWidth = 24;", hud)
        self.assertIn("case 4u: buttonX = 136; buttonWidth = 24;", hud)
        self.assertIn("case 6u: buttonX = 26; buttonWidth = 25;", hud)
        self.assertIn("case 7u: buttonX = 51; buttonWidth = 25;", hud)
        self.assertIn("case 8u: buttonX = 82; buttonWidth = 25;", hud)
        self.assertIn("case 9u: buttonX = 107; buttonWidth = 25;", hud)
        self.assertIn("case 10u: buttonX = 138; buttonWidth = 25;", hud)
        self.assertIn("case 11u: buttonX = 163; buttonWidth = 25;", hud)

    def test_shared_button_geometry_and_hitboxes_match(self):
        pair = function_body("draw_touch_button_pair")
        full = function_body("draw_touch_button_full")
        rows = function_body("touch_in_rows")
        self.assertIn("150, 24", pair)
        self.assertIn("304, 24", full)
        self.assertIn("top + 24u", rows)
        self.assertIn("+ 8u", rows)

    def test_supplied_logo_png_generates_rgb565_header(self):
        source = ROOT.parent / "assets" / "branding" / "android_foreground.png"
        converter = ROOT / "tools" / "png_to_rgb565_header.py"
        with tempfile.TemporaryDirectory() as directory:
            output = pathlib.Path(directory) / "wawictrl_logo.generated.h"
            subprocess.run(
                [sys.executable, str(converter), str(source), str(output)],
                check=True,
            )
            generated = output.read_text(encoding="utf-8")
            self.assertIn("#define WAWICTRL_LOGO_WIDTH 54u", generated)
            self.assertIn("#define WAWICTRL_LOGO_HEIGHT 54u", generated)
            self.assertIn("wawictrlLogoOpaqueMask", generated)
            self.assertIn("resize_rgba_area", converter.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
