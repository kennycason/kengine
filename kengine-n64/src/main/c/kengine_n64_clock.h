#pragma once
#include <stdint.h>

/* Keep the original deadline across late frames. libdragon's 32-bit Count
 * register wraps, so compare times with signed differences, never now < next.
 * Wait before polling the controller. Always draw after at least one update. */
static inline int kengine_updates_due(uint32_t* next, uint32_t* skipped, void (*idle)(void)) {
    const uint32_t period = TICKS_PER_SECOND / KENGINE_N64_UPDATE_HZ;
    const uint32_t slice = TICKS_PER_SECOND / 60;
    uint32_t now = TICKS_READ();
    int32_t early = TICKS_DISTANCE(now, *next);
    while (early > 0) {
        // Long waits at low update rates still need to service synchronous audio.
        if (idle && (uint32_t)early > slice) {
            wait_ticks(slice);
            idle();
        } else {
            wait_ticks((uint32_t)early);
        }
        now = TICKS_READ();
        early = TICKS_DISTANCE(now, *next);
    }
    uint32_t due = 1 + (now - *next) / period;
    *next += due * period;
    if (due <= 4) return (int)due;
    *skipped += due - 4;
    return 4;
}
