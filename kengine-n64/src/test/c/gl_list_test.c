#include <assert.h>
#include <stdint.h>
#include "../../main/c/kengine_n64_gl_list.h"

/* Simulate a dirty heap with a guard word after the requested allocation. */
static uint32_t heap[8192 + 1];
void *__real_malloc_uncached(size_t size) {
    if (size >= sizeof(heap)) return NULL;
    memset(heap, 0xa5, sizeof(heap));
    return heap;
}

static void test_color_batch(void) {
    static KengineGlColorBatch batch;
    static uint16_t indices[WORLD3D_GL_BATCH_CORNERS];
    static const int16_t xyz[] = {-4,5,6, 1,0,0, 0,1,0, 0,0,1};
    static const int colors[] = {0x0000ff,0x00ff00,0xff0000,0,0,0x804020};
    static const int triangles[] = {
        0,1,2,0, 2,3,0,0, 0,2,3,5, 3,1,0,1, 0,1,3,2, 3,2,0,3, 0,1,2,4
    };
    KengineWorldMesh mesh = {
        .vertex_count = 4, .triangle_count = 7, .color_count = 6, .vertex_stride = 3,
        .vertices = xyz, .triangles = triangles, .colors = colors
    };
    memset(&batch, 0xa5, sizeof(batch));
    assert(kengine_pack_color_batch(&mesh, &batch, indices));
    assert(indices[0] == indices[5] && indices[0] != indices[6]);
    for (int i = 0; i < 21; ++i) {
        const int* tri = triangles + (i / 3) * 4;
        const KengineGlColorVertex* v = &batch.vertices[indices[i]];
        assert(memcmp(v->xyz, &xyz[tri[i%3] * 3], sizeof(v->xyz)) == 0);
        for (int k = 0; k < 3; ++k) {
            int channel = (colors[tri[3]] >> (8 * k)) & 255;
            assert(v->rgba[k] == (int)(channel / 255.0f * 32767));
        }
        assert(v->rgba[3] == 32767);
    }
    mesh.texture_count = 1;
    assert(!kengine_pack_color_batch(&mesh, &batch, indices));
    mesh.texture_count = 0;
    mesh.color_count = 5;
    assert(!kengine_pack_color_batch(&mesh, &batch, indices));
    mesh.color_count = 6;
    mesh.triangle_count = WORLD3D_GL_INDEX_BATCH_TRIANGLES + 1;
    assert(!kengine_pack_color_batch(&mesh, &batch, indices));

    // Every triangle changes color and shares all its positions.
    static int worst[WORLD3D_GL_INDEX_BATCH_TRIANGLES * 4];
    mesh.triangle_count--;
    mesh.triangles = worst;
    for (int i = 0; i < mesh.triangle_count; ++i) {
        worst[4*i+1] = 1;
        worst[4*i+2] = 2;
        worst[4*i+3] = i % 6;
    }
    assert(kengine_pack_color_batch(&mesh, &batch, indices));
    for (int i = 0; i < WORLD3D_GL_BATCH_CORNERS; ++i) assert(indices[i] == i);
}

int main(void) {
    test_color_batch();
    const uint32_t dirty = 0xa5a5a5a5;
    for (int pass = 0; pass < 2; ++pass) {
        kengine_recording_mesh = true;
        // Initial RSPQ block and progressively larger command chunks.
        for (size_t words = 64; words <= 8192; words *= 2) {
            uint32_t *chunk = __wrap_malloc_uncached(words * sizeof(*chunk));
            assert(chunk == heap);
            for (size_t i = 0; i < words; ++i) assert(chunk[i] == 0);
            assert(heap[words] == dirty);
        }
        assert(__wrap_malloc_uncached(sizeof(heap)) == NULL);
        kengine_recording_mesh = false;
        assert(__wrap_malloc_uncached(256) == heap);
        assert(heap[0] == dirty && heap[63] == dirty);
    }
}
