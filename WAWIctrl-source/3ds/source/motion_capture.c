#include "motion_capture.h"

#include <math.h>
#include <string.h>

#define ACCEL_INDEX_WORD 70u
#define ACCEL_RING_WORD 74u
#define ACCEL_RING_SIZE 8u
#define GYRO_INDEX_WORD 90u
#define GYRO_RING_WORD 94u
#define GYRO_RING_SIZE 32u
#define SENSOR_WAIT_NS 5000000LL
#define ACCEL_NOMINAL_HZ 104ULL
#define GYRO_NOMINAL_HZ 101ULL
#define ACCEL_CALIBRATION_SAMPLES 100u
#define ACCEL_CALIBRATION_MIN_RAW 32.0
#define ACCEL_CALIBRATION_MAX_RAW 16000.0
#define ACCEL_CALIBRATION_MAX_COEFFICIENT_OF_VARIATION 0.10
#define ACCEL_RAW_PER_G_FALLBACK 512u
#define GYRO_CALIBRATION_SAMPLES 64u
#define GYRO_RAW_PER_DPS_FALLBACK 14.375f

static uint64_t read_shared_tick(volatile u32 *shared, unsigned int word_offset) {
    uint32_t high_before;
    uint32_t high_after;
    uint32_t low;
    do {
        high_before = shared[word_offset + 1u];
        low = shared[word_offset];
        high_after = shared[word_offset + 1u];
    } while (high_before != high_after);
    return ((uint64_t)high_after << 32) | low;
}

/* Read a coherent index + current/previous index-zero timestamp snapshot.
 * HID writes the previous timestamp before replacing the current one. */
static void read_ring_snapshot(
    volatile u32 *shared,
    unsigned int index_word,
    unsigned int timestamp_word,
    uint32_t ring_size,
    uint32_t *current_index,
    uint64_t *current_index0_tick,
    uint64_t *previous_index0_tick
) {
    uint32_t index_before;
    uint32_t index_after;
    uint64_t current_before;
    uint64_t current_after;
    uint64_t previous;
    do {
        index_before = shared[index_word] & (ring_size - 1u);
        current_before = read_shared_tick(shared, timestamp_word);
        previous = read_shared_tick(shared, timestamp_word + 2u);
        current_after = read_shared_tick(shared, timestamp_word);
        index_after = shared[index_word] & (ring_size - 1u);
    } while (index_before != index_after || current_before != current_after);

    *current_index = index_after;
    *current_index0_tick = current_after;
    *previous_index0_tick = previous;
}

static void update_sample_period(
    uint64_t current_index0_tick,
    uint64_t previous_index0_tick,
    uint32_t ring_size,
    uint64_t *sample_period_ticks,
    volatile uint32_t *sample_rate_millihz
) {
    if (current_index0_tick <= previous_index0_tick || sample_period_ticks == NULL) return;

    const uint64_t measured_period =
        (current_index0_tick - previous_index0_tick) / ring_size;
    if (measured_period == 0) return;

    *sample_period_ticks = measured_period;
    if (sample_rate_millihz != NULL) {
        const uint64_t rate =
            ((uint64_t)SYSCLOCK_ARM11 * 1000ULL) / measured_period;
        const uint32_t bounded_rate =
            rate > UINT32_MAX ? UINT32_MAX : (uint32_t)rate;
        __atomic_store_n(sample_rate_millihz, bounded_rate, __ATOMIC_RELEASE);
    }
}

static uint64_t ticks_to_microseconds(uint64_t ticks) {
    const uint64_t frequency = (uint64_t)SYSCLOCK_ARM11;
    if (frequency == 0) return 0;
    return (ticks / frequency) * 1000000ULL
        + ((ticks % frequency) * 1000000ULL) / frequency;
}

