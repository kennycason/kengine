#pragma once

#include <stdint.h>
#include <stdio.h>

/* One producer on the main thread, one consumer in the CPU mixer. Only
 * publish complete stereo frames. The AI fallback never calls DragonFS
 * or touches a DMA in flight. Unsigned subtraction survives cursor wrap. */
#define STREAM_FRAMES 65536u  /* 2.97 s at 22,050 Hz, including world generation */
#define STREAM_CHUNK 1024u
static int16_t stream_pcm[STREAM_FRAMES][2] __attribute__((aligned(16)));
#ifdef KENGINE_N64_STREAM_IMA
/* FFmpeg adpcm_ima_wav, two little-endian channel headers followed by
 * alternating four-byte groups. Each block restarts the predictors. */
#define STREAM_EXT ".ima"
#define STREAM_BYTES 1024
#define STREAM_SAMPLES 1017
static uint8_t encoded[STREAM_BYTES] __attribute__((aligned(16)));

static int kengine_decode_ima(unsigned offset) {
    static const int16_t steps[] = {
        7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,
        60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,
        307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,
        1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,
        4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,
        12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767
    };
    static const int8_t adjust[] = {-1,-1,-1,-1,2,4,6,8};
    for (int ch = 0; ch < 2; ++ch) {
        const uint8_t *header = encoded + 4*ch;
        int sample = (int16_t)(header[0] | header[1] << 8);
        int index = header[2];
        if (index > 88) return 0;
        unsigned pos = offset;
        stream_pcm[pos++][ch] = sample;
        for (int group = 8 + 4*ch; group < STREAM_BYTES; group += 8) {
            for (int i = 0; i < 4; ++i) {
                unsigned pair = encoded[group+i];
                for (int half = 0; half < 2; ++half, pair >>= 4) {
                    unsigned m = pair & 7;
                    int diff = ((2*m+1)*steps[index]) >> 3;
                    sample += pair & 8 ? -diff : diff;
                    sample = sample < -32768 ? -32768 : sample > 32767 ? 32767 : sample;
                    index += adjust[m];
                    index = index < 0 ? 0 : index > 88 ? 88 : index;
                    stream_pcm[pos++ % STREAM_FRAMES][ch] = sample;
                }
            }
        }
    }
    return 1;
}
#else
#define STREAM_EXT ".pcm"
#define STREAM_BYTES 4
#define STREAM_SAMPLES 1
#endif

static struct {
    volatile uint32_t written, played;
    int file, remaining, length, id;
    volatile int gain, target;
    volatile unsigned starved;
} stream = { .file = -1 };

static void kengine_stream_close(void) {
    int file = stream.file;
    disable_interrupts();
    stream.file = -1;
    stream.played = stream.written = 0;
    stream.gain = stream.target = 0;
    enable_interrupts();
    if (file >= 0) dfs_close(file);
}

/* Only the foreground changes the requested ID. Read ahead even while
 * paused, so a slow world generation or render can drain the ring safely. */
static void kengine_stream_service(int id, int volume) {
    if (id != stream.id) {
        kengine_stream_close();
        stream.id = id;
        if (!id) return;
        char name[24];
        snprintf(name, sizeof(name), "/m%d" STREAM_EXT, id);
        int file = dfs_open(name);
        if (file < 0) return;
        int bytes = dfs_size(file);
        if (bytes <= 0 || bytes % STREAM_BYTES) {
            dfs_close(file);
            return;
        }
        stream.remaining = stream.length = bytes / STREAM_BYTES * STREAM_SAMPLES;
        stream.file = file;
    }
    if (stream.file < 0) return;
    stream.target = volume * 128;
    uint32_t free_frames = STREAM_FRAMES - (stream.written - stream.played);
#ifdef KENGINE_N64_STREAM_IMA
    // Limit initial decoding work per frame. The AI callback sees only decoded PCM.
    if (free_frames > 4*STREAM_SAMPLES) free_frames = 4*STREAM_SAMPLES;
    while (free_frames >= STREAM_SAMPLES) {
        unsigned offset = stream.written % STREAM_FRAMES;
        unsigned n = STREAM_SAMPLES;
        if (dfs_read(encoded, 1, STREAM_BYTES, stream.file) != STREAM_BYTES ||
                !kengine_decode_ima(offset)) {
#else
    // Finish whole chunks even when a file wraps in the middle of one.
    free_frames -= free_frames % STREAM_CHUNK;
    while (free_frames > 0) {
        unsigned offset = stream.written % STREAM_FRAMES;
        unsigned n = STREAM_CHUNK - offset % STREAM_CHUNK;
        if (n > (unsigned)stream.remaining) n = stream.remaining;
        int bytes = (int)n * 4;
        if (dfs_read(stream_pcm[offset], 1, bytes, stream.file) != bytes) {
#endif
            kengine_stream_close();
            return;
        }
        disable_interrupts();
        stream.written += n;
        enable_interrupts();
        free_frames -= n;
        stream.remaining -= n;
        if (stream.remaining == 0) {
            if (dfs_seek(stream.file, 0, SEEK_SET) != DFS_ESUCCESS) {
                kengine_stream_close();
                return;
            }
            stream.remaining = stream.length;
        }
    }
}

/* Add the mono effects to each side before the existing soft limiter. */
static inline void kengine_stream_mix(const int32_t *mix, int16_t *out, int n) {
    uint32_t pos = stream.played;
    int ready = (int)(stream.written - pos);
    if (ready < n && (pos || ready)) ++stream.starved;
    if (ready > n) ready = n;
    int gain = stream.gain, target = stream.target;
    for (int i = 0; i < ready; ++i) {
        int step = target - gain;
        gain += step > 255 ? 255 : step < -255 ? -255 : step;
        const int16_t *frame = stream_pcm[(pos + i) % STREAM_FRAMES];
        *out++ = kengine_pcm_output(mix[i] + ((frame[0] * gain) >> 7));
        *out++ = kengine_pcm_output(mix[i] + ((frame[1] * gain) >> 7));
    }
    for (int i = ready; i < n; ++i) {
        int16_t sample = kengine_pcm_output(mix[i]);
        *out++ = sample;
        *out++ = sample;
    }
    stream.gain = gain;
    stream.played = pos + ready;
}
