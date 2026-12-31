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

/* Resident PCM is signed mono at the requested sample rate.
 * A CPU-only callback can keep running during GL list recording, RDP waits
 * and world generation. No allocation, floating point or RSP calls in AI. */
typedef struct {
    const int16_t *source;
    int count, pos;
    bool loop;
    int gain, target, step;  /* volume 0..255 with seven fractional bits */
    int last, tail;    /* preserve the end of a stolen voice during its fade */
    int fade;
} KenginePcmVoice;

static inline void kengine_pcm_volume(KenginePcmVoice *v, int volume) {
    v->target = volume * 128;
    v->step = (v->target - v->gain) / 128;
}

static inline void kengine_pcm_start(KenginePcmVoice *v, const int16_t *src,
                                     int length, int volume, bool loop) {
    *v = (KenginePcmVoice) {
        .source = src, .count = length, .loop = loop,
        .target = volume * 128, .step = volume, .tail = v->last, .fade = v->last ? 128 : 0
    };
}

/* Sum in a wide buffer before limiting. A 128-sample ramp (~6 ms) smooths
 * attacks, loop changes and stops. Unchanged gains take a single multiply. */
static inline void kengine_pcm_add(KenginePcmVoice *v, int32_t *mix, int n) {
    if (n <= 0 || (!v->count && !v->fade)) return;
    int delta = v->step;
    if (!v->fade && v->gain == v->target && v->count - v->pos >= n) {
        const int16_t *src = v->source + v->pos;
        int gain = v->gain >> 7;
        for (int i = 0; i < n; ++i) mix[i] += src[i] * gain;
        v->pos += n;
        v->last = src[n-1] * gain;
        return;
    }
    for (int i = 0; i < n; ++i) {
        if (v->pos == v->count) {
            if (v->loop && v->count) v->pos = 0;
            else if (!v->fade) { v->last = 0; break; }
        }
        if (v->gain != v->target) {
            if ((delta > 0 && v->target - v->gain > delta) ||
                (delta < 0 && v->target - v->gain < delta)) v->gain += delta;
            else v->gain = v->target;
        }
        int sample = v->pos < v->count ? v->source[v->pos++] : 0;
        int scaled = (sample * v->gain) >> 7;
        if (v->fade) scaled += (v->tail >> 7) * --v->fade;
        v->last = scaled;
        mix[i] += scaled;
    }
}

static inline int16_t kengine_pcm_output(int32_t sum) {
    int sample = sum / 256;
    int magnitude = sample < 0 ? -sample : sample;
    if (magnitude <= 22000) return (int16_t)sample;
    // Smooth knee, bounded below full scale even at eight simultaneous peaks.
    unsigned excess = (unsigned)(magnitude - 22000);
    int limited = 22000 + 10240u * excess / (10240u + excess);
    return (int16_t)(sample < 0 ? -limited : limited);
}

#ifdef KENGINE_N64_STREAM_MUSIC
#include "kengine_n64_stream.h"
#endif

/* Mix complete stereo frames, including a possible partial final block.
 * The caller owns the scratch space so an AI interrupt needs no large stack. */
#define KENGINE_PCM_BLOCK 128
static inline void kengine_pcm_mix(KenginePcmVoice *channels, int count,
                                   int32_t mix[KENGINE_PCM_BLOCK], int16_t *buffer, size_t frames) {
    while (frames) {
        int n = frames > KENGINE_PCM_BLOCK ? KENGINE_PCM_BLOCK : (int)frames;
        memset(mix, 0, n * sizeof(*mix));
        for (int i = 0; i < count; ++i) kengine_pcm_add(&channels[i], mix, n);
#ifdef KENGINE_N64_STREAM_MUSIC
        kengine_stream_mix(mix, buffer, n);
        buffer += 2 * n;
#else
        for (int i = 0; i < n; ++i) {
            int16_t sample = kengine_pcm_output(mix[i]);
            *buffer++ = sample;
            *buffer++ = sample;
        }
#endif
        frames -= n;
    }
}
