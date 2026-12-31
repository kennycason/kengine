#include <assert.h>
#include <stdio.h>
#include <stdint.h>
#include <string.h>

#define KENGINE_N64_STREAM_MUSIC 1
#define DFS_ESUCCESS 0
#define LENGTH 32803
static int masked, open_file, cursor, short_read, seeks;
static void disable_interrupts(void) { assert(!masked); masked = 1; }
static void enable_interrupts(void) { assert(masked); masked = 0; }
static int dfs_open(const char *name) {
    assert(!open_file && !masked);
    cursor = 0;
    if (!strcmp(name, "/m-42.pcm")) return open_file = 1;
    if (!strcmp(name, "/m50.pcm")) return open_file = 2;
    return -1;
}
static int dfs_size(int file) { assert(file == open_file); return LENGTH * 4; }
static void dfs_close(int file) { assert(!masked && file == open_file); open_file = 0; }
static int dfs_seek(int file, int pos, int origin) {
    assert(!masked && file == open_file && pos == 0 && origin == SEEK_SET);
    assert(cursor == LENGTH);
    cursor = 0;
    ++seeks;
    return DFS_ESUCCESS;
}
static int sample(int position, int file) { return 37 + position % 512 + file * 512; }
static int dfs_read(void *ptr, int size, int bytes, int file) {
    assert(!masked && file == open_file && size == 1 && bytes % 4 == 0);
    if (short_read) return bytes-4;
    int16_t *out = ptr;
    for (int i = 0; i < bytes / 4; ++i) {
        assert(cursor < LENGTH);
        int v = sample(cursor++,file);
        *out++ = v;
        *out++ = -v;
    }
    return bytes;
}

#include "kengine_n64_pcm.h"

int main(void) {
    int32_t mix[KENGINE_PCM_BLOCK];
    KenginePcmVoice voices[2] = {0};
    const int16_t fx = 512;
    kengine_pcm_start(&voices[1], &fx, 1, 128, true);
    int16_t out[880*2];
    int t = 0;
    for (int b = 0; b < 340; ++b) {
        const int level = b < 170 ? 197 : 99;
        kengine_stream_service(-42,level);
        int n = b % 2 ? 880 : 867;
        kengine_pcm_mix(voices,2,mix,out,n);
        for (int i = 0; i < n; ++i, ++t) {
            if (i < 128 && (b == 0 || b == 170)) continue;
            int v = sample(t%LENGTH,1) * level;
            assert(out[i*2] == (65536+v)/256);
            assert(out[i*2+1] == (65536-v)/256);
        }
    }
    assert(seeks > 8 && !stream.starved && stream.played == (unsigned)t);

    // A new ID flushes read-ahead from the old song. During a long stall
    // preserve the effects and resume the track at its first unread sample.
    kengine_stream_service(50,128);
    assert(stream.played == 0 && open_file == 2);
    for (unsigned i=0; i<STREAM_FRAMES; i+=128) kengine_pcm_mix(voices,2,mix,out,128);
    assert(!stream.starved);
    kengine_pcm_mix(voices,2,mix,out,128);
    assert(stream.starved == 1 && out[0] == 256 && out[1] == 256);
    kengine_stream_service(50,128);
    kengine_pcm_mix(voices,2,mix,out,128);
    int v = sample(STREAM_FRAMES%LENGTH,2) * 128;
    assert(out[0] == (65536+v)/256 && out[1] == (65536-v)/256);
    kengine_stream_service(0,0);
    assert(!open_file && !stream.played && !stream.written);
    kengine_stream_service(7,128);
    assert(!open_file);
    short_read = 1;
    kengine_stream_service(50,128);
    assert(!open_file && !stream.written);
    return 0;
}
