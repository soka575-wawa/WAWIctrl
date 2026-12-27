#include "touch_layout.h"

#include <math.h>
#include <stdio.h>
#include <string.h>

#define PROTOCOL_BUTTON_MASK 0x0FFFu
#define TOUCHPAD_DOUBLE_TAP_WINDOW_MS 240u
#define TOUCHPAD_CLICK_MAX_DURATION_MS 500u
#define TOUCHPAD_MOVE_DISTANCE_PX 5
#define TOUCHPAD_FAST_MOVE_MIN_PX 2.0f
#define TOUCHPAD_FAST_MOVE_MIN_SPEED_PX_PER_MS 0.18f

static const TouchLayoutControl *find_control(
    const TouchLayout *layout,
    uint8_t id
) {
    if (!layout || id >= TOUCH_LAYOUT_CONTROL_COUNT) return NULL;
    const TouchLayoutControl *control = &layout->controls[id];
    return control->id == id ? control : NULL;
}


static bool control_rectangles_overlap(
    const TouchLayoutControl *a,
    const TouchLayoutControl *b
) {
    if (!a || !b || !a->visible || !b->visible) return false;
    return (unsigned int)a->x < (unsigned int)b->x + b->w &&
           (unsigned int)b->x < (unsigned int)a->x + a->w &&
           (unsigned int)a->y < (unsigned int)b->y + b->h &&
           (unsigned int)b->y < (unsigned int)a->y + a->h;
}

static bool layout_has_visible_overlaps(const TouchLayout *layout) {
    if (!layout) return false;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        for (unsigned int j = i + 1; j < TOUCH_LAYOUT_CONTROL_COUNT; ++j) {
            if (control_rectangles_overlap(&layout->controls[i], &layout->controls[j])) {
                return true;
            }
        }
    }
    return false;
}

static bool repair_overlapping_layout(TouchLayout *layout) {
    if (!layout || !layout_has_visible_overlaps(layout)) return false;
    TouchLayout repaired;
    touch_layout_init_defaults(&repaired);
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        repaired.controls[i].visible = layout->controls[i].visible;
        repaired.controls[i].mode = layout->controls[i].mode;
        repaired.controls[i].buttonMask = layout->controls[i].buttonMask;
        repaired.controls[i].hold = layout->controls[i].hold;
    }
    *layout = repaired;
    return true;
}

static bool valid_control(const TouchLayoutControl *control, unsigned int expectedId) {
    if (!control) return false;
    if (control->id != expectedId || control->visible > 1 || control->hold > 1) return false;
    if (control->x >= TOUCH_LAYOUT_COLUMNS || control->y >= TOUCH_LAYOUT_ROWS) return false;
    if (control->w < 2 || control->h < 2) return false;
    if ((unsigned int)control->x + control->w > TOUCH_LAYOUT_COLUMNS) return false;
    if ((unsigned int)control->y + control->h > TOUCH_LAYOUT_ROWS) return false;
    if (control->id == TOUCH_CONTROL_TOUCHPAD) {
        if (control->mode > 3) return false;
    } else if (control->mode > TOUCH_TRIGGER_DIGITAL) return false;
    if (control->buttonMask & ~PROTOCOL_BUTTON_MASK) return false;
    return true;
}

