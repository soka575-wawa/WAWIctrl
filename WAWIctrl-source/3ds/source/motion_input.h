#ifndef WAWICTRL_MOTION_INPUT_H
#define WAWICTRL_MOTION_INPUT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/*
 * Read the most recently written sensor sample from libctru's HID shared-memory
 * ring. Entries are packed consecutively as three signed 16-bit components
 * (6 bytes per sample); the next sample may be only 2-byte aligned.
 *
 * HID shared-memory offsets are expressed in bytes in the system documentation:
 * accelerometer 0x108 (8 entries), gyroscope 0x158 (32 entries).
 * Gyroscope ring entries are stored X, Z, Y; accelerometer entries are X, Y, Z.
 */
typedef struct MotionInputSample {
    int16_t x;
    int16_t y;
    int16_t z;
} MotionInputSample;

static inline bool motion_input_read_latest(
    const volatile uint32_t *shared_memory,
    size_t shared_memory_words,
    size_t section_word,
    unsigned int entry_count,
    bool gyroscope,
    MotionInputSample *sample
) {
    if (!shared_memory || !sample || entry_count == 0 ||
        section_word > shared_memory_words) {
        return false;
    }

    const size_t shared_memory_bytes = shared_memory_words * sizeof(uint32_t);
    const size_t section_byte = section_word * sizeof(uint32_t);
    const size_t ring_bytes = 0x20u + (size_t)entry_count * 6u;
    if (section_byte > shared_memory_bytes ||
        shared_memory_bytes - section_byte < ring_bytes) {
        return false;
    }

    const volatile uint32_t *section = shared_memory + section_word;
    const volatile uint8_t *shared_bytes = (const volatile uint8_t *)shared_memory;
    for (unsigned int attempt = 0; attempt < 3; ++attempt) {
        const uint32_t index_before = section[4];
        const uint32_t tick_low_before = section[0];
        const uint32_t tick_high_before = section[1];

        if (index_before >= entry_count ||
            (tick_low_before == 0 && tick_high_before == 0)) {
            return false;
        }

        __sync_synchronize();
        const size_t entry_byte = section_byte + 0x20u + (size_t)index_before * 6u;
        const volatile int16_t *entry =
            (const volatile int16_t *)(shared_bytes + entry_byte);
        const int16_t first = entry[0];
        const int16_t second = entry[1];
        const int16_t third = entry[2];
        __sync_synchronize();

        const uint32_t index_after = section[4];
        const uint32_t tick_low_after = section[0];
        const uint32_t tick_high_after = section[1];
        if (index_before != index_after ||
            tick_low_before != tick_low_after ||
            tick_high_before != tick_high_after) {
            continue;
        }

        MotionInputSample result;
        result.x = first;
        result.y = gyroscope ? third : second;
        result.z = gyroscope ? second : third;
        *sample = result;
        return true;
    }
    return false;
}

#endif
