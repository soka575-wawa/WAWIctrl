#ifndef WAWICTRL_TOUCH_LAYOUT_H
#define WAWICTRL_TOUCH_LAYOUT_H

#include <stdbool.h>
#include <stdint.h>

#define TOUCH_LAYOUT_CONTROL_COUNT 13
#define TOUCH_LAYOUT_TEMPLATE_COUNT 4
#define TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH 24
#define TOUCH_LAYOUT_COLUMNS 40
#define TOUCH_LAYOUT_ROWS 30
#define TOUCH_LAYOUT_CELL_SIZE 8

typedef enum {
    TOUCH_CONTROL_RIGHT_STICK = 0,
    TOUCH_CONTROL_L2,
    TOUCH_CONTROL_R2,
    TOUCH_CONTROL_L3,
    TOUCH_CONTROL_R3,
    TOUCH_CONTROL_L,
    TOUCH_CONTROL_R,
    TOUCH_CONTROL_MACRO1,
    TOUCH_CONTROL_MACRO2,
    TOUCH_CONTROL_MACRO3,
    TOUCH_CONTROL_MACRO4,
    TOUCH_CONTROL_HOME,
    TOUCH_CONTROL_TOUCHPAD
} TouchControlId;

typedef enum {
    TOUCH_TRIGGER_ANALOG = 0,
    TOUCH_TRIGGER_DIGITAL = 1
} TouchTriggerMode;

typedef struct {
    uint8_t id;
    uint8_t visible;
    uint8_t x;
    uint8_t y;
    uint8_t w;
    uint8_t h;
    uint8_t mode;
    uint32_t buttonMask;
    uint8_t hold;
} TouchLayoutControl;

typedef struct {
    TouchLayoutControl controls[TOUCH_LAYOUT_CONTROL_COUNT];
    TouchLayoutControl templates[TOUCH_LAYOUT_TEMPLATE_COUNT][TOUCH_LAYOUT_CONTROL_COUNT];
    uint8_t templateOccupied[TOUCH_LAYOUT_TEMPLATE_COUNT];
    uint8_t activeTemplate;
    char templateNames[TOUCH_LAYOUT_TEMPLATE_COUNT][TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH];
    uint16_t holdMask;
    int8_t previousTouchControl;
    uint8_t touchpadCapturing;
    uint8_t touchpadMoved;
    uint8_t touchpadRightZone;
    uint8_t touchpadDragCandidate;
    uint8_t touchpadDragButton; /* 0 none, 1 left, 2 right */
    uint16_t touchpadStartX;
    uint16_t touchpadStartY;
    uint16_t touchpadLastX;
    uint16_t touchpadLastY;
    uint64_t touchpadStartMs;
    uint64_t touchpadLastSampleMs;
    uint8_t touchpadPendingClick;
    uint8_t touchpadPendingRight;
    uint8_t touchpadDoubleClickRemaining;
    uint8_t touchpadDoubleClickRight;
    uint64_t touchpadPendingClickDeadlineMs;
    uint64_t touchpadNextClickPulseMs;
} TouchLayout;

typedef struct {
    uint32_t buttons;
    uint8_t macroMask;
    int16_t rightStickX;
    int16_t rightStickY;
    bool rightStickActive;
    uint8_t leftTrigger;
    uint8_t rightTrigger;
    bool leftTriggerDigitalMode;
    bool rightTriggerDigitalMode;
    bool leftTriggerPressed;
    bool rightTriggerPressed;
    bool touchpadContact;
    int16_t mouseDx;
    int16_t mouseDy;
    bool mouseLeftClick;
    bool mouseRightClick;
    bool mouseLeftHeld;
    bool mouseRightHeld;
} TouchLayoutInput;

void touch_layout_init_defaults(TouchLayout *layout);
bool touch_layout_load(TouchLayout *layout, const char *path);
bool touch_layout_save(TouchLayout *layout, const char *path);
bool touch_layout_select_template(TouchLayout *layout, unsigned int slot);
bool touch_layout_save_template(TouchLayout *layout, unsigned int slot, const char *name);
bool touch_layout_rename_template(TouchLayout *layout, unsigned int slot, const char *name);

void touch_layout_cancel_touchpad(TouchLayout *layout);

void touch_layout_apply(
    TouchLayout *layout,
    bool active,
    uint16_t touchX,
    uint16_t touchY,
    uint64_t nowMs,
    TouchLayoutInput *output
);

#endif
