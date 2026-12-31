#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#define KENGINE_N64_STREAM_IMA 1
#define DFS_ESUCCESS 0
static int reads, seeks, masked, corrupt;
static void disable_interrupts(void) { assert(!masked); masked = 1; }
static void enable_interrupts(void) { assert(masked); masked = 0; }
static int dfs_open(const char *name) { assert(!strcmp(name,"/m1.ima")); return 5; }
static int dfs_size(int file) { assert(file == 5); return 2048; }
static void dfs_close(int file) { assert(file == 5 && !masked); }
static int dfs_seek(int file, int pos, int origin) {
    assert(file == 5 && !masked && !pos && origin == SEEK_SET);
    ++seeks;
    return 0;
}
static int dfs_read(void *p, int size, int bytes, int file) {
    assert(!masked && size == 1 && bytes == 1024 && file == 5);
    uint8_t *b = p;
    memset(b,0,bytes);
    b[0] = ++reads;
    b[4] = 0xff;
    b[5] = 0xff;
    b[6] = corrupt ? 89 : 0;
    b[8] = 0x21;
    b[12] = 0xa9;
    return bytes;
}
#define KENGINE_N64_STREAM_MUSIC 1
#include "kengine_n64_pcm.h"

int main(void) {
    int32_t effects[1017] = {0};
    int16_t out[2034];
    for (int i = 1; i <= 150; ++i) {
        kengine_stream_service(1,200);
        assert(stream.written-stream.played <= STREAM_FRAMES);
        unsigned pos = stream.played % STREAM_FRAMES;
        assert(stream_pcm[pos][0] == i && stream_pcm[pos][1] == -1);
        assert(stream_pcm[(pos+1)%STREAM_FRAMES][0] == i+2);
        assert(stream_pcm[(pos+2)%STREAM_FRAMES][1] == -7);
        kengine_stream_mix(effects,out,1017);
    }
    assert(!stream.starved && seeks == reads/2);
    kengine_stream_service(0,0);
    corrupt = 1;
    kengine_stream_service(1,200);
    assert(stream.file == -1 && !stream.written);
    return 0;
}
