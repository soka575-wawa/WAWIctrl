#include "touch_layout.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

static void touch(TouchLayout *layout, bool active, uint16_t x, uint16_t y, uint64_t ms, TouchLayoutInput *out) {
    touch_layout_apply(layout, active, x, y, ms, out);
}

static void prepare(TouchLayout *layout) {
    touch_layout_init_defaults(layout);
    TouchLayoutControl *pad = &layout->controls[TOUCH_CONTROL_TOUCHPAD];
    pad->visible = 1;
    pad->x = 10; pad->y = 10; pad->w = 10; pad->h = 10;
    pad->mode = 3;
}

static void test_relative_drag(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);
    touch(&layout, true, 100, 100, 10, &out);
    assert(out.touchpadContact);
    touch(&layout, true, 106, 104, 26, &out);
    assert(out.mouseDx == 6 && out.mouseDy == 4);
    touch(&layout, true, 109, 102, 42, &out);
    assert(out.mouseDx == 3 && out.mouseDy == -2);
    touch(&layout, false, 109, 102, 50, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);
}

static void test_single_and_double_left_click(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    /* A quick tap emits exactly one click on finger-up, without a delay. */
    touch(&layout, true, 100, 100, 100, &out);
    touch(&layout, false, 100, 100, 110, &out);
    assert(out.mouseLeftClick && !out.mouseRightClick);
    touch(&layout, false, 100, 100, 400, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);

    /* A second quick tap emits the second click; the host recognizes double-click. */
    touch(&layout, true, 100, 100, 500, &out);
    touch(&layout, false, 100, 100, 510, &out);
    assert(out.mouseLeftClick);
    touch(&layout, true, 100, 100, 600, &out);
    touch(&layout, false, 100, 100, 610, &out);
    assert(out.mouseLeftClick && !out.mouseRightClick);
}

static void test_touch_drag_moves_cursor_without_click(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    touch(&layout, true, 100, 100, 10, &out);
    assert(out.touchpadContact && out.mouseDx == 0 && out.mouseDy == 0);
    touch(&layout, true, 106, 104, 110, &out);
    assert(out.mouseDx == 6 && out.mouseDy == 4);
    assert(!out.mouseLeftHeld && !out.mouseRightHeld);
    touch(&layout, true, 109, 102, 126, &out);
    assert(out.mouseDx == 3 && out.mouseDy == -2);
    touch(&layout, false, 109, 102, 140, &out);
    assert(!out.mouseLeftHeld && !out.mouseRightHeld);
    touch(&layout, false, 109, 102, 500, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);
}

static void test_fast_sweep_cannot_be_mistaken_for_a_click(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    touch(&layout, true, 100, 100, 10, &out);
    /* Only 2 px of travel, but 400 px/s: velocity alone starts pointer motion. */
    touch(&layout, true, 102, 100, 15, &out);
    assert(out.mouseDx == 2 && out.mouseDy == 0);
    assert(!out.mouseLeftClick && !out.mouseLeftHeld);
    touch(&layout, false, 102, 100, 25, &out);
    touch(&layout, false, 102, 100, 300, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);
}

static void test_slow_subthreshold_contact_remains_a_tap(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    touch(&layout, true, 100, 100, 10, &out);
    /* Small, slow finger drift below the 5 px threshold is treated as a tap. */
    touch(&layout, true, 103, 100, 110, &out);
    assert(out.mouseDx == 0 && out.mouseDy == 0);
    touch(&layout, false, 103, 100, 120, &out);
    assert(out.mouseLeftClick && !out.mouseRightClick);
    touch(&layout, false, 103, 100, 361, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);
}

static void test_tap_and_drag_holds_left_button_until_release(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    /* First tap arms tap-and-drag; the second touch becomes a drag only on movement. */
    touch(&layout, true, 100, 100, 10, &out);
    touch(&layout, false, 100, 100, 20, &out);
    assert(out.mouseLeftClick);
    touch(&layout, true, 100, 100, 100, &out);
    assert(!out.mouseLeftHeld);
    touch(&layout, true, 106, 100, 116, &out);
    assert(out.mouseDx == 6 && out.mouseLeftHeld && !out.mouseRightHeld);
    touch(&layout, true, 111, 103, 132, &out);
    assert(out.mouseDx == 5 && out.mouseDy == 3 && out.mouseLeftHeld);
    touch(&layout, false, 111, 103, 140, &out);
    assert(!out.mouseLeftHeld && !out.mouseRightHeld);
    touch(&layout, false, 111, 103, 500, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);
}

