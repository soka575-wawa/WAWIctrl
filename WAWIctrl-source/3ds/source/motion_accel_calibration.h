#ifndef WAWICTRL_MOTION_ACCEL_CALIBRATION_H
#define WAWICTRL_MOTION_ACCEL_CALIBRATION_H

#include <stdbool.h>
#include <stdint.h>

#define WAWI_ACCEL_CALIBRATION_SAMPLE_COUNT 100u

typedef struct {
    double magnitude_sum;
    double magnitude_squared_sum;
    uint32_t sample_count;
    volatile uint16_t raw_per_g;
    volatile bool calibrated;
} WawiAccelCalibration;

/* Initialize with a nonzero fallback scale for protocol metadata. */
void wawi_accel_calibration_init(
    WawiAccelCalibration *calibration,
    uint16_t fallback_raw_per_g
);

/*
 * Accumulate one stationary accelerometer sample.
 * Returns true when a stable raw-counts-per-g estimate is available.
 * Calibration samples themselves must not be forwarded to consumers.
 */
bool wawi_accel_calibration_add_sample(
    WawiAccelCalibration *calibration,
    int16_t x,
    int16_t y,
    int16_t z
);

bool wawi_accel_calibration_is_ready(const WawiAccelCalibration *calibration);
uint16_t wawi_accel_calibration_raw_per_g(const WawiAccelCalibration *calibration);

#endif
