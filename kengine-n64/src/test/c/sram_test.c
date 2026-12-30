#include <assert.h>
#include <string.h>
#include <stdint.h>

static uint8_t cart[32768];
static int bytes_left = 1000000;
static int cart_read(void *dst, int offset, int length) {
    assert(offset >= 0 && offset+length <= (int)sizeof(cart));
    memcpy(dst, cart+offset, length);
    return 1;
}
static int cart_write(const void *src, int offset, int length) {
    assert(offset >= 0 && offset+length <= (int)sizeof(cart));
    int n = bytes_left < length ? bytes_left : length;
    memcpy(cart+offset, src, n);
    bytes_left -= n;
    return n == length;
}
#include "kengine_n64_sram.h"

int main(void) {
    memset(cart, 0xff, sizeof cart);
    cart_init();
    char buf[BANK] = {0};
    assert(!kengine_n64_storage_exists("a.run"));
    assert(!kengine_n64_storage_save("12345678901234567890123456789012", buf, 1));
    assert(!kengine_n64_storage_save("a.run", buf, BANK-HEADER+1));
    assert(kengine_n64_storage_save("a.run", "old", 4));
    assert(cart[34] == 0xff);
    cart[34] = 0x12;
    cart[35] = 0x34;
    cart_init();
    assert(kengine_n64_storage_load("a.run", buf, 4) == 4 && !strcmp(buf,"old"));
    assert(kengine_n64_storage_save("b.run", NULL, 0));
    cart_init();
    assert(kengine_n64_storage_load("b.run", NULL, 0) == 0);
    assert(kengine_n64_storage_load("a.run", NULL, 0) == 4);
    assert(kengine_n64_storage_load("a.run", buf, 3) == -1);
    for (int cut = 0; cut < BANK+4; ++cut) {
        bytes_left = cut;
        assert(!kengine_n64_storage_save("a.run", "new", 4));
        cart_init();
        assert(kengine_n64_storage_load("a.run", buf, 4) == 4 && !strcmp(buf,"old"));
    }
    bytes_left = 1000000;
    assert(kengine_n64_storage_save("a.run", "new", 4));
    cart_init();
    assert(kengine_n64_storage_load("a.run", buf, 4) == 4 && !strcmp(buf,"new"));
    cart[cart_offset(1)+HEADER] ^= 1;
    cart_init();
    assert(kengine_n64_storage_load("a.run", buf, 4) == 4 && !strcmp(buf,"old"));
    bytes_left = BANK;
    assert(!kengine_n64_storage_delete("a.run"));
    cart_init();
    assert(kengine_n64_storage_load("a.run", buf, 4) == 4 && !strcmp(buf,"old"));
    bytes_left = 1000000;
    assert(kengine_n64_storage_delete("a.run"));
    cart_init();
    assert(!kengine_n64_storage_exists("a.run"));
    for (char key[] = "0"; key[0] < '7'; ++key[0])
        assert(kengine_n64_storage_save(key, buf, BANK-HEADER));
    assert(!kengine_n64_storage_save("full", buf, 1));
    cart_init();
    assert(kengine_n64_storage_load("6", buf, BANK) == BANK-HEADER);
    assert(kengine_n64_storage_exists("b.run"));
    return 0;
}