static void test_tap_and_drag_holds_right_button_until_release(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    /* Existing lower strip remains the right-click zone, including right-button drag. */
    touch(&layout, true, 100, 150, 10, &out);
    touch(&layout, false, 100, 150, 20, &out);
    assert(out.mouseRightClick);
    touch(&layout, true, 100, 150, 100, &out);
    touch(&layout, true, 106, 150, 116, &out);
    assert(out.mouseDx == 6 && out.mouseRightHeld && !out.mouseLeftHeld);
    touch(&layout, false, 106, 150, 130, &out);
    assert(!out.mouseRightHeld && !out.mouseLeftHeld);
    touch(&layout, false, 106, 150, 500, &out);
    assert(!out.mouseRightClick && !out.mouseLeftClick);
}

static void test_second_tap_does_not_hold_button_until_drag_starts(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);

    touch(&layout, true, 100, 100, 10, &out);
    touch(&layout, false, 100, 100, 20, &out);
    assert(out.mouseLeftClick);
    touch(&layout, true, 100, 100, 100, &out);
    touch(&layout, true, 100, 100, 281, &out);
    assert(!out.mouseLeftHeld);
    touch(&layout, true, 106, 100, 290, &out);
    assert(out.mouseDx == 6 && out.mouseLeftHeld);
    touch(&layout, false, 106, 100, 300, &out);
    assert(!out.mouseLeftHeld);
}

static void test_right_click_zone_and_independent_disable(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);
    touch(&layout, true, 100, 150, 100, &out);
    touch(&layout, false, 100, 150, 110, &out);
    assert(out.mouseRightClick && !out.mouseLeftClick);
    touch(&layout, false, 100, 150, 351, &out);
    assert(!out.mouseRightClick && !out.mouseLeftClick);

    layout.controls[TOUCH_CONTROL_TOUCHPAD].mode = 1; /* left click only */
    touch(&layout, true, 100, 150, 500, &out);
    touch(&layout, false, 100, 150, 510, &out);
    assert(!out.mouseRightClick && !out.mouseLeftClick);
    touch(&layout, true, 100, 100, 800, &out);
    touch(&layout, true, 106, 100, 820, &out);
    assert(out.mouseDx == 6); /* Disabling clicks does not disable the touchpad. */
}

static void test_left_click_can_be_disabled_without_disabling_right_click_or_motion(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);
    layout.controls[TOUCH_CONTROL_TOUCHPAD].mode = 2; /* right click only */

    touch(&layout, true, 100, 100, 100, &out);
    touch(&layout, false, 100, 100, 110, &out);
    touch(&layout, false, 100, 100, 351, &out);
    assert(!out.mouseLeftClick && !out.mouseRightClick);

    touch(&layout, true, 100, 150, 500, &out);
    touch(&layout, false, 100, 150, 510, &out);
    assert(out.mouseRightClick && !out.mouseLeftClick);
    touch(&layout, false, 100, 150, 751, &out);
    assert(!out.mouseRightClick && !out.mouseLeftClick);

    touch(&layout, true, 100, 100, 800, &out);
    touch(&layout, true, 106, 100, 820, &out);
    assert(out.mouseDx == 6); /* Click gating must not disable relative movement. */
}

static void test_hidden_touchpad_is_inactive(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);
    layout.controls[TOUCH_CONTROL_TOUCHPAD].visible = 0;
    touch(&layout, true, 100, 100, 10, &out);
    assert(!out.touchpadContact && out.mouseDx == 0 && out.mouseDy == 0);
}

static void test_factory_default_shows_touchpad_next_to_right_stick(void) {
    TouchLayout layout;
    touch_layout_init_defaults(&layout);
    const TouchLayoutControl *pad = &layout.templates[0][TOUCH_CONTROL_TOUCHPAD];
    const TouchLayoutControl *stick = &layout.templates[0][TOUCH_CONTROL_RIGHT_STICK];
    const TouchLayoutControl *sources = &layout.templates[0][TOUCH_CONTROL_INPUT_SOURCES];
    assert(pad->visible == 1);
    assert((unsigned int)pad->x + pad->w == stick->x);
    assert(pad->y == stick->y);
    assert(sources->visible == 1);
    assert(sources->x == 17 && sources->y == 3 && sources->w == 6 && sources->h == 3);
    assert(layout.templates[1][TOUCH_CONTROL_INPUT_SOURCES].visible == 0);
}

