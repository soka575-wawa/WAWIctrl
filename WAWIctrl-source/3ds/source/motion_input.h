#ifndef WAWICTRL_MOTION_INPUT_H
#define WAWICTRL_MOTION_INPUT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/*
 * libctru HID shared-memory layout:
 *   accelerometer section: byte 0x108, 8 packed accelVector entries
 *   gyroscope section:     byte 0x158, 32 packed angularRate entries
 *
 * Both records are exactly three signed 16-bit values. angularRate is stored
 * as X, Z, Y in memory (see libctru/services/hid.h), so it is reordered here.
 *
 * hidScanInput() clamps the published ring index to the final valid entry and
 * checks the two timestamps only when index == 0. Match that behavior: the
 * timestamps are not required to be non-zero or refreshed for every index.
 */
typedef struct MotionInputSample {
    int16_t x;
    int16_t y;
    int16_t z;
} MotionInputSample;

static inline uint64_t motion_input_read_u64(
    const volatile uint32_t *words,
    size_t index
) {
    const uint32_t low = words[index];
    const uint32_t high = words[index + 1u];
    return ((uint64_t)high << 32) | low;
}

static inline bool motion_input_section_is_stable(
    const volatile uint32_t *section,
    unsigned int index
) {
    if (index != 0u) return true;

    const uint64_t tick0_before = motion_input_read_u64(section, 0u);
    const uint64_t tick1_before = motion_input_read_u64(section, 2u);
    if (tick0_before == tick1_before ||
        (int64_t)tick0_before < 0 || (int64_t)tick1_before < 0) {
        return false;
    }

    __sync_synchronize();
    const uint64_t tick0_after = motion_input_read_u64(section, 0u);
    const uint64_t tick1_after = motion_input_read_u64(section, 2u);
    return tick0_before == tick0_after && tick1_before == tick1_after;
}

static inline bool motion_input_read_latest(
    const volatile uint32_t *shared_memory,
    size_t shared_memory_words,
    size_t section_word,
    unsigned int entry_count,
    bool gyroscope,
    MotionInputSample *sample
) {
    if (!shared_memory || !sample || entry_count == 0u ||
        section_word >= shared_memory_words) {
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
    const volatile uint8_t *shared_bytes =
        (const volatile uint8_t *)shared_memory;

    for (unsigned int attempt = 0; attempt < 3u; ++attempt) {
        const uint32_t published_index = section[4];
        const unsigned int index = published_index >= entry_count
            ? entry_count - 1u : (unsigned int)published_index;

        if (!motion_input_section_is_stable(section, index)) return false;

        __sync_synchronize();
        const size_t entry_byte =
            section_byte + 0x20u + (size_t)index * 6u;
        const volatile int16_t *entry =
            (const volatile int16_t *)(shared_bytes + entry_byte);
        const int16_t first = entry[0];
        const int16_t second = entry[1];
        const int16_t third = entry[2];
        __sync_synchronize();

        const uint32_t index_after = section[4];
        if (published_index != index_after) continue;
        if (!motion_input_section_is_stable(section, index)) continue;

        MotionInputSample result;
        result.x = first;
        result.y = gyroscope ? third : second;
        result.z = gyroscope ? second : third;
        *sample = result;
        return true;
    }
    return false;
}

/*
 * A rejected ring-buffer read means the current sample is not valid yet.
 * Clear the caller's previous values instead of replaying stale motion.
 */
static inline bool motion_input_read_latest_or_zero(
    const volatile uint32_t *shared_memory,
    size_t shared_memory_words,
    size_t section_word,
    unsigned int entry_count,
    bool gyroscope,
    MotionInputSample *sample
) {
    if (!sample) return false;
    if (motion_input_read_latest(
            shared_memory, shared_memory_words, section_word,
            entry_count, gyroscope, sample)) {
        return true;
    }

    sample->x = 0;
    sample->y = 0;
    sample->z = 0;
    return false;
}

#endif