static uint32_t estimate_ring_updates(
    uint32_t previous_index,
    uint32_t current_index,
    uint32_t ring_size,
    uint64_t previous_index0_tick,
    uint64_t current_index0_tick,
    uint64_t *sample_period_ticks
) {
    const uint32_t ordinary_delta = (current_index + ring_size - previous_index) % ring_size;
    if (current_index0_tick == previous_index0_tick) return ordinary_delta;

    if (current_index0_tick <= previous_index0_tick) {
        return ordinary_delta;
    }

    const uint64_t cycle_ticks = current_index0_tick - previous_index0_tick;
    uint64_t period = *sample_period_ticks;
    if (period == 0) {
        const uint64_t nominal_hz = ring_size == ACCEL_RING_SIZE
            ? ACCEL_NOMINAL_HZ : GYRO_NOMINAL_HZ;
        period = (uint64_t)SYSCLOCK_ARM11 / nominal_hz;
    }

    const uint64_t expected_cycle_ticks = period * ring_size;
    uint64_t cycles = expected_cycle_ticks == 0
        ? 1ULL
        : (cycle_ticks + expected_cycle_ticks / 2ULL) / expected_cycle_ticks;
    if (cycles == 0) cycles = 1;

    const uint64_t measured_period = cycle_ticks / (cycles * ring_size);
    if (measured_period > 0) {
        *sample_period_ticks = period == 0
            ? measured_period
            : (period * 3ULL + measured_period) / 4ULL;
    } else if (*sample_period_ticks == 0) {
        *sample_period_ticks = period;
    }

    const uint64_t updates = (uint64_t)(ring_size - previous_index)
        + ((cycles - 1ULL) * ring_size)
        + current_index;
    return updates > UINT32_MAX ? UINT32_MAX : (uint32_t)updates;
}

static uint64_t estimate_sample_tick(
    uint64_t index0_tick,
    uint32_t sample_index,
    uint32_t current_index,
    uint32_t ring_size,
    uint64_t period_ticks
) {
    if (index0_tick == 0 || period_ticks == 0) return svcGetSystemTick();

    int32_t offset = (int32_t)sample_index;
    if (sample_index > current_index) offset -= (int32_t)ring_size;

    if (offset >= 0) {
        return index0_tick + (uint64_t)offset * period_ticks;
    }

    return index0_tick - (uint64_t)(-offset) * period_ticks;
}

static void enqueue_sample(
    WawiMotionCapture *capture,
    uint8_t sensor_type,
    uint64_t timestamp_ticks,
    int16_t x,
    int16_t y,
    int16_t z
) {
    const uint32_t head = __atomic_load_n(&capture->queue_head, __ATOMIC_RELAXED);
    const uint32_t tail = __atomic_load_n(&capture->queue_tail, __ATOMIC_ACQUIRE);
    if ((uint32_t)(head - tail) >= WAWI_MOTION_QUEUE_CAPACITY) {
        __atomic_fetch_add(&capture->dropped_samples, 1u, __ATOMIC_RELAXED);
        return;
    }

    WawiMotionSample *sample = &capture->queue[head & (WAWI_MOTION_QUEUE_CAPACITY - 1u)];
    sample->timestamp_us = ticks_to_microseconds(timestamp_ticks);
    sample->sensor_type = sensor_type;
    sample->x = x;
    sample->y = y;
    sample->z = z;
    __atomic_store_n(&capture->queue_head, head + 1u, __ATOMIC_RELEASE);
}

