#include "motion_accel_calibration.h"

#include <assert.h>
#include <stdint.h>

static void test_initial_fallback_and_orientation_independence(void) {
    WawiAccelCalibration calibration;
    wawi_accel_calibration_init(&calibration, 512);
    assert(!wawi_accel_calibration_is_ready(&calibration));
    assert(wawi_accel_calibration_raw_per_g(&calibration) == 512);

    for (unsigned int i = 0; i < WAWI_ACCEL_CALIBRATION_SAMPLE_COUNT - 1; ++i) {
        assert(!wawi_accel_calibration_add_sample(&calibration, 400, 0, 0));
    }
    assert(!wawi_accel_calibration_is_ready(&calibration));

    /* The same gravity magnitude on a different axis must produce the same scale. */
    assert(wawi_accel_calibration_add_sample(&calibration, 0, 400, 0));
    assert(wawi_accel_calibration_is_ready(&calibration));
    assert(wawi_accel_calibration_raw_per_g(&calibration) == 400);
}

static void test_unstable_window_is_rejected_then_retried(void) {
    WawiAccelCalibration calibration;
    wawi_accel_calibration_init(&calibration, 512);

    for (unsigned int i = 0; i < 50; ++i) {
        assert(!wawi_accel_calibration_add_sample(&calibration, 400, 0, 0));
    }
    for (unsigned int i = 0; i < 50; ++i) {
        assert(!wawi_accel_calibration_add_sample(&calibration, 600, 0, 0));
    }

    assert(!wawi_accel_calibration_is_ready(&calibration));
    assert(wawi_accel_calibration_raw_per_g(&calibration) == 512);

    for (unsigned int i = 0; i < WAWI_ACCEL_CALIBRATION_SAMPLE_COUNT; ++i) {
        const int16_t x = (i & 1u) ? 0 : 600;
        const int16_t y = (i & 1u) ? 600 : 0;
        const bool ready = wawi_accel_calibration_add_sample(&calibration, x, y, 0);
        assert(ready == (i + 1u == WAWI_ACCEL_CALIBRATION_SAMPLE_COUNT));
    }

    assert(wawi_accel_calibration_is_ready(&calibration));
    assert(wawi_accel_calibration_raw_per_g(&calibration) == 600);
}

static void test_invalid_samples_reset_the_calibration_window(void) {
    WawiAccelCalibration calibration;
    wawi_accel_calibration_init(&calibration, 512);

    for (unsigned int i = 0; i < 50; ++i) {
        (void)wawi_accel_calibration_add_sample(&calibration, 500, 0, 0);
    }
    assert(!wawi_accel_calibration_add_sample(&calibration, 0, 0, 0));

    for (unsigned int i = 0; i < 100; ++i) {
        (void)wawi_accel_calibration_add_sample(&calibration, 500, 0, 0);
    }
    assert(wawi_accel_calibration_is_ready(&calibration));
    assert(wawi_accel_calibration_raw_per_g(&calibration) == 500);
}

int main(void) {
    test_initial_fallback_and_orientation_independence();
    test_unstable_window_is_rejected_then_retried();
    test_invalid_samples_reset_the_calibration_window();
    return 0;
}
