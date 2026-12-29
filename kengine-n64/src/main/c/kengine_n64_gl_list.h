#pragma once
#include <stdbool.h>
#include <string.h>
#include "kengine_n64_world_mesh_types.h"

/* libdragon preview 69d4326 records RSPQ blocks in uncleared chunks.
 * GL's gl_asm_vtx_loader emits only the instructions needed by the current
 * vertex format, but GLCmd_SetVtxLoader DMAs a fixed-size program to IMEM.
 * Any unwritten words must be zero (RSP NOP), even on a reused heap page.
 *
 * Scope --wrap=malloc_uncached to first-time mesh recording. Start before
 * glNewList, since the first chunk is allocated before RSPQ sets its
 * recording flag. Later chunks are allocated inside glDrawElements.
 * Cached draws and other allocations keep the SDK's normal behavior. */
static bool kengine_recording_mesh;

void *__real_malloc_uncached(size_t size);

void *__wrap_malloc_uncached(size_t size) {
    void *buffer = __real_malloc_uncached(size);
    if (buffer && kengine_recording_mesh) memset(buffer, 0, size);
    return buffer;
}

/* In this SDK, recording six separate material draws can grow the RDPQ
 * chain by 16 KiB even for a 14-triangle mesh. Pack small flat-colored
 * meshes into one indexed draw. The RSPQ list copies the vertex data, so
 * all lists can share one bounded scratch buffer during compilation. */
#define WORLD3D_GL_INDEX_BATCH_TRIANGLES 256
#define WORLD3D_GL_BATCH_CORNERS (3 * WORLD3D_GL_INDEX_BATCH_TRIANGLES)

typedef struct {
    int16_t xyz[3];
    int16_t rgba[4];
} KengineGlColorVertex;

typedef struct {
    KengineGlColorVertex vertices[WORLD3D_GL_BATCH_CORNERS];
    uint16_t remap[WORLD3D_GL_BATCH_CORNERS];
} KengineGlColorBatch;

static bool kengine_pack_color_batch(const KengineWorldMesh* mesh,
                                     KengineGlColorBatch* batch, uint16_t* indices) {
    if (mesh->texture_count || mesh->color_count < 6 ||
        mesh->triangle_count <= 0 || mesh->triangle_count > WORLD3D_GL_INDEX_BATCH_TRIANGLES ||
        mesh->vertex_count <= 0 || mesh->vertex_count > WORLD3D_GL_BATCH_CORNERS) return false;

    memset(batch->remap, 0, mesh->vertex_count * sizeof(*batch->remap));
    int count = 0, run_start = 0, previous = -1;
    for (int i = 0; i < mesh->triangle_count; ++i) {
        const int* tri = mesh->triangles + i * 4;
        int material = tri[3];
        if (material < 0 || material >= mesh->color_count) return false;
        if (material != previous) {
            run_start = count;
            previous = material;
        }
        uint32_t color = mesh->colors[material];
        for (int j = 0; j < 3; ++j) {
            int source = tri[j];
            if (source < 0 || source >= mesh->vertex_count) return false;
            /* One-based indices let zero mean unseen. A vertex shared by
             * two materials needs a fresh copy at the color boundary. */
            if (batch->remap[source] <= run_start) {
                KengineGlColorVertex* v = &batch->vertices[count++];
                memcpy(v->xyz, mesh->vertices + source * mesh->vertex_stride, sizeof(v->xyz));
                for (int k = 0; k < 3; ++k)
                    v->rgba[k] = ((color >> (k * 8)) & 255) * 32767 / 255;
                v->rgba[3] = 32767;
                batch->remap[source] = count;
            }
            indices[i * 3 + j] = batch->remap[source] - 1;
        }
    }
    return true;
}