static bool calibrate_accelerometer_sample(
    WawiMotionCapture *capture,
    int16_t x,
    int16_t y,
    int16_t z
) {
    const double dx = (double)x;
    const double dy = (double)y;
    const double dz = (double)z;
    const double magnitude = sqrt(dx * dx + dy * dy + dz * dz);

    if (!isfinite(magnitude) ||
        magnitude < ACCEL_CALIBRATION_MIN_RAW ||
        magnitude > ACCEL_CALIBRATION_MAX_RAW) {
        capture->accel_magnitude_sum = 0.0;
        capture->accel_magnitude_squared_sum = 0.0;
        capture->accel_calibration_samples = 0;
        return false;
    }

    capture->accel_magnitude_sum += magnitude;
    capture->accel_magnitude_squared_sum += magnitude * magnitude;
    capture->accel_calibration_samples++;
    if (capture->accel_calibration_samples < ACCEL_CALIBRATION_SAMPLES) {
        return false;
    }

    const double count = (double)capture->accel_calibration_samples;
    const double mean = capture->accel_magnitude_sum / count;
    double variance = capture->accel_magnitude_squared_sum / count - mean * mean;
    if (variance < 0.0) variance = 0.0;
    const double standard_deviation = sqrt(variance);
    const double coefficient_of_variation =
        mean > 0.0 ? standard_deviation / mean : 1.0;

    capture->accel_magnitude_sum = 0.0;
    capture->accel_magnitude_squared_sum = 0.0;
    capture->accel_calibration_samples = 0;

    if (!isfinite(mean) || !isfinite(coefficient_of_variation) ||
        mean < ACCEL_CALIBRATION_MIN_RAW ||
        mean > ACCEL_CALIBRATION_MAX_RAW ||
        coefficient_of_variation > ACCEL_CALIBRATION_MAX_COEFFICIENT_OF_VARIATION) {
        return false;
    }

    const long raw_per_g = lround(mean);
    if (raw_per_g <= 0 || raw_per_g > UINT16_MAX) return false;

    __atomic_store_n(&capture->accel_raw_per_g, (uint16_t)raw_per_g, __ATOMIC_RELAXED);
    __atomic_store_n(&capture->accel_calibrated, true, __ATOMIC_RELEASE);
    return true;
}

static void drain_accelerometer_ring(WawiMotionCapture *capture) {
    if (!capture->accelerometer_enabled || hidSharedMem == NULL) return;

    uint32_t current_index;
    uint64_t index0_tick;
    uint64_t previous_index0_tick;
    read_ring_snapshot(
        hidSharedMem, ACCEL_INDEX_WORD, ACCEL_INDEX_WORD - 4u, ACCEL_RING_SIZE,
        &current_index, &index0_tick, &previous_index0_tick
    );
    update_sample_period(
        index0_tick, previous_index0_tick, ACCEL_RING_SIZE,
        &capture->accel_sample_period_ticks,
        &capture->accel_rate_millihz
    );
    uint32_t updates = estimate_ring_updates(
        capture->accel_last_index,
        current_index,
        ACCEL_RING_SIZE,
        capture->accel_last_index0_tick,
        index0_tick,
        &capture->accel_sample_period_ticks
    );
    if (updates == 0) return;

    if (updates > ACCEL_RING_SIZE) {
        __atomic_fetch_add(
            &capture->estimated_ring_overruns,
            updates - ACCEL_RING_SIZE,
            __ATOMIC_RELAXED
        );
        updates = ACCEL_RING_SIZE;
    }

    const uint32_t first_index =
        (current_index + ACCEL_RING_SIZE - updates + 1u) & (ACCEL_RING_SIZE - 1u);
    volatile accelVector *entries = (volatile accelVector *)&hidSharedMem[ACCEL_RING_WORD];
    __atomic_thread_fence(__ATOMIC_ACQUIRE);

    for (uint32_t i = 0; i < updates; ++i) {
        const uint32_t index = (first_index + i) & (ACCEL_RING_SIZE - 1u);
        const accelVector value = {
            entries[index].x, entries[index].y, entries[index].z
        };
        const uint64_t tick = estimate_sample_tick(
            index0_tick, index, current_index, ACCEL_RING_SIZE,
            capture->accel_sample_period_ticks
        );
        if (!__atomic_load_n(&capture->accel_calibrated, __ATOMIC_ACQUIRE)) {
            /* Estimate raw counts per g from the norm of the first 100
             * stationary samples. This avoids assuming one scale across all
             * 3DS hardware revisions. Do not forward samples until calibrated. */
            (void)calibrate_accelerometer_sample(
                capture, value.x, value.y, value.z
            );
            continue;
        }
        enqueue_sample(capture, WAWI_MOTION_SAMPLE_ACCEL, tick,
                       value.x, value.y, value.z);
    }

    capture->accel_last_index = current_index;
    capture->accel_last_index0_tick = index0_tick;
}

