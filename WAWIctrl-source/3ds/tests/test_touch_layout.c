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
    touch(&layout, true, 100, 100, 100, &out);
    touch(&layout, false, 100, 100, 110, &out);
    assert(!out.mouseLeftClick);
    touch(&layout, false, 100, 100, 351, &out);
    assert(out.mouseLeftClick);

    touch(&layout, true, 100, 100, 500, &out);
    touch(&layout, false, 100, 100, 510, &out);
    touch(&layout, true, 100, 100, 600, &out);
    touch(&layout, false, 100, 100, 610, &out);
    assert(out.mouseLeftClick);
    touch(&layout, false, 100, 100, 660, &out);
    assert(out.mouseLeftClick);
}

static void test_right_click_zone_and_independent_disable(void) {
    TouchLayout layout; TouchLayoutInput out;
    prepare(&layout);
    touch(&layout, true, 100, 150, 100, &out);
    touch(&layout, false, 100, 150, 110, &out);
    touch(&layout, false, 100, 150, 351, &out);
    assert(out.mouseRightClick && !out.mouseLeftClick);

    layout.controls[TOUCH_CONTROL_TOUCHPAD].mode = 1; /* left click only */
    touch(&layout, true, 100, 150, 500, &out);
    touch(&layout, false, 100, 150, 510, &out);
    touch(&layout, false, 100, 150, 751, &out);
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
    touch(&layout, false, 100, 150, 751, &out);
    assert(out.mouseRightClick && !out.mouseLeftClick);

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
    assert(pad->visible == 1);
    assert((unsigned int)pad->x + pad->w == stick->x);
    assert(pad->y == stick->y);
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
    test_right_click_zone_and_independent_disable();
    test_left_click_can_be_disabled_without_disabling_right_click_or_motion();
    test_hidden_touchpad_is_inactive();
    test_factory_default_shows_touchpad_next_to_right_stick();
    test_saved_template_is_unchanged_until_explicit_save();
    puts("touch_layout: all tests passed");
    return 0;
}