void touch_layout_init_defaults(TouchLayout *layout) {
    if (!layout) return;

    memset(layout, 0, sizeof(*layout));

    static const TouchLayoutControl defaults[TOUCH_LAYOUT_CONTROL_COUNT] = {
        /* id, visible, x,  y,  w,  h, mode, button mask */
        { TOUCH_CONTROL_RIGHT_STICK, 1, 14, 11, 12, 12, 0, 0 },
        { TOUCH_CONTROL_L2,          1,  1,  8,  6, 15, 0, 0 },
        { TOUCH_CONTROL_R2,          1, 33,  8,  6, 15, 0, 0 },
        { TOUCH_CONTROL_L3,          1,  8, 25,  6,  4, 0, 0 },
        { TOUCH_CONTROL_R3,          1, 26, 25,  6,  4, 0, 0 },
        { TOUCH_CONTROL_L,           1,  1,  3,  6,  3, 0, 0 },
        { TOUCH_CONTROL_R,           1, 33,  3,  6,  3, 0, 0 },
        { TOUCH_CONTROL_MACRO1,      1, 10,  3,  6,  3, 0, 0x003 },
        { TOUCH_CONTROL_MACRO2,      1, 24,  3,  6,  3, 0, 0x00C },
        { TOUCH_CONTROL_MACRO3,      1, 10,  6,  6,  3, 0, 0x030 },
        { TOUCH_CONTROL_MACRO4,      1, 24,  6,  6,  3, 0, 0x0C0 },
        { TOUCH_CONTROL_HOME,        1, 17, 25,  6,  4, 0, 0 },
        { TOUCH_CONTROL_TOUCHPAD,    1,  8, 11,  6, 10, 3, 0 },
        /* Compact input-source glyph between the two macro buttons. */
        { TOUCH_CONTROL_INPUT_SOURCES, 1, 17, 3, 6, 3, 0, 0 }
    };

    memcpy(layout->controls, defaults, sizeof(defaults));
    memcpy(layout->templates[0], defaults, sizeof(defaults));
    layout->templateOccupied[0] = 1;
    layout->activeTemplate = 0;
    snprintf(layout->templateNames[0], TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH, "Default");

    /* Factory preset 2: remove L/R/M3/M4 and use digital L2/R2. */
    memcpy(layout->templates[1], defaults, sizeof(defaults));
    layout->templates[1][TOUCH_CONTROL_INPUT_SOURCES].visible = 0;
    layout->templates[1][TOUCH_CONTROL_L2].mode = TOUCH_TRIGGER_DIGITAL;
    layout->templates[1][TOUCH_CONTROL_R2].mode = TOUCH_TRIGGER_DIGITAL;
    layout->templates[1][TOUCH_CONTROL_L].visible = 0;
    layout->templates[1][TOUCH_CONTROL_R].visible = 0;
    layout->templates[1][TOUCH_CONTROL_MACRO3].visible = 0;
    layout->templates[1][TOUCH_CONTROL_MACRO4].visible = 0;
    layout->templateOccupied[1] = 1;
    snprintf(layout->templateNames[1], TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH, "Compact");
    snprintf(layout->templateNames[2], TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH, "Custom_3");
    snprintf(layout->templateNames[3], TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH, "Custom_4");
    layout->holdMask = 0;
    layout->previousTouchControl = -1;
    layout->touchpadCapturing = 0;
    layout->touchpadMoved = 0;
    layout->touchpadRightZone = 0;
    layout->touchpadDragCandidate = 0;
    layout->touchpadDragButton = 0;
    layout->touchpadPendingClick = 0;
}

static bool read_control(
    FILE *file,
    unsigned int expectedId,
    bool hasHold,
    TouchLayoutControl *control
) {
    unsigned int id, visible, x, y, w, h, mode, mask, hold = 0;
    int fields = hasHold
        ? fscanf(file, "%u %u %u %u %u %u %u %u %u",
                 &id, &visible, &x, &y, &w, &h, &mode, &mask, &hold)
        : fscanf(file, "%u %u %u %u %u %u %u %u",
                 &id, &visible, &x, &y, &w, &h, &mode, &mask);
    if (fields != (hasHold ? 9 : 8) ||
        id > 255 || visible > 255 || x > 255 || y > 255 ||
        w > 255 || h > 255 || mode > 255 || hold > 1) {
        return false;
    }

    *control = (TouchLayoutControl) {
        .id = (uint8_t)id,
        .visible = (uint8_t)visible,
        .x = (uint8_t)x,
        .y = (uint8_t)y,
        .w = (uint8_t)w,
        .h = (uint8_t)h,
        .mode = (uint8_t)mode,
        .buttonMask = (uint32_t)mask,
        .hold = (uint8_t)hold
    };
    return valid_control(control, expectedId);
}

static void copy_template_to_controls(TouchLayout *layout, unsigned int slot) {
    memcpy(layout->controls, layout->templates[slot], sizeof(layout->controls));
    layout->activeTemplate = (uint8_t)slot;
    layout->holdMask = 0;
    touch_layout_cancel_touchpad(layout);
}

static bool set_template_name(
    TouchLayout *layout,
    unsigned int slot,
    const char *name
) {
    if (!layout || slot >= TOUCH_LAYOUT_TEMPLATE_COUNT || !name || !name[0]) return false;
    size_t out = 0;
    for (size_t i = 0; name[i] && out + 1 < TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH; ++i) {
        unsigned char ch = (unsigned char)name[i];
        if (ch <= 32) ch = '_';
        if (ch < 33 || ch > 126 || ch == '/' || ch == '\\') continue;
        layout->templateNames[slot][out++] = (char)ch;
    }
    layout->templateNames[slot][out] = '\0';
    return out > 0;
}

bool touch_layout_select_template(TouchLayout *layout, unsigned int slot) {
    if (!layout || slot >= TOUCH_LAYOUT_TEMPLATE_COUNT || !layout->templateOccupied[slot]) {
        return false;
    }
    copy_template_to_controls(layout, slot);
    return true;
}