static void drain_gyroscope_ring(WawiMotionCapture *capture) {
    if (!capture->gyroscope_enabled || hidSharedMem == NULL) return;

    uint32_t current_index;
    uint64_t index0_tick;
    uint64_t previous_index0_tick;
    read_ring_snapshot(
        hidSharedMem, GYRO_INDEX_WORD, GYRO_INDEX_WORD - 4u, GYRO_RING_SIZE,
        &current_index, &index0_tick, &previous_index0_tick
    );
    update_sample_period(
        index0_tick, previous_index0_tick, GYRO_RING_SIZE,
        &capture->gyro_sample_period_ticks,
        &capture->gyro_rate_millihz
    );
    uint32_t updates = estimate_ring_updates(
        capture->gyro_last_index,
        current_index,
        GYRO_RING_SIZE,
        capture->gyro_last_index0_tick,
        index0_tick,
        &capture->gyro_sample_period_ticks
    );
    if (updates == 0) return;

    if (updates > GYRO_RING_SIZE) {
        __atomic_fetch_add(
            &capture->estimated_ring_overruns,
            updates - GYRO_RING_SIZE,
            __ATOMIC_RELAXED
        );
        updates = GYRO_RING_SIZE;
    }

    const uint32_t first_index =
        (current_index + GYRO_RING_SIZE - updates + 1u) & (GYRO_RING_SIZE - 1u);
    volatile angularRate *entries = (volatile angularRate *)&hidSharedMem[GYRO_RING_WORD];
    __atomic_thread_fence(__ATOMIC_ACQUIRE);

    for (uint32_t i = 0; i < updates; ++i) {
        const uint32_t index = (first_index + i) & (GYRO_RING_SIZE - 1u);
        const angularRate value = {
            entries[index].x, entries[index].z, entries[index].y
        };
        const uint64_t tick = estimate_sample_tick(
            index0_tick, index, current_index, GYRO_RING_SIZE,
            capture->gyro_sample_period_ticks
        );

        if (!capture->gyro_calibrated) {
            capture->gyro_bias_sum[0] += value.x;
            capture->gyro_bias_sum[1] += value.y;
            capture->gyro_bias_sum[2] += value.z;
            capture->gyro_calibration_samples++;
            if (capture->gyro_calibration_samples >= GYRO_CALIBRATION_SAMPLES) {
                for (unsigned int axis = 0; axis < 3; ++axis) {
                    capture->gyro_bias[axis] = (int16_t)(
                        capture->gyro_bias_sum[axis] / GYRO_CALIBRATION_SAMPLES
                    );
                }
                __atomic_store_n(&capture->gyro_calibrated, true, __ATOMIC_RELEASE);
            }
            continue;
        }

        enqueue_sample(
            capture, WAWI_MOTION_SAMPLE_GYRO, tick,
            (int16_t)(value.x - capture->gyro_bias[0]),
            (int16_t)(value.y - capture->gyro_bias[1]),
            (int16_t)(value.z - capture->gyro_bias[2])
        );
    }

    capture->gyro_last_index = current_index;
    capture->gyro_last_index0_tick = index0_tick;
}

static void motion_capture_worker(void *argument) {
    WawiMotionCapture *capture = (WawiMotionCapture *)argument;
    while (!__atomic_load_n(&capture->stop_requested, __ATOMIC_ACQUIRE)) {
        (void)hidWaitForAnyEvent(true, 0, SENSOR_WAIT_NS);
        if (__atomic_load_n(&capture->stop_requested, __ATOMIC_ACQUIRE)) break;

        /* One worker owns sensor-ring reads. It never calls hidScanInput(), which
         * remains owned by the application's 60 Hz controller loop. */
        drain_accelerometer_ring(capture);
        drain_gyroscope_ring(capture);
    }
}

