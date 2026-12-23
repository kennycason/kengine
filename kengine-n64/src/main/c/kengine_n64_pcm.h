#pragma once
#include <stdbool.h>
#include <stdint.h>
#include <string.h>

/* The mixer can request a span crossing a loop boundary, or padding
 * beyond a one-shot. Copy contiguous spans instead of dividing per sample. */
static inline void kengine_copy_pcm(int16_t *dst, int count, const int16_t *src,
                                    int length, int pos, bool loop) {
    if (length > 0 && pos >= 0) {
        if (loop && pos >= length) pos %= length;
        while (count > 0 && pos < length) {
            int n = length - pos;
            if (n > count) n = count;
            memcpy(dst, src + pos, n * sizeof(*dst));
            dst += n;
            count -= n;
            if (!loop) break;
            pos = 0;
        }
    }
    if (count > 0) memset(dst, 0, count * sizeof(*dst));
}

/* Channel zero belongs to sustained music. All one-shots have the same
 * sample rate, so remaining samples are comparable across voices. */
static inline int kengine_voice(int voices, int (*remaining)(int)) {
    int best = 1;
    int shortest = INT32_MAX;
    for (int ch = 1; ch < voices; ++ch) {
        int left = remaining(ch);
        if (left <= 0) return ch;
        if (left < shortest) {
            shortest = left;
            best = ch;
        }
    }
    return best;
}