bool touch_layout_save_template(TouchLayout *layout, unsigned int slot, const char *name) {
    if (!layout || slot >= TOUCH_LAYOUT_TEMPLATE_COUNT) return false;
    if (!set_template_name(layout, slot, name)) return false;
    memcpy(layout->templates[slot], layout->controls, sizeof(layout->controls));
    layout->templateOccupied[slot] = 1;
    copy_template_to_controls(layout, slot);
    return true;
}

bool touch_layout_rename_template(TouchLayout *layout, unsigned int slot, const char *name) {
    if (!layout || slot >= TOUCH_LAYOUT_TEMPLATE_COUNT || !layout->templateOccupied[slot]) {
        return false;
    }
    return set_template_name(layout, slot, name);
}

static bool move_factory_macros_below_toolbar(TouchLayoutControl controls[TOUCH_LAYOUT_CONTROL_COUNT]) {
    static const struct {
        unsigned int id;
        uint8_t x;
        uint32_t buttonMask;
    } factoryMacros[] = {
        { TOUCH_CONTROL_MACRO1, 10, 0x003u },
        { TOUCH_CONTROL_MACRO2, 24, 0x00Cu }
    };
    bool changed = false;
    for (unsigned int i = 0; i < sizeof(factoryMacros) / sizeof(factoryMacros[0]); ++i) {
        TouchLayoutControl *control = &controls[factoryMacros[i].id];
        if (control->id == factoryMacros[i].id && control->visible &&
            control->x == factoryMacros[i].x && control->y == 2 &&
            control->w == 6 && control->h == 3 && control->mode == 0 &&
            control->buttonMask == factoryMacros[i].buttonMask && control->hold == 0) {
            control->y = 3;
            changed = true;
        }
    }
    return changed;
}