bool wawi_motion_capture_start(WawiMotionCapture *capture) {
    if (capture == NULL) return false;
    memset(capture, 0, sizeof(*capture));
    __atomic_store_n(
        &capture->accel_raw_per_g, ACCEL_RAW_PER_G_FALLBACK, __ATOMIC_RELAXED
    );

    if (hidSharedMem == NULL) return false;

    if (R_SUCCEEDED(HIDUSER_EnableAccelerometer())) {
        capture->accelerometer_enabled = true;
    }
    if (R_SUCCEEDED(HIDUSER_EnableGyroscope())) {
        capture->gyroscope_enabled = true;
        float coefficient = 0.0f;
        if (R_SUCCEEDED(HIDUSER_GetGyroscopeRawToDpsCoefficient(&coefficient))
                && isfinite(coefficient) && coefficient > 0.0f) {
            capture->gyro_raw_per_dps = coefficient;
        } else {
            capture->gyro_raw_per_dps = GYRO_RAW_PER_DPS_FALLBACK;
        }
    }

    if (!capture->accelerometer_enabled && !capture->gyroscope_enabled) {
        return false;
    }

    if (capture->accelerometer_enabled) {
        uint64_t previous_index0_tick;
        read_ring_snapshot(
            hidSharedMem, ACCEL_INDEX_WORD, ACCEL_INDEX_WORD - 4u, ACCEL_RING_SIZE,
            &capture->accel_last_index, &capture->accel_last_index0_tick,
            &previous_index0_tick
        );
        capture->accel_sample_period_ticks = (uint64_t)SYSCLOCK_ARM11 / ACCEL_NOMINAL_HZ;
        __atomic_store_n(
            &capture->accel_rate_millihz, (uint32_t)(ACCEL_NOMINAL_HZ * 1000ULL),
            __ATOMIC_RELEASE
        );
        update_sample_period(
            capture->accel_last_index0_tick, previous_index0_tick, ACCEL_RING_SIZE,
            &capture->accel_sample_period_ticks,
            &capture->accel_rate_millihz
        );
    }
    if (capture->gyroscope_enabled) {
        uint64_t previous_index0_tick;
        read_ring_snapshot(
            hidSharedMem, GYRO_INDEX_WORD, GYRO_INDEX_WORD - 4u, GYRO_RING_SIZE,
            &capture->gyro_last_index, &capture->gyro_last_index0_tick,
            &previous_index0_tick
        );
        capture->gyro_sample_period_ticks = (uint64_t)SYSCLOCK_ARM11 / GYRO_NOMINAL_HZ;
        __atomic_store_n(
            &capture->gyro_rate_millihz, (uint32_t)(GYRO_NOMINAL_HZ * 1000ULL),
            __ATOMIC_RELEASE
        );
        update_sample_period(
            capture->gyro_last_index0_tick, previous_index0_tick, GYRO_RING_SIZE,
            &capture->gyro_sample_period_ticks,
            &capture->gyro_rate_millihz
        );
        capture->gyro_calibrated = false;
    }

    capture->worker = threadCreate(
        motion_capture_worker, capture, 0x4000, 0x20, -2, false
    );
    if (capture->worker == NULL) {
        if (capture->gyroscope_enabled) (void)HIDUSER_DisableGyroscope();
        if (capture->accelerometer_enabled) (void)HIDUSER_DisableAccelerometer();
        capture->accelerometer_enabled = false;
        capture->gyroscope_enabled = false;
        return false;
    }
    capture->worker_started = true;
    return true;
}

void wawi_motion_capture_stop(WawiMotionCapture *capture) {
    if (capture == NULL) return;

    if (capture->worker_started && capture->worker != NULL) {
        __atomic_store_n(&capture->stop_requested, true, __ATOMIC_RELEASE);
        /* The worker's HID wait has a 5 ms timeout, so this join is bounded
         * in practice and guarantees no read after HID shared memory is freed. */
        (void)threadJoin(capture->worker, U64_MAX);
        threadFree(capture->worker);
        capture->worker = NULL;
        capture->worker_started = false;
    }
    if (capture->gyroscope_enabled) {
        (void)HIDUSER_DisableGyroscope();
        capture->gyroscope_enabled = false;
    }
    if (capture->accelerometer_enabled) {
        (void)HIDUSER_DisableAccelerometer();
        capture->accelerometer_enabled = false;
    }
}

