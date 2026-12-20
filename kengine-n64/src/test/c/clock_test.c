#include <assert.h>
#include <stddef.h>
#include <stdint.h>

static uint32_t tick;
#define TICKS_PER_SECOND 60000u
#define TICKS_READ() tick
#define TICKS_DISTANCE(from, to) ((int32_t)((to) - (from)))
#define KENGINE_N64_UPDATE_HZ 60
static void wait_ticks(uint32_t count) { tick += count; }
#include "kengine_n64_clock.h"

static int calls;
static void service_audio(void) {
    ++calls;
    tick += 50;
}

int main(void) {
    uint32_t next = 0;
    assert(kengine_updates_due(&next, NULL) == 1 && next == 1000);
    tick = 800;
    assert(kengine_updates_due(&next, NULL) == 1 && tick == 1000 && next == 2000);
    tick = 3410;
    assert(kengine_updates_due(&next, NULL) == 2 && next == 4000);
    tick = 11250;
    assert(kengine_updates_due(&next, NULL) == 4 && next == 12000);
    tick = UINT32_MAX - 300;
    next = 100;
    assert(kengine_updates_due(&next, NULL) == 1 && next == 1100 && tick == 100);
    next = UINT32_MAX - 400;
    tick = 610;
    assert(kengine_updates_due(&next, NULL) == 2 && next == 1599);
    tick = 0;
    next = 3000;
    assert(kengine_updates_due(&next, service_audio) == 1);
    assert(calls == 2 && tick == 3000 && next == 4000);
    return 0;
}