bool touch_layout_load(TouchLayout *layout, const char *path) {
    if (!layout || !path) return false;
    FILE *file = fopen(path, "r");
    if (!file) return false;

    unsigned int version = 0;
    if (fscanf(file, "WAWICTRL_LAYOUT %u", &version) != 1 ||
        version < 1 || version > 10) {
        fclose(file);
        return false;
    }

    TouchLayout loaded;
    touch_layout_init_defaults(&loaded);
    if (version < 10) {
        /* Do not let a newly added control collide with legacy user layouts
           while those layouts are being validated or repaired. */
        loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible = 0;
        for (unsigned int slot = 0; slot < TOUCH_LAYOUT_TEMPLATE_COUNT; ++slot) {
            loaded.templates[slot][TOUCH_CONTROL_INPUT_SOURCES].visible = 0;
        }
    }
    bool valid = true;
    bool repairedOverlaps = false;

    if (version >= 6) {
        unsigned int active = 0;
        if (fscanf(file, " ACTIVE %u", &active) != 1 ||
            active >= TOUCH_LAYOUT_TEMPLATE_COUNT) {
            fclose(file);
            return false;
        }
        loaded.activeTemplate = (uint8_t)active;

        if (version >= 8) {
            char marker[16] = "";
            if (fscanf(file, " %15s", marker) != 1 || strcmp(marker, "DRAFT") != 0) {
                fclose(file);
                return false;
            }
            const unsigned int draftControlCount = version >= 10
                ? TOUCH_LAYOUT_CONTROL_COUNT : TOUCH_LAYOUT_LEGACY_CONTROL_COUNT;
            for (unsigned int i = 0; i < draftControlCount; ++i) {
                if (!read_control(file, i, true, &loaded.controls[i])) {
                    fclose(file);
                    return false;
                }
            }
        }

        for (unsigned int slot = 0; slot < TOUCH_LAYOUT_TEMPLATE_COUNT && valid; ++slot) {
            unsigned int storedSlot = 0, occupied = 0;
            char name[TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH] = "";
            if (fscanf(file, " SLOT %u %u %23s", &storedSlot, &occupied, name) != 3 ||
                storedSlot != slot || occupied > 1) {
                valid = false;
                break;
            }

            loaded.templateOccupied[slot] = (uint8_t)occupied;
            if (!set_template_name(&loaded, slot, name)) {
                valid = false;
                break;
            }
            if (!occupied) continue;

            const unsigned int storedControlCount = version == 6
                ? TOUCH_LAYOUT_LEGACY_CONTROL_COUNT - 1u
                : (version >= 10 ? TOUCH_LAYOUT_CONTROL_COUNT
                                 : TOUCH_LAYOUT_LEGACY_CONTROL_COUNT);
            for (unsigned int i = 0; i < storedControlCount; ++i) {
                if (!read_control(file, i, true, &loaded.templates[slot][i])) {
                    valid = false;
                    break;
                }
            }

            if (valid && version == 6) {
                loaded.templates[slot][TOUCH_CONTROL_TOUCHPAD] =
                    (TouchLayoutControl){ TOUCH_CONTROL_TOUCHPAD, 1, 8, 11, 6, 10, 3, 0, 0 };
            }

            if (valid) {
                TouchLayout temp;
                touch_layout_init_defaults(&temp);
                memcpy(temp.controls, loaded.templates[slot], sizeof(temp.controls));
                if (repair_overlapping_layout(&temp)) {
                    memcpy(loaded.templates[slot], temp.controls, sizeof(temp.controls));
                    repairedOverlaps = true;
                }
            }
        }

        if (valid && loaded.templateOccupied[active]) {
            if (version < 8) {
                /* v6/v7 only persisted the selected layout, overwriting its template on edits.
                   Carry that last state forward as a separate draft. */
                copy_template_to_controls(&loaded, active);
                if (loaded.templateOccupied[0] &&
                    strcmp(loaded.templateNames[0], "Default") == 0 &&
                    !loaded.templates[0][TOUCH_CONTROL_TOUCHPAD].visible) {
                    loaded.templates[0][TOUCH_CONTROL_TOUCHPAD].visible = 1;
                }
                if (active == 0) {
                    memcpy(loaded.controls, loaded.templates[0], sizeof(loaded.controls));
                }
            }
        } else {
            valid = false;
        }
    } else {
        /* Legacy v1-v5 stored only one active layout. Keep it as slot 1 and
           retain the factory Compact preset in slot 2. */
        const unsigned int storedControlCount =
            version < 4 ? TOUCH_LAYOUT_LEGACY_CONTROL_COUNT - 2u
                        : TOUCH_LAYOUT_LEGACY_CONTROL_COUNT - 1u;
        for (unsigned int i = 0; i < storedControlCount; ++i) {
            if (!read_control(file, i, version >= 5, &loaded.controls[i])) {
                valid = false;
                break;
            }
        }

        if (valid && version == 1) {
            TouchLayoutControl *left = &loaded.controls[TOUCH_CONTROL_L2];
            TouchLayoutControl *right = &loaded.controls[TOUCH_CONTROL_R2];
            if (left->x == 1 && left->y == 1 && left->w == 7 && left->h == 4) {
                left->x = 1; left->y = 8; left->w = 6; left->h = 15;
            }
            if (right->x == 32 && right->y == 1 && right->w == 7 && right->h == 4) {
                right->x = 33; right->y = 8; right->w = 6; right->h = 15;
            }
        }

        if (valid) {
            repairedOverlaps = repair_overlapping_layout(&loaded);
            memcpy(loaded.templates[0], loaded.controls, sizeof(loaded.controls));
            loaded.templateOccupied[0] = 1;
            loaded.activeTemplate = 0;
            loaded.holdMask = 0;
            loaded.previousTouchControl = -1;
        }
    }

    fclose(file);
    if (!valid) return false;

    bool repairedFactoryMacros = false;
    if (version < 9) {
        if (loaded.templateOccupied[0] &&
            strcmp(loaded.templateNames[0], "Default") == 0) {
            repairedFactoryMacros |= move_factory_macros_below_toolbar(loaded.templates[0]);
        }
        if (loaded.templateOccupied[1] &&
            strcmp(loaded.templateNames[1], "Compact") == 0) {
            repairedFactoryMacros |= move_factory_macros_below_toolbar(loaded.templates[1]);
        }
        if (loaded.activeTemplate < TOUCH_LAYOUT_TEMPLATE_COUNT) {
            const char *activeName = loaded.templateNames[loaded.activeTemplate];
            if ((loaded.activeTemplate == 0 && strcmp(activeName, "Default") == 0) ||
                (loaded.activeTemplate == 1 && strcmp(activeName, "Compact") == 0)) {
                repairedFactoryMacros |= move_factory_macros_below_toolbar(loaded.controls);
            }
        }
    }

    /*
     * v1-v9 files predate the input-source shortcut. Add it only to the
     * factory Default preset, provided its old custom geometry leaves room.
     * Never let a newly introduced default control invalidate a user's
     * existing layout or overlap a custom arrangement.
     */
    if (version < 10) {
        TouchLayoutControl *shortcut = &loaded.templates[0][TOUCH_CONTROL_INPUT_SOURCES];
        bool defaultPreset = loaded.templateOccupied[0] &&
            strcmp(loaded.templateNames[0], "Default") == 0;
        shortcut->visible = defaultPreset ? 1u : 0u;
        if (defaultPreset) {
            for (unsigned int i = 0; i < TOUCH_LAYOUT_LEGACY_CONTROL_COUNT; ++i) {
                if (control_rectangles_overlap(shortcut, &loaded.templates[0][i])) {
                    shortcut->visible = 0;
                    break;
                }
            }
        }
        if (loaded.activeTemplate == 0 && defaultPreset) {
            loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible = shortcut->visible;
            if (loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible) {
                for (unsigned int i = 0; i < TOUCH_LAYOUT_LEGACY_CONTROL_COUNT; ++i) {
                    if (control_rectangles_overlap(
                            &loaded.controls[TOUCH_CONTROL_INPUT_SOURCES],
                            &loaded.controls[i])) {
                        loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible = 0;
                        break;
                    }
                }
            }
        } else {
            loaded.controls[TOUCH_CONTROL_INPUT_SOURCES].visible = 0;
        }
    }

    *layout = loaded;
    if (version != 10 || repairedOverlaps || repairedFactoryMacros) {
        (void)touch_layout_save(layout, path);
    }
    return true;
}

