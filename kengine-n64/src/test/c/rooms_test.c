/* Exercise the GL host's room lifetime with a synchronous, host-endian DFS stub. */
#include <assert.h>
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include "kengine_n64_world_mesh_types.h"

#define DFS_DEFAULT_LOCATION 0
#define DFS_ESUCCESS 0
#define KENGINE_ROOM_BYTES 80
#define KENGINE_ROOM_PACK_BYTES 160

static const KengineRoomEntry kengine_rooms[] = { { 1, 0, 80 }, { 2, 80, 80 } };
static int position, reads, file_size, bad_index, short_read, run_length = 3;
static int dfs_init(int base) { assert(base == 0); return 0; }
static int dfs_open(const char* path) { assert(!strcmp(path, "/rooms.bin")); return 7; }
static int dfs_close(int file) { assert(file == 7); return 0; }
static int dfs_size(int file) { assert(file == 7); return file_size; }
static int dfs_seek(int file, int offset, int origin) {
    assert(file == 7 && origin == SEEK_SET);
    position = offset;
    return 0;
}
static int dfs_read(void* buffer, int size, int count, int file) {
    assert(file == 7 && size == 1 && count == KENGINE_ROOM_BYTES);
    assert(((uintptr_t)buffer & 15) == 0);
    ++reads;
    const int words[20] = {
        position / 80 + 1, 3, 1, 1,
        [16] = run_length, 0xff123456
    };
    memcpy(buffer, words, sizeof(words));
    uint16_t indices[] = {0, 1, bad_index ? 3 : 2};
    memcpy((char*)buffer + 48, indices, sizeof(indices));
    return short_read ? 16 : count;
}

#include "kengine_n64_rooms.h"

int main(void) {
    init_rooms();
    assert(!load_room(1) && !reads);
    file_size = KENGINE_ROOM_PACK_BYTES;
    init_rooms();
    for (int i = 0; i < 100; ++i) {
        int id = i % 2 + 1;
        assert(load_room(id) && active_room.id == id);
        assert(active_room.indices[2] == 2 && active_room.run_count == 1);
        assert(active_room.runs[0] == 3 && (unsigned)active_room.runs[1] == 0xff123456u);
        assert(!load_room(0) && !load_room(3));
        assert(load_room(id) && reads == i + 1);
    }
    short_read = 1;
    assert(!load_room(1) && !active_room.id);
    short_read = 0;
    bad_index = 1;
    assert(!load_room(2) && !active_room.id);
    bad_index = 0;
    run_length = 6;
    assert(!load_room(1) && !active_room.id && room_loads == 100);
    run_length = 3;
    assert(load_room(2) && reads == 104 && room_loads == 101);
}
