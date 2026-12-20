#pragma once

/* Private to the GL host. N64World emits big-endian, 16-byte aligned sections:
 * id/counts, signed XYZ, unsigned indices, then (index count, ABGR) runs. */
static union {
    int words[KENGINE_ROOM_BYTES / 4];
    int16_t xyz[KENGINE_ROOM_BYTES / 2];
    uint16_t indices[KENGINE_ROOM_BYTES / 2];
} __attribute__((aligned(16))) room_buffer;

static struct {
    int id;
    const int16_t* vertices;
    const uint16_t* indices;
    const int* runs;
    int run_count;
} active_room;

static int room_file = -1;
static unsigned room_loads;

static void init_rooms(void) {
    if (dfs_init(DFS_DEFAULT_LOCATION) != DFS_ESUCCESS) return;
    int file = dfs_open("/rooms.bin");
    if (file < 0) return;
    if (dfs_size(file) != KENGINE_ROOM_PACK_BYTES) {
        dfs_close(file);
        return;
    }
    room_file = file;
}

static bool decode_room(const KengineRoomEntry* entry) {
    const int* data = room_buffer.words;
    int vertices = data[1], triangles = data[2], colors = data[3];
    if (data[0] != entry->mesh_id || vertices < 3 || vertices > 65536 ||
        triangles <= 0 || triangles > entry->length / 6 ||
        colors <= 0 || colors > triangles) return false;

    int index_offset = 16 + ((vertices * 6 + 15) & ~15);
    int run_offset = index_offset + ((triangles * 6 + 15) & ~15);
    if (run_offset + ((colors * 8 + 15) & ~15) != entry->length) return false;
    const uint16_t* indices = room_buffer.indices + index_offset / 2;
    const int* runs = data + run_offset / 4;
    for (int i = 0; i < triangles * 3; ++i) {
        if (indices[i] >= vertices) return false;
    }
    int remaining = triangles * 3;
    for (int i = 0; i < colors; ++i) {
        int count = runs[i * 2];
        if (count <= 0 || count > remaining || count % 3 != 0) return false;
        remaining -= count;
    }
    if (remaining) return false;

    active_room.id = entry->mesh_id;
    active_room.vertices = room_buffer.xyz + 8;
    active_room.indices = indices;
    active_room.runs = runs;
    active_room.run_count = colors;
    return true;
}

static bool load_room(int id) {
    if (id == 0 || room_file < 0) return false;
    if (active_room.id == id) return true;
    for (size_t i = 0; i < sizeof(kengine_rooms) / sizeof(kengine_rooms[0]); ++i) {
        const KengineRoomEntry* entry = &kengine_rooms[i];
        if (entry->mesh_id != id) continue;
        int length = entry->length;
        if (length < 16 || length > KENGINE_ROOM_BYTES || (length & 15) ||
            entry->offset < 0 || entry->offset > KENGINE_ROOM_PACK_BYTES - length ||
            dfs_seek(room_file, entry->offset, SEEK_SET) != DFS_ESUCCESS) return false;

        /* The prior scene completed rdpq_detach_wait(). Invalidate before
         * overwriting, so a short read cannot return stale geometry. */
        active_room.id = 0;
        if (dfs_read(&room_buffer, 1, length, room_file) != length || !decode_room(entry)) return false;
        ++room_loads;
        return true;
    }
    return false;
}
