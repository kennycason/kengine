#pragma once

#include <stdint.h>
#include <string.h>

/* The host supplies cache-coherent cart_read/cart_write. Each slot owns two
 * banks. Commit the magic last so an interrupted update leaves its predecessor
 * usable. All numeric fields are big endian, independent of compiler layout. */
/* The EverDrive register probe can alias SRAM word 0x20 (observed as
 * 0x00001234 on cold boot in ares). Leave the first page untouched. */
enum { CART_BASE = 256, SLOT_COUNT = 8, BANK = (32768-CART_BASE)/(2*SLOT_COUNT),
       HEADER = 64, KEY_BYTES = 32,
       MAGIC = 0x4b535201, DELETED = 0xffff };
typedef struct {
    char key[KEY_BYTES];
    uint32_t generation;
    int bank, size;
} CartSlot;
static CartSlot cart_slots[SLOT_COUNT];
static _Alignas(16) uint8_t record[BANK], verify[BANK];
static int cart_ready;

static int cart_offset(int bank) { return CART_BASE + bank*BANK; }
static uint32_t cart_get(const uint8_t *p) {
    return ((uint32_t)p[0]<<24) | ((uint32_t)p[1]<<16) | ((uint32_t)p[2]<<8) | p[3];
}
static void cart_put(uint8_t *p, uint32_t v) {
    p[0] = v>>24; p[1] = v>>16; p[2] = v>>8; p[3] = v;
}
static uint32_t cart_checksum(const uint8_t *p) {
    uint32_t hash = 2166136261u;
    for (int i = 8; i < BANK; ++i) hash = (hash ^ p[i]) * 16777619u;
    return hash;
}
static int cart_valid(const uint8_t *p) {
    uint32_t size = cart_get(p+12);
    return cart_get(p) == MAGIC && (size <= BANK-HEADER || size == DELETED)
        && p[16] && !p[16+KEY_BYTES-1] && cart_get(p+4) == cart_checksum(p);
}
static void cart_init(void) {
    cart_ready = 0;
    for (int i = 0; i < SLOT_COUNT; ++i) {
        CartSlot *slot = &cart_slots[i];
        *slot = (CartSlot){ .bank = -1, .size = DELETED };
        for (int bank = i*2; bank < i*2+2; ++bank) {
            if (!cart_read(record, cart_offset(bank), BANK)) return;
            if (!cart_valid(record)) continue;
            uint32_t generation = cart_get(record+8);
            if (slot->bank >= 0 && (int32_t)(generation - slot->generation) <= 0) continue;
            slot->bank = bank;
            slot->generation = generation;
            slot->size = cart_get(record+12);
            memcpy(slot->key, record+16, KEY_BYTES);
        }
    }
    cart_ready = 1;
}
static CartSlot *cart_find(const char *key, int allocate) {
    if (!cart_ready || !key || !*key || strlen(key) >= KEY_BYTES) return NULL;
    CartSlot *free_slot = NULL;
    for (int i = 0; i < SLOT_COUNT; ++i) {
        CartSlot *s = &cart_slots[i];
        if (s->size == DELETED) {
            if (!free_slot) free_slot = s;
        } else if (!strcmp(key, s->key)) return s;
    }
    return allocate ? free_slot : NULL;
}
static int cart_commit(CartSlot *slot, const char *key, const void *data, int size) {
    int bank = slot->bank < 0 ? (int)(slot-cart_slots)*2 : slot->bank ^ 1;
    memset(record, 0, BANK);
    cart_put(record+8, slot->generation+1);
    cart_put(record+12, size);
    strcpy((char *)record+16, key);
    if (size && size != DELETED) memcpy(record+HEADER, data, size);
    cart_put(record+4, cart_checksum(record));
    if (!cart_write(record, cart_offset(bank), BANK)) return 0;
    cart_put(record, MAGIC);
    if (!cart_write(record, cart_offset(bank), 8) || !cart_read(verify, cart_offset(bank), BANK)
        || memcmp(record, verify, BANK)) return 0;
    slot->bank = bank;
    slot->generation++;
    slot->size = size;
    strcpy(slot->key, key);
    return 1;
}
int kengine_n64_storage_exists(const char *key) {
    return cart_find(key, 0) != NULL;
}
int kengine_n64_storage_load(const char *key, void *dst, int capacity) {
    CartSlot *slot = cart_find(key, 0);
    if (!slot) return -1;
    if (!dst) return slot->size;
    if (capacity < slot->size || !cart_read(record, cart_offset(slot->bank), BANK)
        || !cart_valid(record) || cart_get(record+8) != slot->generation
        || (int)cart_get(record+12) != slot->size || strcmp(key, (char *)record+16)) return -1;
    memcpy(dst, record+HEADER, slot->size);
    return slot->size;
}
int kengine_n64_storage_save(const char *key, const void *data, int size) {
    if (size < 0 || size > BANK-HEADER || (size && !data)) return 0;
    CartSlot *slot = cart_find(key, 1);
    return slot && cart_commit(slot, key, data, size);
}
int kengine_n64_storage_delete(const char *key) {
    CartSlot *slot = cart_find(key, 0);
    if (!slot) return cart_ready;
    if (!cart_commit(slot, key, NULL, DELETED)) return 0;
    /* Retire the old copy too. Losing the tombstone mustn't revive a dead run. */
    memset(record, 0, 8);
    return cart_write(record, cart_offset(slot->bank ^ 1), 8);
}
