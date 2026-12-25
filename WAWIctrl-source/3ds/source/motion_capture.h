#ifndef WAWICTRL_MOTION_CAPTURE_H
#define WAWICTRL_MOTION_CAPTURE_H

#include <3ds.h>
#include "motion_protocol.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define WAWI_MOTION_QUEUE_CAPACITY 256u
typedef struct {
    WawiMotionSample queue[WAWI_MOTION_QUEUE_CAPACITY];
    volatile uint32_t queue_head;
    volatile uint32_t queue_tail;
    volatile uint32_t dropped_samples;
    volatile uint32_t estimated_ring_overruns;
    volatile bool stop_requested;
    Thread worker;
    bool worker_started;
    bool accelerometer_enabled;
    bool gyroscope_enabled;
    volatile bool accel_calibrated;
    volatile uint16_t accel_raw_per_g;
    bool gyro_calibrated;
    float gyro_raw_per_dps;

    uint32_t accel_last_index;
    uint32_t gyro_last_index;
    uint64_t accel_last_index0_tick;
    uint64_t gyro_last_index0_tick;
    uint64_t accel_sample_period_ticks;
    uint64_t gyro_sample_period_ticks;
    volatile uint32_t accel_rate_millihz;
    volatile uint32_t gyro_rate_millihz;
    double accel_magnitude_sum;
    double accel_magnitude_squared_sum;
    uint32_t accel_calibration_samples;
    int64_t gyro_bias_sum[3];
    int16_t gyro_bias[3];
    uint32_t gyro_calibration_samples;
} WawiMotionCapture;

bool wawi_motion_capture_start(WawiMotionCapture *capture);
void wawi_motion_capture_stop(WawiMotionCapture *capture);
size_t wawi_motion_capture_drain(
    WawiMotionCapture *capture,
    WawiMotionSample *output,
    size_t maximum
);
bool wawi_motion_capture_gyro_calibrated(const WawiMotionCapture *capture);
bool wawi_motion_capture_accel_calibrated(const WawiMotionCapture *capture);
bool wawi_motion_capture_accelerometer_enabled(const WawiMotionCapture *capture);
bool wawi_motion_capture_gyroscope_enabled(const WawiMotionCapture *capture);
uint32_t wawi_motion_capture_dropped(const WawiMotionCapture *capture);
uint32_t wawi_motion_capture_overruns(const WawiMotionCapture *capture);
uint16_t wawi_motion_capture_accel_raw_per_g(const WawiMotionCapture *capture);
uint16_t wawi_motion_capture_gyro_raw_per_dps_x1000(const WawiMotionCapture *capture);
float wawi_motion_capture_accel_hz(const WawiMotionCapture *capture);
float wawi_motion_capture_gyro_hz(const WawiMotionCapture *capture);

#endif
