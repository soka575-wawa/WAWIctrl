#include "motion_protocol.h"

#include <stdbool.h>

static void write_u16_be(uint8_t *output, uint16_t value) {
    output[0] = (uint8_t)(value >> 8);
    output[1] = (uint8_t)value;
}

static void write_u64_be(uint8_t *output, uint64_t value) {
    for (unsigned int i = 0; i < 8; ++i) {
        output[i] = (uint8_t)(value >> (56u - 8u * i));
    }
}

size_t wawi_motion_packet_encode(
    uint8_t *output,
    size_t output_capacity,
    uint16_t sequence,
    uint16_t flags,
    uint16_t accel_raw_per_g,
    uint16_t gyro_raw_per_dps_x1000,
    const WawiMotionSample *samples,
    size_t sample_count
) {
    if (output == NULL || samples == NULL) return 0;
    if (sample_count == 0 || sample_count > WAWI_MOTION_BATCH_MAX) return 0;
    if (flags & (uint16_t)~WAWI_MOTION_FLAGS_MASK) return 0;
    if (accel_raw_per_g == 0 || gyro_raw_per_dps_x1000 == 0) return 0;
    if ((flags & WAWI_MOTION_FLAG_ACCEL_CALIBRATED) &&
        !(flags & WAWI_MOTION_FLAG_ACCEL_ENABLED)) return 0;
    if ((flags & WAWI_MOTION_FLAG_GYRO_CALIBRATED) &&
        !(flags & WAWI_MOTION_FLAG_GYRO_ENABLED)) return 0;

    const size_t packet_length =
        WAWI_MOTION_HEADER_SIZE + WAWI_MOTION_SAMPLE_SIZE * sample_count;
    if (output_capacity < packet_length) return 0;

    for (size_t i = 0; i < sample_count; ++i) {
        const uint8_t sensor_type = samples[i].sensor_type;
        if (sensor_type == WAWI_MOTION_SAMPLE_ACCEL) {
            if ((flags & WAWI_MOTION_FLAG_ACCEL_ENABLED) == 0 ||
                (flags & WAWI_MOTION_FLAG_ACCEL_CALIBRATED) == 0) return 0;
        } else if (sensor_type == WAWI_MOTION_SAMPLE_GYRO) {
            if ((flags & WAWI_MOTION_FLAG_GYRO_ENABLED) == 0 ||
                (flags & WAWI_MOTION_FLAG_GYRO_CALIBRATED) == 0) return 0;
        } else {
            return 0;
        }
    }

    output[0] = '3';
    output[1] = 'D';
    output[2] = 'M';
    output[3] = 'S';
    output[4] = WAWI_MOTION_PACKET_VERSION;
    output[5] = (uint8_t)sample_count;
    write_u16_be(&output[6], sequence);
    write_u16_be(&output[8], flags);
    write_u16_be(&output[10], accel_raw_per_g);
    write_u16_be(&output[12], gyro_raw_per_dps_x1000);

    size_t offset = WAWI_MOTION_HEADER_SIZE;
    for (size_t i = 0; i < sample_count; ++i) {
        write_u64_be(&output[offset], samples[i].timestamp_us);
        output[offset + 8] = samples[i].sensor_type;
        write_u16_be(&output[offset + 9], (uint16_t)samples[i].x);
        write_u16_be(&output[offset + 11], (uint16_t)samples[i].y);
        write_u16_be(&output[offset + 13], (uint16_t)samples[i].z);
        offset += WAWI_MOTION_SAMPLE_SIZE;
    }

    return packet_length;
}