size_t wawi_motion_capture_drain(
    WawiMotionCapture *capture,
    WawiMotionSample *output,
    size_t maximum
) {
    if (capture == NULL || output == NULL || maximum == 0) return 0;

    uint32_t tail = __atomic_load_n(&capture->queue_tail, __ATOMIC_RELAXED);
    const uint32_t head = __atomic_load_n(&capture->queue_head, __ATOMIC_ACQUIRE);
    size_t count = 0;
    while (tail != head && count < maximum) {
        output[count++] = capture->queue[tail & (WAWI_MOTION_QUEUE_CAPACITY - 1u)];
        tail++;
    }
    __atomic_store_n(&capture->queue_tail, tail, __ATOMIC_RELEASE);

    /* The worker drains accelerometer and gyro rings separately. Merge by the
     * sensor timestamps so the unified DS4 IMU report stream remains monotonic. */
    for (size_t i = 1; i < count; ++i) {
        const WawiMotionSample value = output[i];
        size_t j = i;
        while (j > 0 && output[j - 1].timestamp_us > value.timestamp_us) {
            output[j] = output[j - 1];
            --j;
        }
        output[j] = value;
    }
    return count;
}

bool wawi_motion_capture_gyro_calibrated(const WawiMotionCapture *capture) {
    return capture != NULL && __atomic_load_n(&capture->gyro_calibrated, __ATOMIC_ACQUIRE);
}

bool wawi_motion_capture_accelerometer_enabled(const WawiMotionCapture *capture) {
    return capture != NULL && capture->accelerometer_enabled;
}

bool wawi_motion_capture_gyroscope_enabled(const WawiMotionCapture *capture) {
    return capture != NULL && capture->gyroscope_enabled;
}

uint32_t wawi_motion_capture_dropped(const WawiMotionCapture *capture) {
    return capture == NULL ? 0 : __atomic_load_n(&capture->dropped_samples, __ATOMIC_RELAXED);
}

uint32_t wawi_motion_capture_overruns(const WawiMotionCapture *capture) {
    return capture == NULL ? 0 : __atomic_load_n(&capture->estimated_ring_overruns, __ATOMIC_RELAXED);
}

bool wawi_motion_capture_accel_calibrated(const WawiMotionCapture *capture) {
    return capture != NULL &&
        __atomic_load_n(&capture->accel_calibrated, __ATOMIC_ACQUIRE);
}

uint16_t wawi_motion_capture_accel_raw_per_g(const WawiMotionCapture *capture) {
    if (capture == NULL) return ACCEL_RAW_PER_G_FALLBACK;
    const uint16_t scale = __atomic_load_n(
        &capture->accel_raw_per_g, __ATOMIC_RELAXED
    );
    return scale > 0 ? scale : ACCEL_RAW_PER_G_FALLBACK;
}

uint16_t wawi_motion_capture_gyro_raw_per_dps_x1000(const WawiMotionCapture *capture) {
    const float coefficient = capture != NULL && capture->gyro_raw_per_dps > 0.0f
        ? capture->gyro_raw_per_dps : GYRO_RAW_PER_DPS_FALLBACK;
    const unsigned int value = (unsigned int)lroundf(coefficient * 1000.0f);
    return value > 65535u ? 65535u : (uint16_t)value;
}


float wawi_motion_capture_accel_hz(const WawiMotionCapture *capture) {
    if (capture == NULL || !capture->accelerometer_enabled) return 0.0f;
    return (float)__atomic_load_n(&capture->accel_rate_millihz, __ATOMIC_ACQUIRE) / 1000.0f;
}

float wawi_motion_capture_gyro_hz(const WawiMotionCapture *capture) {
    if (capture == NULL || !capture->gyroscope_enabled) return 0.0f;
    return (float)__atomic_load_n(&capture->gyro_rate_millihz, __ATOMIC_ACQUIRE) / 1000.0f;
}