static void test_input_sources_control_emits_navigation_without_gamepad_input(void) {
    TouchLayout layout;
    TouchLayoutInput out;
    touch_layout_init_defaults(&layout);
    const TouchLayoutControl *control = &layout.controls[TOUCH_CONTROL_INPUT_SOURCES];
    const uint16_t x = (uint16_t)((control->x + control->w / 2u) * TOUCH_LAYOUT_CELL_SIZE);
    const uint16_t y = (uint16_t)((control->y + control->h / 2u) * TOUCH_LAYOUT_CELL_SIZE);
    touch(&layout, true, x, y, 10, &out);
    assert(out.openInputSources);
    assert(out.buttons == 0);
    assert(out.macroMask == 0);
    assert(!out.rightStickActive);
    assert(!out.leftTriggerPressed && !out.rightTriggerPressed);
    touch(&layout, false, x, y, 20, &out);
    assert(!out.openInputSources);
}

static void test_input_sources_control_persists_in_layout_and_is_resizable(void) {
    TouchLayout layout, loaded;
    char path[96];
    snprintf(path, sizeof(path), "/tmp/wawictrl-layout-inputs-%ld.txt", (long)getpid());
    touch_layout_init_defaults(&layout);
    layout.controls[TOUCH_CONTROL_INPUT_SOURCES].w = 7;
    layout.templates[0][TOUCH_CONTROL_INPUT_SOURCES].w = 7;
    assert(touch_layout_save(&layout, path));
    touch_layout_init_defaults(&loaded);
    assert(touch_layout_load(&loaded, path));
    assert(loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible);
    assert(loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].w == 7);
    assert(!loaded.templates[1][TOUCH_CONTROL_INPUT_SOURCES].visible);
    (void)remove(path);
}

static void write_control(FILE *file, const TouchLayoutControl *control) {
    fprintf(file, "%u %u %u %u %u %u %u %u %u\n",
            (unsigned int)control->id,
            (unsigned int)control->visible,
            (unsigned int)control->x,
            (unsigned int)control->y,
            (unsigned int)control->w,
            (unsigned int)control->h,
            (unsigned int)control->mode,
            (unsigned int)control->buttonMask,
            (unsigned int)control->hold);
}

static void write_version8_layout(FILE *file, const TouchLayout *layout) {
    fprintf(file, "WAWICTRL_LAYOUT 8\nACTIVE %u\nDRAFT\n",
            (unsigned int)layout->activeTemplate);
    for (unsigned int i = 0; i < TOUCH_LAYOUT_LEGACY_CONTROL_COUNT; ++i)
        write_control(file, &layout->controls[i]);

    for (unsigned int slot = 0; slot < TOUCH_LAYOUT_TEMPLATE_COUNT; ++slot) {
        const char *name = layout->templateNames[slot][0]
            ? layout->templateNames[slot] : "Custom";
        fprintf(file, "SLOT %u %u %s\n", slot,
                (unsigned int)layout->templateOccupied[slot], name);
        if (!layout->templateOccupied[slot]) continue;
        for (unsigned int i = 0; i < TOUCH_LAYOUT_LEGACY_CONTROL_COUNT; ++i)
            write_control(file, &layout->templates[slot][i]);
    }
}

static void test_factory_macros_start_below_toolbar_and_old_saves_migrate(void) {
    TouchLayout layout, loaded;
    char path[96];
    snprintf(path, sizeof(path), "/tmp/wawictrl-layout-macro-%ld.txt", (long)getpid());
    touch_layout_init_defaults(&layout);

    const TouchLayoutControl *m1 = &layout.templates[0][TOUCH_CONTROL_MACRO1];
    const TouchLayoutControl *m2 = &layout.templates[0][TOUCH_CONTROL_MACRO2];
    const TouchLayoutControl *m3 = &layout.templates[0][TOUCH_CONTROL_MACRO3];
    const TouchLayoutControl *m4 = &layout.templates[0][TOUCH_CONTROL_MACRO4];
    const TouchLayoutControl *left = &layout.templates[0][TOUCH_CONTROL_L];
    const TouchLayoutControl *right = &layout.templates[0][TOUCH_CONTROL_R];
    assert(m1->y == 3 && m2->y == 3);
    assert(m1->y == left->y && m2->y == right->y);
    assert((unsigned int)m1->y + m1->h == m3->y);
    assert((unsigned int)m2->y + m2->h == m4->y);
    assert(layout.templates[1][TOUCH_CONTROL_MACRO1].y == 3);
    assert(layout.templates[1][TOUCH_CONTROL_MACRO2].y == 3);

    /* Recreate the old factory coordinates to verify v8 files are repaired. */
    layout.controls[TOUCH_CONTROL_MACRO1].y = 2;
    layout.controls[TOUCH_CONTROL_MACRO2].y = 2;
    for (unsigned int slot = 0; slot < 2; ++slot) {
        layout.templates[slot][TOUCH_CONTROL_MACRO1].y = 2;
        layout.templates[slot][TOUCH_CONTROL_MACRO2].y = 2;
    }
    FILE *file = fopen(path, "w");
    assert(file != NULL);
    write_version8_layout(file, &layout);
    assert(fclose(file) == 0);

    assert(touch_layout_load(&loaded, path));
    assert(loaded.controls[TOUCH_CONTROL_MACRO1].y == 3);
    assert(loaded.controls[TOUCH_CONTROL_MACRO2].y == 3);
    assert(loaded.templates[0][TOUCH_CONTROL_MACRO1].y == 3);
    assert(loaded.templates[0][TOUCH_CONTROL_MACRO2].y == 3);
    assert(loaded.templates[1][TOUCH_CONTROL_MACRO1].y == 3);
    assert(loaded.templates[1][TOUCH_CONTROL_MACRO2].y == 3);

    file = fopen(path, "r");
    assert(file != NULL);
    char header[48] = "";
    assert(fgets(header, sizeof(header), file) != NULL);
    assert(strcmp(header, "WAWICTRL_LAYOUT 10\n") == 0);
    fclose(file);
    (void)remove(path);
}

