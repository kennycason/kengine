#include <assert.h>
#include "../../main/c/kengine_n64_pcm.h"

static int samples[8] = {0, 1500, 520, 0, 980, 120, 380, 917};
static int remaining(int ch) { return samples[ch]; }

static void check_voice(void) {
    int16_t src[193];
    for (int i = 0; i < 193; ++i) src[i] = (int16_t)(300*i - 28000);
    int32_t whole[880] = {0}, split[880] = {0};
    KenginePcmVoice a = {0}, b = {0};
    kengine_pcm_start(&a, src, 193, 219, true);
    kengine_pcm_start(&b, src, 193, 219, true);
    kengine_pcm_add(&a, whole, 880);
    // Exercise the steady-gain fast path and unaligned loop boundaries.
    for (int i = 0; i < 880; i += 16) kengine_pcm_add(&b, split+i, 16);
    assert(memcmp(whole, split, sizeof(whole)) == 0);
    assert(a.pos == 880 % 193 && b.pos == a.pos && a.last == b.last);
    assert(whole[193] == 219 * src[0]);

    memset(whole, 0, sizeof(whole));
    kengine_pcm_start(&a, src, 193, 170, false);
    kengine_pcm_add(&a, whole, 880);
    assert(whole[192] == src[192] * 170);
    for (int i = 193; i < 880; ++i) assert(whole[i] == 0);
    assert(a.pos == a.count && a.last == 0);
}

static void check_fades(void) {
    const int16_t positive = 32767, negative = -32768;
    KenginePcmVoice v = {0};
    int32_t mix[5*128] = {0};
    kengine_pcm_start(&v, &positive, 1, 255, true);
    kengine_pcm_add(&v, mix, 128);
    kengine_pcm_volume(&v, 0);
    kengine_pcm_add(&v, mix+128, 128);
    kengine_pcm_volume(&v, 255);
    kengine_pcm_add(&v, mix+256, 128);
    kengine_pcm_start(&v, &negative, 1, 255, true);
    kengine_pcm_add(&v, mix+384, 128);
    kengine_pcm_start(&v, NULL, 0, 0, false);
    kengine_pcm_add(&v, mix+512, 128);
    assert(mix[127] == positive * 255 && mix[255] == 0);
    assert(mix[383] == mix[127] && mix[511] == negative * 255);
    assert(mix[639] == 0 && v.last == 0);
    for (int i = 1; i < 640; ++i) {
        int gap = mix[i] - mix[i-1];
        assert(gap > -132000 && gap < 132000);
    }
}

static void check_music_with_cues(void) {
    const int16_t chord[] = { 1300, -2200, 1500, 3100, -500 };
    const int16_t cue[] = { 25600, 12800 };
    KenginePcmVoice channels[2] = {0};
    int32_t scratch[KENGINE_PCM_BLOCK];
    int16_t out[2 * 367 + 1];
    out[2 * 367] = 123;
    kengine_pcm_start(&channels[0], chord, 5, 128, true);
    kengine_pcm_mix(channels, 2, scratch, out, 367);
    assert(out[2 * 366] == chord[366 % 5] / 2);
    assert(channels[0].pos == 367 % 5);

    // A cue starts on the same tick as a music gain change. The chord
    // continues at the previous position and the one-shot plays just once.
    kengine_pcm_volume(&channels[0], 0);
    kengine_pcm_start(&channels[1], cue, 2, 128, false);
    kengine_pcm_mix(channels, 2, scratch, out, 367);
    for (int i = 0; i < 367; ++i) {
        int sum = i < 127 ? chord[(367 + i) % 5] * (127 - i) : 0;
        if (i < 2) sum += cue[i] * (i + 1);
        assert(out[2 * i] == sum / 256 && out[2 * i + 1] == out[2 * i]);
    }
    assert(out[2 * 367] == 123);
    assert(channels[0].pos == 734 % 5 && channels[1].pos == 2);
    kengine_pcm_mix(channels, 2, scratch, out, 367);
    for (int i = 0; i < 2 * 367; ++i) assert(out[i] == 0);
    kengine_pcm_volume(&channels[0], 128);
    kengine_pcm_mix(channels, 2, scratch, out, 128);
    assert(out[2 * 127] == chord[(3 * 367 + 127) % 5] / 2);
}

static void check_limiter(void) {
    assert(kengine_pcm_output(22000 * 256) == 22000);
    int previous = 0;
    for (int x = 0; x <= 8 * 32768; ++x) {
        int output = kengine_pcm_output(x * 255);
        assert(output >= previous && output < 32240);
        assert(kengine_pcm_output(-x * 255) == -output);
        previous = output;
    }
}

int main(void) {
    check_voice();
    check_fades();
    check_music_with_cues();
    check_limiter();
    const int16_t src[] = { 13, -21, 34, -55 };
    int16_t dst[17];
    for (int loop = 0; loop < 2; ++loop) {
        for (int start = 0; start < 16; ++start) {
            kengine_copy_pcm(dst, 17, src, 4, start, loop);
            for (int i = 0; i < 17; ++i)
                assert(dst[i] == (loop || start+i < 4 ? src[(start+i)%4] : 0));
        }
    }
    kengine_copy_pcm(dst, 17, src, 0, 0, true);
    for (int i = 0; i < 17; ++i) assert(dst[i] == 0);
    assert(kengine_voice(8, remaining) == 3);
    samples[3] = 2000;
    assert(kengine_voice(8, remaining) == 5);
    return 0;
}
