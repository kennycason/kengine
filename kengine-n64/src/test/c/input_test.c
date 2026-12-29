#include <assert.h>
#include <stdbool.h>
#include <stdint.h>

/* Only the fields read from libdragon are needed for a host test. */
typedef struct { int8_t stick_x, stick_y; } joypad_inputs_t;
typedef struct {
    bool d_left, d_right, d_up, d_down, a, b, start;
    bool c_up, c_down, l, r, z, c_left, c_right;
} joypad_buttons_t;

#include "kengine_n64_input.h"

int main(void) {
    const joypad_inputs_t center = {0};
    const joypad_buttons_t none = {0};
    // Keep these in the order checked by InputStateTest in kengine-core.
    const joypad_buttons_t buttons[] = {
        {.d_left=true}, {.d_right=true}, {.d_up=true}, {.d_down=true},
        {.a=true}, {.b=true}, {.start=true}, {.c_up=true}, {.c_down=true},
        {.l=true}, {.r=true}, {.z=true}, {.c_left=true}, {.c_right=true}
    };
    for (int i = 0; i < 14; ++i) {
        assert(kengine_pack_input(center, buttons[i], none) == (1 << i));
        assert(kengine_pack_input(center, none, buttons[i]) == (1 << i));
        assert(kengine_pack_input(center, buttons[i], buttons[i]) == (1 << i));
    }

    const joypad_buttons_t held = {.z=true, .b=true};
    const joypad_buttons_t pressed = {.r=true, .c_right=true};
    const int chord = (1 << 11) | (1 << 5) | (1 << 10) | (1 << 13);
    for (int x = -128; x <= 127; ++x) {
        for (int y = -128; y <= 127; ++y) {
            joypad_inputs_t stick = {.stick_x=x, .stick_y=y};
            int word = kengine_pack_input(stick, held, pressed);
            int directions = (x < -20 ? 1 : x > 20 ? 2 : 0) | (y > 20 ? 4 : y < -20 ? 8 : 0);
            assert(word >= 0 && (word >> 30) == 0);
            assert((word & 0x3fff) == (chord | directions));
            assert(((word >> 14) & 255) == (directions ? (uint8_t)x : 0));
            assert(((word >> 22) & 255) == (directions ? (uint8_t)y : 0));
        }
    }
    // A stick and D-pad pointing opposite ways retain both digital bits.
    joypad_inputs_t right = {.stick_x=85};
    assert((kengine_pack_input(right, buttons[0], none) & 0x3fff) == 3);
    return 0;
}
