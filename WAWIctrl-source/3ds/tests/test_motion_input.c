#include "motion_input.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>

#define SHARED_WORDS (0x2B0u / sizeof(uint32_t))
#define ACCEL_WORD   (0x108u / sizeof(uint32_t))
#define GYRO_WORD    (0x158u / sizeof(uint32_t))

static void put_entry(volatile uint32_t *memory, size_t section_word,
                      unsigned int index, int16_t first, int16_t second,
                      int16_t third) {
    volatile uint8_t *bytes = (volatile uint8_t *)memory;
    const size_t entry_byte = section_word * sizeof(uint32_t) + 0x20u + (size_t)index * 6u;
    volatile int16_t *entry = (volatile int16_t *)(bytes + entry_byte);
    entry[0] = first;
    entry[1] = second;
    entry[2] = third;
}

static void set_section(volatile uint32_t *memory, size_t section_word,
                        unsigned int index, uint64_t tick0, uint64_t tick1) {
    volatile uint32_t *section = memory + section_word;
    section[0] = (uint32_t)tick0;
    section[1] = (uint32_t)(tick0 >> 32);
    section[2] = (uint32_t)tick1;
    section[3] = (uint32_t)(tick1 >> 32);
    section[4] = index;
}

static void test_accelerometer_order_and_sign(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, ACCEL_WORD, 5, 1234, 5678);
    put_entry(memory, ACCEL_WORD, 5, 16384, -8192, -327);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 16384 && sample.y == -8192 && sample.z == -327);
}

static void test_gyroscope_ring_order_and_sign(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, GYRO_WORD, 31, 9876, 12345);
    /* libctru angularRate is stored X, Z, Y. */
    put_entry(memory, GYRO_WORD, 31, -120, 340, -560);
    assert(motion_input_read_latest(memory, SHARED_WORDS, GYRO_WORD, 32, true, &sample));
    assert(sample.x == -120 && sample.y == -560 && sample.z == 340);
}

static void test_timestamp_gate_matches_libctru_only_at_index_zero(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 7, 8, 9 };

    /* Non-zero indices do not depend on the section timestamps. */
    set_section(memory, ACCEL_WORD, 3, 0, 0);
    put_entry(memory, ACCEL_WORD, 3, 31, 32, 33);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 31 && sample.y == 32 && sample.z == 33);

    /* At index zero libctru requires two distinct, non-negative timestamps. */
    set_section(memory, ACCEL_WORD, 0, 100, 100);
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    set_section(memory, ACCEL_WORD, 0, UINT64_C(0x8000000000000001), 7);
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    set_section(memory, ACCEL_WORD, 0, 100, 101);
    put_entry(memory, ACCEL_WORD, 0, -1, -2, -3);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == -1 && sample.y == -2 && sample.z == -3);
}

static void test_unavailable_sample_clears_previous_axes(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 111, -222, 333 };

    /* At ring index zero equal timestamps mean there is no valid new sample. */
    set_section(memory, ACCEL_WORD, 0, 100, 100);
    put_entry(memory, ACCEL_WORD, 0, 10, 20, 30);
    assert(!motion_input_read_latest_or_zero(
        memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 0 && sample.y == 0 && sample.z == 0);

    /* Once the section publishes a stable update, the new axes are accepted. */
    set_section(memory, ACCEL_WORD, 0, 100, 101);
    put_entry(memory, ACCEL_WORD, 0, -40, 50, -60);
    assert(motion_input_read_latest_or_zero(
        memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == -40 && sample.y == 50 && sample.z == -60);
}

static void test_unavailable_gyroscope_sample_clears_previous_axes(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { -111, 222, -333 };

    /* A stale sample at the initial ring index must not be retransmitted. */
    set_section(memory, GYRO_WORD, 0, 700, 700);
    put_entry(memory, GYRO_WORD, 0, 10, 20, 30);
    assert(!motion_input_read_latest_or_zero(
        memory, SHARED_WORDS, GYRO_WORD, 32, true, &sample));
    assert(sample.x == 0 && sample.y == 0 && sample.z == 0);

    /* Gyroscope shared memory stores X, Z, Y and must be reordered on refresh. */
    set_section(memory, GYRO_WORD, 0, 700, 701);
    put_entry(memory, GYRO_WORD, 0, -41, 62, -83);
    assert(motion_input_read_latest_or_zero(
        memory, SHARED_WORDS, GYRO_WORD, 32, true, &sample));
    assert(sample.x == -41 && sample.y == -83 && sample.z == 62);
}

static void test_index_is_clamped_like_libctru(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, ACCEL_WORD, 99, 0, 0);
    put_entry(memory, ACCEL_WORD, 7, 71, 72, 73);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 71 && sample.y == 72 && sample.z == 73);
}

static void test_invalid_memory_arguments_are_rejected(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 1, 2, 3 };
    assert(!motion_input_read_latest(memory, SHARED_WORDS, SHARED_WORDS - 1u, 8, false, &sample));
    assert(!motion_input_read_latest(NULL, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, NULL));
}

int main(void) {
    test_accelerometer_order_and_sign();
    test_gyroscope_ring_order_and_sign();
    test_timestamp_gate_matches_libctru_only_at_index_zero();
    test_unavailable_sample_clears_previous_axes();
    test_unavailable_gyroscope_sample_clears_previous_axes();
    test_index_is_clamped_like_libctru();
    test_invalid_memory_arguments_are_rejected();
    puts("motion_input: all tests passed");
    return 0;
}
