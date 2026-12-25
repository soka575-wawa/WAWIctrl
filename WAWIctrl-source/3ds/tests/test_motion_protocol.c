#include "motion_protocol.h"

#include <assert.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>

static uint16_t read_u16_be(const uint8_t *input) {
    return (uint16_t)(((uint16_t)input[0] << 8) | input[1]);
}

static uint64_t read_u64_be(const uint8_t *input) {
    uint64_t value = 0;
    for (unsigned int i = 0; i < 8; ++i) {
        value = (value << 8) | input[i];
    }
    return value;
}

int main(void) {
    const WawiMotionSample samples[] = {
        {
            .timestamp_us = UINT64_C(0x0102030405060708),
            .x = 512,
            .y = -256,
            .z = 1024,
            .sensor_type = WAWI_MOTION_SAMPLE_ACCEL
        },
        {
            .timestamp_us = UINT64_C(123466690),
            .x = 14375,
            .y = -7187,
            .z = 0,
            .sensor_type = WAWI_MOTION_SAMPLE_GYRO
        }
    };
    uint8_t packet[WAWI_MOTION_PACKET_MAX_SIZE] = {0};

    const size_t length = wawi_motion_packet_encode(
        packet, sizeof(packet), 0x1234,
        WAWI_MOTION_FLAG_ACCEL_ENABLED |
            WAWI_MOTION_FLAG_ACCEL_CALIBRATED |
            WAWI_MOTION_FLAG_GYRO_ENABLED |
            WAWI_MOTION_FLAG_GYRO_CALIBRATED,
        512, 14375, samples, 2
    );

    assert(length == 44);
    assert(memcmp(packet, "3DMS", 4) == 0);
    assert(packet[4] == WAWI_MOTION_PACKET_VERSION);
    assert(packet[5] == 2);
    assert(read_u16_be(&packet[6]) == 0x1234);
    assert(read_u16_be(&packet[8]) == 15);
    assert(read_u16_be(&packet[10]) == 512);
    assert(read_u16_be(&packet[12]) == 14375);

    assert(read_u64_be(&packet[14]) == UINT64_C(0x0102030405060708));
    assert(packet[22] == WAWI_MOTION_SAMPLE_ACCEL);
    assert((int16_t)read_u16_be(&packet[23]) == 512);
    assert((int16_t)read_u16_be(&packet[25]) == -256);
    assert((int16_t)read_u16_be(&packet[27]) == 1024);

    assert(read_u64_be(&packet[29]) == UINT64_C(123466690));
    assert(packet[37] == WAWI_MOTION_SAMPLE_GYRO);
    assert((int16_t)read_u16_be(&packet[38]) == 14375);
    assert((int16_t)read_u16_be(&packet[40]) == -7187);
    assert((int16_t)read_u16_be(&packet[42]) == 0);

    /* Invalid arguments must be rejected before writing a partial packet. */
    assert(wawi_motion_packet_encode(
        NULL, sizeof(packet), 0, 7, 512, 14375, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 512, 14375, NULL, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 512, 14375, samples, 0
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 512, 14375, samples, 13
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, 43, 0, 7, 512, 14375, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 0x0010, 512, 14375, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 0, 14375, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 512, 0, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0,
        WAWI_MOTION_FLAG_GYRO_ENABLED, 512, 14375, samples, 2
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0,
        WAWI_MOTION_FLAG_ACCEL_ENABLED, 512, 14375, &samples[0], 1
    ) == 0);
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0,
        WAWI_MOTION_FLAG_GYRO_ENABLED, 512, 14375, &samples[1], 1
    ) == 0);

    WawiMotionSample invalid_sample = samples[0];
    invalid_sample.sensor_type = 9;
    assert(wawi_motion_packet_encode(
        packet, sizeof(packet), 0, 7, 512, 14375, &invalid_sample, 1
    ) == 0);

    return 0;
}
