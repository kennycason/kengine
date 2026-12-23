#include <assert.h>
#include "../../main/c/kengine_n64_pcm.h"

static int samples[8] = {0, 1500, 520, 0, 980, 120, 380, 917};
static int remaining(int ch) { return samples[ch]; }

int main(void) {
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