bool touch_layout_save(TouchLayout *layout, const char *path) {
    if (!layout || !path || layout->activeTemplate >= TOUCH_LAYOUT_TEMPLATE_COUNT ||
        !layout->templateOccupied[layout->activeTemplate]) return false;

    /* The editor state is a draft. Saved templates change only on explicit Save. */
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        if (!valid_control(&layout->controls[i], i)) return false;
    }
    for (unsigned int slot = 0; slot < TOUCH_LAYOUT_TEMPLATE_COUNT; ++slot) {
        if (!layout->templateOccupied[slot]) continue;
        for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
            if (!valid_control(&layout->templates[slot][i], i)) return false;
        }
    }

    FILE *file = fopen(path, "w");
    if (!file) return false;
    bool ok = fprintf(file, "WAWICTRL_LAYOUT 10\nACTIVE %u\nDRAFT\n",
                      (unsigned int)layout->activeTemplate) > 0;
    for (unsigned int i = 0; ok && i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        const TouchLayoutControl *control = &layout->controls[i];
        ok = fprintf(file, "%u %u %u %u %u %u %u %u %u\n",
                     (unsigned int)control->id,
                     (unsigned int)control->visible,
                     (unsigned int)control->x,
                     (unsigned int)control->y,
                     (unsigned int)control->w,
                     (unsigned int)control->h,
                     (unsigned int)control->mode,
                     (unsigned int)control->buttonMask,
                     (unsigned int)control->hold) > 0;
    }
    for (unsigned int slot = 0; ok && slot < TOUCH_LAYOUT_TEMPLATE_COUNT; ++slot) {
        const char *name = layout->templateNames[slot][0]
            ? layout->templateNames[slot] : "Custom";
        ok = fprintf(file, "SLOT %u %u %s\n", slot,
                     (unsigned int)layout->templateOccupied[slot], name) > 0;
        if (!layout->templateOccupied[slot]) continue;

        for (unsigned int i = 0; ok && i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
            const TouchLayoutControl *control = &layout->templates[slot][i];
            ok = fprintf(file, "%u %u %u %u %u %u %u %u %u\n",
                         (unsigned int)control->id,
                         (unsigned int)control->visible,
                         (unsigned int)control->x,
                         (unsigned int)control->y,
                         (unsigned int)control->w,
                         (unsigned int)control->h,
                         (unsigned int)control->mode,
                         (unsigned int)control->buttonMask,
                         (unsigned int)control->hold) > 0;
        }
    }

    if (fclose(file) != 0) ok = false;
    return ok;
}

static void right_stick_geometry(
    const TouchLayoutControl *control,
    float *centerX,
    float *centerY,
    float *radius
) {
    float left = (float)control->x * TOUCH_LAYOUT_CELL_SIZE;
    float top = (float)control->y * TOUCH_LAYOUT_CELL_SIZE;
    float width = (float)control->w * TOUCH_LAYOUT_CELL_SIZE;
    float height = (float)control->h * TOUCH_LAYOUT_CELL_SIZE;
    *centerX = left + width * 0.5f;
    *centerY = top + height * 0.5f;
    *radius = fminf(width, height) * 0.5f;
}

