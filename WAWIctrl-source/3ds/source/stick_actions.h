#ifndef WAWICTRL_STICK_ACTIONS_H
#define WAWICTRL_STICK_ACTIONS_H

#include <stdbool.h>
#include <stdint.h>

#define STICK_ACTION_NONE 21u
#define STICK_ACTION_TARGET_MAX 20u
#define STICK_ACTION_PULSE_MS 120u

typedef enum {
    STICK_ACTION_HOLD = 0,
    STICK_ACTION_PULSE = 1
} StickActionMode;

typedef struct {
    uint8_t target;
    uint8_t thresholdPercent;
    uint8_t mode;
} StickActionConfig;

typedef struct {
    bool wasInRange;
    uint64_t pulseUntilMs;
} StickActionRuntime;

typedef struct {
    uint32_t buttonMask;
    bool leftTriggerDigitalMode;
    bool leftTriggerPressed;
    bool rightTriggerDigitalMode;
    bool rightTriggerPressed;
} StickActionOutput;

void stick_action_reset_runtime(StickActionRuntime *runtime);
void stick_action_apply(
    const StickActionConfig *config,
    StickActionRuntime *runtime,
    int16_t stickX,
    int16_t stickY,
    uint64_t nowMs,
    StickActionOutput *output
);

#endif
