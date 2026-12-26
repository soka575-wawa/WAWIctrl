#include "stick_actions.h"

#include <math.h>
#include <string.h>

void stick_action_reset_runtime(StickActionRuntime *runtime) {
    if (runtime) memset(runtime, 0, sizeof(*runtime));
}

void stick_action_apply(
    const StickActionConfig *config,
    StickActionRuntime *runtime,
    int16_t stickX,
    int16_t stickY,
    uint64_t nowMs,
    StickActionOutput *output
) {
    if (!config || !runtime || !output) return;

    const unsigned int threshold = config->thresholdPercent < 1u
        ? 1u : (config->thresholdPercent > 100u ? 100u : config->thresholdPercent);
    const float radius = sqrtf((float)stickX * (float)stickX +
                               (float)stickY * (float)stickY);
    const bool inRange = radius >= (156.0f * (float)threshold / 100.0f);

    if (config->mode == STICK_ACTION_PULSE) {
        if (inRange && !runtime->wasInRange) {
            runtime->pulseUntilMs = nowMs + STICK_ACTION_PULSE_MS;
        }
    } else {
        runtime->pulseUntilMs = 0;
    }

    const bool active = config->mode == STICK_ACTION_PULSE
        ? nowMs < runtime->pulseUntilMs : inRange;
    runtime->wasInRange = inRange;

    if (!active || config->target > STICK_ACTION_TARGET_MAX) return;
    if (config->target <= 18u) {
        output->buttonMask |= (1u << config->target);
    } else if (config->target == 19u) {
        output->leftTriggerDigitalMode = true;
        output->leftTriggerPressed = true;
    } else if (config->target == 20u) {
        output->rightTriggerDigitalMode = true;
        output->rightTriggerPressed = true;
    }
}