static bool contains_touch(
    const TouchLayoutControl *control,
    uint16_t touchX,
    uint16_t touchY
) {
    float left = (float)control->x * TOUCH_LAYOUT_CELL_SIZE;
    float top = (float)control->y * TOUCH_LAYOUT_CELL_SIZE;
    float width = (float)control->w * TOUCH_LAYOUT_CELL_SIZE;
    float height = (float)control->h * TOUCH_LAYOUT_CELL_SIZE;

    if (control->id == TOUCH_CONTROL_RIGHT_STICK) {
        float centerX, centerY, radius;
        right_stick_geometry(control, &centerX, &centerY, &radius);
        float dx = (float)touchX - centerX;
        float dy = (float)touchY - centerY;
        /* Margen de captura para que el stick no pierda contacto al rozar el borde. */
        float captureRadius = radius * 1.15f;
        return radius > 0.0f &&
               dx * dx + dy * dy <= captureRadius * captureRadius;
    }
    return touchX >= left && touchX < left + width &&
           touchY >= top && touchY < top + height;
}

static uint8_t trigger_pressure(
    const TouchLayoutControl *control,
    uint16_t touchY
) {
    unsigned int top = control->y * TOUCH_LAYOUT_CELL_SIZE;
    unsigned int bottom = (control->y + control->h) * TOUCH_LAYOUT_CELL_SIZE;
    unsigned int height = bottom - top;

    if (height <= 1 || touchY < top || touchY >= bottom) return 0;

    unsigned int offset = bottom - 1u - touchY;
    return (uint8_t)((offset * 255u) / (height - 1u));
}

void touch_layout_cancel_touchpad(TouchLayout *layout) {
    if (!layout) return;
    layout->touchpadCapturing = 0;
    layout->touchpadMoved = 0;
    layout->touchpadRightZone = 0;
    layout->touchpadDragCandidate = 0;
    layout->touchpadDragButton = 0;
    layout->touchpadStartMs = 0;
    layout->touchpadLastSampleMs = 0;
    layout->touchpadPendingClick = 0;
    layout->touchpadPendingRight = 0;
    layout->touchpadPendingClickDeadlineMs = 0;
    layout->previousTouchControl = -1;
}

static void touchpad_emit_click(TouchLayoutInput *output, bool right) {
    if (right) output->mouseRightClick = true;
    else output->mouseLeftClick = true;
}

