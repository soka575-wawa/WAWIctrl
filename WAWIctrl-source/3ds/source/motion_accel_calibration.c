#include "motion_accel_calibration.h"

#include <math.h>
#include <stddef.h>

#define ACCEL_CALIBRATION_MIN_RAW 32.0
#define ACCEL_CALIBRATION_MAX_RAW 16000.0
#define ACCEL_CALIBRATION_MAX_COEFFICIENT_OF_VARIATION 0.10

static void reset_window(WawiAccelCalibration *calibration) {
    calibration->magnitude_sum = 0.0;
    calibration->magnitude_squared_sum = 0.0;
    calibration->sample_count = 0;
}

void wawi_accel_calibration_init(
    WawiAccelCalibration *calibration,
    uint16_t fallback_raw_per_g
) {
    if (calibration == NULL) return;
    calibration->magnitude_sum = 0.0;
    calibration->magnitude_squared_sum = 0.0;
    calibration->sample_count = 0;
    __atomic_store_n(
        &calibration->raw_per_g,
        fallback_raw_per_g > 0 ? fallback_raw_per_g : 512u,
        __ATOMIC_RELAXED
    );
    __atomic_store_n(&calibration->calibrated, false, __ATOMIC_RELEASE);
}

bool wawi_accel_calibration_add_sample(
    WawiAccelCalibration *calibration,
    int16_t x,
    int16_t y,
    int16_t z
) {
    if (calibration == NULL) return false;
    if (__atomic_load_n(&calibration->calibrated, __ATOMIC_ACQUIRE)) return true;

    const double dx = (double)x;
    const double dy = (double)y;
    const double dz = (double)z;
    const double magnitude = sqrt(dx * dx + dy * dy + dz * dz);

    if (!isfinite(magnitude) ||
        magnitude < ACCEL_CALIBRATION_MIN_RAW ||
        magnitude > ACCEL_CALIBRATION_MAX_RAW) {
        reset_window(calibration);
        return false;
    }

    calibration->magnitude_sum += magnitude;
    calibration->magnitude_squared_sum += magnitude * magnitude;
    calibration->sample_count++;
    if (calibration->sample_count < WAWI_ACCEL_CALIBRATION_SAMPLE_COUNT) {
        return false;
    }

    const double count = (double)calibration->sample_count;
    const double mean = calibration->magnitude_sum / count;
    double variance = calibration->magnitude_squared_sum / count - mean * mean;
    if (variance < 0.0) variance = 0.0;
    const double standard_deviation = sqrt(variance);
    const double coefficient_of_variation =
        mean > 0.0 ? standard_deviation / mean : 1.0;

    reset_window(calibration);

    if (!isfinite(mean) || !isfinite(coefficient_of_variation) ||
        mean < ACCEL_CALIBRATION_MIN_RAW ||
        mean > ACCEL_CALIBRATION_MAX_RAW ||
        coefficient_of_variation > ACCEL_CALIBRATION_MAX_COEFFICIENT_OF_VARIATION) {
        return false;
    }

    const long raw_per_g = lround(mean);
    if (raw_per_g <= 0 || raw_per_g > UINT16_MAX) return false;

    __atomic_store_n(
        &calibration->raw_per_g, (uint16_t)raw_per_g, __ATOMIC_RELAXED
    );
    __atomic_store_n(&calibration->calibrated, true, __ATOMIC_RELEASE);
    return true;
}

bool wawi_accel_calibration_is_ready(const WawiAccelCalibration *calibration) {
    return calibration != NULL &&
        __atomic_load_n(&calibration->calibrated, __ATOMIC_ACQUIRE);
}

uint16_t wawi_accel_calibration_raw_per_g(const WawiAccelCalibration *calibration) {
    if (calibration == NULL) return 512u;
    const uint16_t scale = __atomic_load_n(
        &calibration->raw_per_g, __ATOMIC_RELAXED
    );
    return scale > 0 ? scale : 512u;
}