static void test_legacy_custom_layout_is_preserved_when_shortcut_is_added(void) {
    TouchLayout layout, loaded;
    char path[96];
    snprintf(path, sizeof(path), "/tmp/wawictrl-layout-legacy-inputs-%ld.txt", (long)getpid());
    touch_layout_init_defaults(&layout);

    /* This old custom control occupies the new shortcut's factory position. */
    layout.controls[TOUCH_CONTROL_L].x = 17;
    layout.controls[TOUCH_CONTROL_L].y = 3;
    layout.templates[0][TOUCH_CONTROL_L].x = 17;
    layout.templates[0][TOUCH_CONTROL_L].y = 3;

    FILE *file = fopen(path, "w");
    assert(file != NULL);
    write_version8_layout(file, &layout);
    assert(fclose(file) == 0);

    assert(touch_layout_load(&loaded, path));
    assert(loaded.controls[TOUCH_CONTROL_L].x == 17);
    assert(loaded.controls[TOUCH_CONTROL_L].y == 3);
    assert(loaded.templates[0][TOUCH_CONTROL_L].x == 17);
    assert(loaded.templates[0][TOUCH_CONTROL_INPUT_SOURCES].visible == 0);
    assert(loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible == 0);
    (void)remove(path);
}

static void test_saved_template_is_unchanged_until_explicit_save(void) {
    TouchLayout layout, loaded;
    char path[96];
    snprintf(path, sizeof(path), "/tmp/wawictrl-layout-%ld.txt", (long)getpid());
    touch_layout_init_defaults(&layout);
    assert(touch_layout_save_template(&layout, 0, "Default"));
    const uint8_t savedMode = layout.templates[0][TOUCH_CONTROL_TOUCHPAD].mode;
    layout.controls[TOUCH_CONTROL_TOUCHPAD].mode = (uint8_t)((savedMode + 1u) & 3u);
    assert(touch_layout_save(&layout, path));
    assert(layout.templates[0][TOUCH_CONTROL_TOUCHPAD].mode == savedMode);

    touch_layout_init_defaults(&loaded);
    assert(touch_layout_load(&loaded, path));
    assert(loaded.controls[TOUCH_CONTROL_TOUCHPAD].mode != savedMode);
    assert(loaded.templates[0][TOUCH_CONTROL_TOUCHPAD].mode == savedMode);

    assert(touch_layout_save_template(&loaded, 0, "Default"));
    assert(loaded.templates[0][TOUCH_CONTROL_TOUCHPAD].mode == loaded.controls[TOUCH_CONTROL_TOUCHPAD].mode);
    (void)remove(path);
}

int main(void) {
    test_relative_drag();
    test_single_and_double_left_click();
    test_touch_drag_moves_cursor_without_click();
    test_fast_sweep_cannot_be_mistaken_for_a_click();
    test_slow_subthreshold_contact_remains_a_tap();
    test_tap_and_drag_holds_left_button_until_release();
    test_tap_and_drag_holds_right_button_until_release();
    test_second_tap_does_not_hold_button_until_drag_starts();
    test_right_click_zone_and_independent_disable();
    test_left_click_can_be_disabled_without_disabling_right_click_or_motion();
    test_hidden_touchpad_is_inactive();
    test_factory_default_shows_touchpad_next_to_right_stick();
    test_input_sources_control_emits_navigation_without_gamepad_input();
    test_input_sources_control_persists_in_layout_and_is_resizable();
    test_factory_macros_start_below_toolbar_and_old_saves_migrate();
    test_legacy_custom_layout_is_preserved_when_shortcut_is_added();
    test_saved_template_is_unchanged_until_explicit_save();
    puts("touch_layout: all tests passed");
    return 0;
}
