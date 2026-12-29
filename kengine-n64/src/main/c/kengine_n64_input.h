#pragma once
#include <stdbool.h>
#include <stdint.h>

/* Include after libdragon's joypad definitions. The low 14 bits match
 * InputState.bitFor, followed by two signed stick bytes. */
#define KENGINE_STICK_DEADZONE 20
#define KENGINE_INPUT_LEFT 1
#define KENGINE_INPUT_RIGHT (1 << 1)
#define KENGINE_INPUT_UP (1 << 2)
#define KENGINE_INPUT_DOWN (1 << 3)
#define KENGINE_INPUT_A (1 << 4)
#define KENGINE_INPUT_B (1 << 5)
#define KENGINE_INPUT_START (1 << 6)
#define KENGINE_INPUT_C_UP (1 << 7)
#define KENGINE_INPUT_C_DOWN (1 << 8)
#define KENGINE_INPUT_L (1 << 9)
#define KENGINE_INPUT_R (1 << 10)
#define KENGINE_INPUT_Z (1 << 11)
#define KENGINE_INPUT_C_LEFT (1 << 12)
#define KENGINE_INPUT_C_RIGHT (1 << 13)

static inline int kengine_pack_input(joypad_inputs_t inputs, joypad_buttons_t held, joypad_buttons_t pressed) {
    uint32_t mask = 0;

    if (held.d_left || pressed.d_left || inputs.stick_x < -KENGINE_STICK_DEADZONE) mask |= KENGINE_INPUT_LEFT;
    if (held.d_right || pressed.d_right || inputs.stick_x > KENGINE_STICK_DEADZONE) mask |= KENGINE_INPUT_RIGHT;
    if (held.d_up || pressed.d_up || inputs.stick_y > KENGINE_STICK_DEADZONE) mask |= KENGINE_INPUT_UP;
    if (held.d_down || pressed.d_down || inputs.stick_y < -KENGINE_STICK_DEADZONE) mask |= KENGINE_INPUT_DOWN;
    if (held.a || pressed.a) mask |= KENGINE_INPUT_A;
    if (held.b || pressed.b) mask |= KENGINE_INPUT_B;
    if (held.start || pressed.start) mask |= KENGINE_INPUT_START;
    if (held.c_up || pressed.c_up) mask |= KENGINE_INPUT_C_UP;
    if (held.c_down || pressed.c_down) mask |= KENGINE_INPUT_C_DOWN;
    if (held.c_left || pressed.c_left) mask |= KENGINE_INPUT_C_LEFT;
    if (held.c_right || pressed.c_right) mask |= KENGINE_INPUT_C_RIGHT;
    if (held.l || pressed.l) mask |= KENGINE_INPUT_L;
    if (held.r || pressed.r) mask |= KENGINE_INPUT_R;
    if (held.z || pressed.z) mask |= KENGINE_INPUT_Z;

    // Keep both components of an active stick for shallow aiming angles. The
    // digital directions above still have their own per-axis thresholds.
    bool stick_active = inputs.stick_x < -KENGINE_STICK_DEADZONE || inputs.stick_x > KENGINE_STICK_DEADZONE ||
                        inputs.stick_y < -KENGINE_STICK_DEADZONE || inputs.stick_y > KENGINE_STICK_DEADZONE;
    int stick_x = stick_active ? inputs.stick_x : 0;
    int stick_y = stick_active ? inputs.stick_y : 0;
    /* Buttons occupy bits 0..13. Keep bit 31 clear so the packed word remains
     * non-negative across the experimental O64/O32 Kotlin ABI boundary. */
    mask |= (uint32_t)(uint8_t)stick_x << 14;
    mask |= (uint32_t)(uint8_t)stick_y << 22;

    return (int)mask;
}
