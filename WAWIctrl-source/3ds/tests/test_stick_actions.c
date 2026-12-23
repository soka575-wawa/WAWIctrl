#include "stick_actions.h"

#include <assert.h>
#include <stdio.h>

static StickActionConfig action(uint8_t target, uint8_t threshold, uint8_t mode) {
    StickActionConfig config = { target, threshold, mode };
    return config;
}

static void test_hold_uses_radial_threshold_in_all_directions(void) {
    StickActionConfig config = action(0, 50, STICK_ACTION_HOLD);
    StickActionRuntime runtime = {0};
    StickActionOutput output = {0};

    stick_action_apply(&config, &runtime, 70, 0, 10, &output);
    assert(output.buttonMask == 0);
    stick_action_apply(&config, &runtime, 78, 0, 20, &output);
    assert(output.buttonMask == 1u);
    output.buttonMask = 0;
    stick_action_apply(&config, &runtime, 55, 55, 30, &output);
    assert(output.buttonMask == 1u);
    output.buttonMask = 0;
    stick_action_apply(&config, &runtime, 0, -100, 40, &output);
    assert(output.buttonMask == 1u);
    output.buttonMask = 0;
    stick_action_apply(&config, &runtime, 20, 10, 50, &output);
    assert(output.buttonMask == 0);
}

static void test_pulse_fires_once_per_threshold_entry(void) {
    StickActionConfig config = action(1, 50, STICK_ACTION_PULSE);
    StickActionRuntime runtime = {0};
    StickActionOutput output = {0};

    stick_action_apply(&config, &runtime, 0, 0, 0, &output);
    stick_action_apply(&config, &runtime, 100, 0, 10, &output);
    assert(output.buttonMask == (1u << 1));
    output.buttonMask = 0;
    stick_action_apply(&config, &runtime, 120, 0, 50, &output);
    assert(output.buttonMask == (1u << 1));
    output.buttonMask = 0;
    stick_action_apply(&config, &runtime, 120, 0, 131, &output);
    assert(output.buttonMask == 0);

    stick_action_apply(&config, &runtime, 0, 0, 140, &output);
    stick_action_apply(&config, &runtime, 100, 0, 150, &output);
    assert(output.buttonMask == (1u << 1));
}

static void test_trigger_targets_are_digital_and_independent(void) {
    StickActionConfig left = action(19, 50, STICK_ACTION_HOLD);
    StickActionConfig right = action(20, 70, STICK_ACTION_HOLD);
    StickActionRuntime leftRuntime = {0}, rightRuntime = {0};
    StickActionOutput output = {0};

    stick_action_apply(&left, &leftRuntime, 90, 0, 10, &output);
    stick_action_apply(&right, &rightRuntime, 0, -120, 10, &output);
    assert(output.leftTriggerDigitalMode && output.leftTriggerPressed);
    assert(output.rightTriggerDigitalMode && output.rightTriggerPressed);

    output = (StickActionOutput){0};
    stick_action_apply(&left, &leftRuntime, 0, 0, 20, &output);
    stick_action_apply(&right, &rightRuntime, 0, 0, 20, &output);
    assert(!output.leftTriggerPressed && !output.rightTriggerPressed);
}

static void test_none_target_and_runtime_reset(void) {
    StickActionConfig config = action(STICK_ACTION_NONE, 50, STICK_ACTION_PULSE);
    StickActionRuntime runtime = {0};
    StickActionOutput output = {0};

    stick_action_apply(&config, &runtime, 100, 0, 10, &output);
    assert(output.buttonMask == 0);
    assert(runtime.wasInRange);
    stick_action_reset_runtime(&runtime);
    assert(!runtime.wasInRange && runtime.pulseUntilMs == 0);
}

int main(void) {
    test_hold_uses_radial_threshold_in_all_directions();
    test_pulse_fires_once_per_threshold_entry();
    test_trigger_targets_are_digital_and_independent();
    test_none_target_and_runtime_reset();
    puts("stick_actions: all tests passed");
    return 0;
}