void touch_layout_apply(
    TouchLayout *layout,
    bool active,
    uint16_t touchX,
    uint16_t touchY,
    uint64_t nowMs,
    TouchLayoutInput *output
) {
    if (!output) return;
    memset(output, 0, sizeof(*output));
    if (!layout) return;

    const TouchLayoutControl *l2 = find_control(layout, TOUCH_CONTROL_L2);
    const TouchLayoutControl *r2 = find_control(layout, TOUCH_CONTROL_R2);
    output->leftTriggerDigitalMode = l2 && l2->mode == TOUCH_TRIGGER_DIGITAL;
    output->rightTriggerDigitalMode = r2 && r2->mode == TOUCH_TRIGGER_DIGITAL;

    int touchedControl = -1;
    if (active && layout->touchpadCapturing) {
        touchedControl = TOUCH_CONTROL_TOUCHPAD;
    } else if (active) {
        /* Keep the existing deterministic priority for the single 3DS touch point. */
        for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
            const TouchLayoutControl *control = &layout->controls[i];
            if (control->visible && contains_touch(control, touchX, touchY)) {
                touchedControl = (int)i;
                break;
            }
        }
    }

    TouchLayoutControl *touchpad = &layout->controls[TOUCH_CONTROL_TOUCHPAD];
    if (active && touchedControl == TOUCH_CONTROL_TOUCHPAD) {
        if (!layout->touchpadCapturing) {
            const unsigned int bottom = (touchpad->y + touchpad->h) * TOUCH_LAYOUT_CELL_SIZE;
            unsigned int rightZoneHeight = (touchpad->h * TOUCH_LAYOUT_CELL_SIZE) / 5u;
            if (rightZoneHeight < 12u) rightZoneHeight = 12u;
            const uint8_t rightZone = (uint8_t)(touchY >= bottom - rightZoneHeight);
            const bool isSecondTap = layout->touchpadPendingClick &&
                layout->touchpadPendingRight == rightZone &&
                nowMs <= layout->touchpadPendingClickDeadlineMs;

            /* The previous tap already clicked; this only decides double-tap/drag. */
            if (layout->touchpadPendingClick && !isSecondTap) {
                layout->touchpadPendingClick = 0;
            }

            layout->touchpadCapturing = 1;
            layout->touchpadMoved = 0;
            layout->touchpadRightZone = rightZone;
            layout->touchpadDragCandidate = isSecondTap ? 1u : 0u;
            layout->touchpadDragButton = 0;
            layout->touchpadStartX = touchX;
            layout->touchpadStartY = touchY;
            layout->touchpadLastX = touchX;
            layout->touchpadLastY = touchY;
            layout->touchpadStartMs = nowMs;
            layout->touchpadLastSampleMs = nowMs;
        } else {
            const int stepDx = (int)touchX - (int)layout->touchpadLastX;
            const int stepDy = (int)touchY - (int)layout->touchpadLastY;
            const int fromStartX = (int)touchX - (int)layout->touchpadStartX;
            const int fromStartY = (int)touchY - (int)layout->touchpadStartY;
            const uint64_t elapsedMs = nowMs >= layout->touchpadLastSampleMs
                ? nowMs - layout->touchpadLastSampleMs : 0u;
            const int distanceSquared = fromStartX * fromStartX + fromStartY * fromStartY;
            const float stepDistance = sqrtf((float)(stepDx * stepDx + stepDy * stepDy));
            const bool distanceThresholdReached =
                distanceSquared >= TOUCHPAD_MOVE_DISTANCE_PX * TOUCHPAD_MOVE_DISTANCE_PX;
            const bool fastMovement =
                elapsedMs > 0u &&
                stepDistance >= TOUCHPAD_FAST_MOVE_MIN_PX &&
                stepDistance / (float)elapsedMs >= TOUCHPAD_FAST_MOVE_MIN_SPEED_PX_PER_MS;

            if (!layout->touchpadMoved && (distanceThresholdReached || fastMovement)) {
                /*
                 * A normal touch-drag only moves the pointer. It never clicks.
                 * A second tap becomes a held drag, with button-down before
                 * the first pointer delta is delivered to the receiver.
                 */
                layout->touchpadMoved = 1;
                output->mouseDx = (int16_t)fromStartX;
                output->mouseDy = (int16_t)fromStartY;

                if (layout->touchpadDragCandidate) {
                    const bool clickEnabled = layout->touchpadRightZone
                        ? (touchpad->mode & 2u) != 0
                        : (touchpad->mode & 1u) != 0;
                    layout->touchpadPendingClick = 0;
                    if (clickEnabled) {
                        layout->touchpadDragButton =
                            layout->touchpadRightZone ? 2u : 1u;
                    }
                }
            } else if (layout->touchpadMoved) {
                output->mouseDx = (int16_t)stepDx;
                output->mouseDy = (int16_t)stepDy;
            }

            layout->touchpadLastX = touchX;
            layout->touchpadLastY = touchY;
            layout->touchpadLastSampleMs = nowMs;
        }

        output->touchpadContact = true;
        output->mouseLeftHeld = layout->touchpadDragButton == 1u;
        output->mouseRightHeld = layout->touchpadDragButton == 2u;
    } else if (!active && layout->touchpadCapturing) {
        const uint64_t duration = nowMs >= layout->touchpadStartMs
            ? nowMs - layout->touchpadStartMs : 0u;
        const bool wasDragging = layout->touchpadDragButton != 0;
        const bool wasSecondTap = layout->touchpadDragCandidate != 0;
        const bool right = layout->touchpadRightZone != 0;
        const bool clickEnabled = right
            ? (touchpad->mode & 2u) != 0
            : (touchpad->mode & 1u) != 0;

        if (wasDragging) {
            /* The held flag goes low in this release packet; no click pulse. */
            layout->touchpadPendingClick = 0;
        } else if (!layout->touchpadMoved && clickEnabled &&
                   duration <= TOUCHPAD_CLICK_MAX_DURATION_MS) {
            /* The first tap clicks immediately; a second tap may click or drag. */
            touchpad_emit_click(output, right);
            if (wasSecondTap) {
                layout->touchpadPendingClick = 0;
            } else {
                layout->touchpadPendingClick = 1;
                layout->touchpadPendingRight = (uint8_t)right;
                layout->touchpadPendingClickDeadlineMs =
                    nowMs + TOUCHPAD_DOUBLE_TAP_WINDOW_MS;
            }
        } else if (wasSecondTap || layout->touchpadMoved) {
            /* Long second press or movement must not become a click. */
            layout->touchpadPendingClick = 0;
        }

        layout->touchpadCapturing = 0;
        layout->touchpadMoved = 0;
        layout->touchpadRightZone = 0;
        layout->touchpadDragCandidate = 0;
        layout->touchpadDragButton = 0;
        layout->touchpadLastSampleMs = 0;
    }

    /* This is only an arming window for tap-and-drag, not a delayed click. */
    if (layout->touchpadPendingClick && !layout->touchpadDragCandidate &&
        nowMs > layout->touchpadPendingClickDeadlineMs) {
        layout->touchpadPendingClick = 0;
    }

    if (touchedControl != layout->previousTouchControl && touchedControl >= 0) {
        const TouchLayoutControl *pressed = &layout->controls[touchedControl];
        const bool digitalTrigger =
            (pressed->id == TOUCH_CONTROL_L2 || pressed->id == TOUCH_CONTROL_R2) &&
            pressed->mode == TOUCH_TRIGGER_DIGITAL;
        const bool canLatch = pressed->id != TOUCH_CONTROL_RIGHT_STICK &&
            pressed->id != TOUCH_CONTROL_TOUCHPAD &&
            pressed->id != TOUCH_CONTROL_INPUT_SOURCES &&
            (pressed->id != TOUCH_CONTROL_L2 && pressed->id != TOUCH_CONTROL_R2
                ? true : digitalTrigger);
        if (pressed->hold && canLatch) {
            layout->holdMask ^= (uint16_t)(1u << touchedControl);
        }
    }
    layout->previousTouchControl = (int8_t)touchedControl;

    if (active && touchedControl == TOUCH_CONTROL_INPUT_SOURCES) {
        output->openInputSources = true;
    }

    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        const TouchLayoutControl *control = &layout->controls[i];
        const uint16_t bit = (uint16_t)(1u << i);
        const bool digitalTrigger =
            (control->id == TOUCH_CONTROL_L2 || control->id == TOUCH_CONTROL_R2) &&
            control->mode == TOUCH_TRIGGER_DIGITAL;
        const bool canLatch = control->id != TOUCH_CONTROL_RIGHT_STICK &&
            control->id != TOUCH_CONTROL_TOUCHPAD &&
            control->id != TOUCH_CONTROL_INPUT_SOURCES &&
            (control->id != TOUCH_CONTROL_L2 && control->id != TOUCH_CONTROL_R2
                ? true : digitalTrigger);
        const bool latchEnabled = control->hold && canLatch;

        if (!control->visible || !latchEnabled) {
            layout->holdMask &= (uint16_t)~bit;
        }

        const bool pressed = latchEnabled
            ? (layout->holdMask & bit) != 0
            : ((int)i == touchedControl);
        if (!control->visible || !pressed) continue;

        switch (control->id) {
            case TOUCH_CONTROL_RIGHT_STICK: {
                if (!active || (int)i != touchedControl) break;
                float centerX, centerY, radius;
                right_stick_geometry(control, &centerX, &centerY, &radius);
                if (radius <= 0.0f) break;

                float nx = ((float)touchX - centerX) / radius;
                float ny = ((float)touchY - centerY) / radius;
                float magnitude = sqrtf(nx * nx + ny * ny);
                if (magnitude > 1.0f) {
                    nx /= magnitude;
                    ny /= magnitude;
                }
                output->rightStickX = (int16_t)(nx * 156.0f);
                output->rightStickY = (int16_t)(-ny * 156.0f);
                output->rightStickActive = true;
                break;
            }

            case TOUCH_CONTROL_L2:
                if (control->mode == TOUCH_TRIGGER_DIGITAL) {
                    output->leftTriggerPressed = true;
                } else if (active && (int)i == touchedControl) {
                    output->leftTrigger = trigger_pressure(control, touchY);
                }
                break;

            case TOUCH_CONTROL_R2:
                if (control->mode == TOUCH_TRIGGER_DIGITAL) {
                    output->rightTriggerPressed = true;
                } else if (active && (int)i == touchedControl) {
                    output->rightTrigger = trigger_pressure(control, touchY);
                }
                break;

            case TOUCH_CONTROL_L3:
                output->buttons |= (1u << 12);
                break;
            case TOUCH_CONTROL_R3:
                output->buttons |= (1u << 13);
                break;
            case TOUCH_CONTROL_HOME:
                output->buttons |= (1u << 18);
                break;
            case TOUCH_CONTROL_L:
                output->buttons |= (1u << 4);
                break;
            case TOUCH_CONTROL_R:
                output->buttons |= (1u << 5);
                break;
            case TOUCH_CONTROL_MACRO1:
            case TOUCH_CONTROL_MACRO2:
            case TOUCH_CONTROL_MACRO3:
            case TOUCH_CONTROL_MACRO4:
                output->buttons |= control->buttonMask & PROTOCOL_BUTTON_MASK;
                output->macroMask |= (uint8_t)(1u << (control->id - TOUCH_CONTROL_MACRO1));
                break;
            default:
                break;
        }
    }
}
