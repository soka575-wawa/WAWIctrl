#ifndef WAWICTRL_MOTION_PROTOCOL_H
#define WAWICTRL_MOTION_PROTOCOL_H

#include <stddef.h>
#include <stdint.h>

#define WAWI_MOTION_PACKET_VERSION 1u
#define WAWI_MOTION_HEADER_SIZE 14u
#define WAWI_MOTION_SAMPLE_SIZE 15u
#define WAWI_MOTION_BATCH_MAX 12u
#define WAWI_MOTION_PACKET_MAX_SIZE \
    (WAWI_MOTION_HEADER_SIZE + WAWI_MOTION_SAMPLE_SIZE * WAWI_MOTION_BATCH_MAX)

#define WAWI_MOTION_SAMPLE_ACCEL 1u
#define WAWI_MOTION_SAMPLE_GYRO 2u

#define WAWI_MOTION_FLAG_ACCEL_ENABLED (1u << 0)
#define WAWI_MOTION_FLAG_GYRO_ENABLED (1u << 1)
#define WAWI_MOTION_FLAG_GYRO_CALIBRATED (1u << 2)
#define WAWI_MOTION_FLAG_ACCEL_CALIBRATED (1u << 3)
#define WAWI_MOTION_FLAGS_MASK 0x000Fu

typedef struct {
    uint64_t timestamp_us;
    int16_t x;
    int16_t y;
    int16_t z;
    uint8_t sensor_type;
} WawiMotionSample;

/*
 * Encodes one 3DMS v1 datagram in network byte order.
 * Returns the encoded length, or zero when the arguments/data are invalid.
 */
size_t wawi_motion_packet_encode(
    uint8_t *output,
    size_t output_capacity,
    uint16_t sequence,
    uint16_t flags,
    uint16_t accel_raw_per_g,
    uint16_t gyro_raw_per_dps_x1000,
    const WawiMotionSample *samples,
    size_t sample_count
);

#endif
