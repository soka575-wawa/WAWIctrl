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
                        unsigned int index, uint32_t tick) {
    volatile uint32_t *section = memory + section_word;
    section[0] = tick;
    section[1] = 0;
    section[4] = index;
}

static void test_accelerometer_order_and_sign(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, ACCEL_WORD, 5, 1234);
    put_entry(memory, ACCEL_WORD, 5, 16384, -8192, -327);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 16384);
    assert(sample.y == -8192);
    assert(sample.z == -327);
}

static void test_gyroscope_ring_order_and_sign(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, GYRO_WORD, 31, 9876);
    /* Shared memory ring order is X, Z, Y. */
    put_entry(memory, GYRO_WORD, 31, -120, 340, -560);
    assert(motion_input_read_latest(memory, SHARED_WORDS, GYRO_WORD, 32, true, &sample));
    assert(sample.x == -120);
    assert(sample.y == -560);
    assert(sample.z == 340);
}

static void test_invalid_or_uninitialized_samples_are_rejected(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 1, 2, 3 };

    set_section(memory, ACCEL_WORD, 8, 1);
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 1 && sample.y == 2 && sample.z == 3);

    set_section(memory, ACCEL_WORD, 0, 0);
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(!motion_input_read_latest(memory, SHARED_WORDS, SHARED_WORDS - 1, 8, false, &sample));
    assert(!motion_input_read_latest(NULL, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(!motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, NULL));
}

static void test_latest_ring_index_is_used(void) {
    volatile uint32_t memory[SHARED_WORDS];
    memset((void *)memory, 0, sizeof(memory));
    MotionInputSample sample = { 0 };
    set_section(memory, ACCEL_WORD, 2, 456);
    put_entry(memory, ACCEL_WORD, 1, 1, 2, 3);
    put_entry(memory, ACCEL_WORD, 2, 11, 22, 33);
    assert(motion_input_read_latest(memory, SHARED_WORDS, ACCEL_WORD, 8, false, &sample));
    assert(sample.x == 11 && sample.y == 22 && sample.z == 33);
}

int main(void) {
    test_accelerometer_order_and_sign();
    test_gyroscope_ring_order_and_sign();
    test_invalid_or_uninitialized_samples_are_rejected();
    test_latest_ring_index_is_used();
    puts("motion_input: all tests passed");
    return 0;
}
