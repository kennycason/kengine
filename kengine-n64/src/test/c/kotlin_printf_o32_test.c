#include "../../main/c/stubs/kotlin_printf_o32.c"

static unsigned long long expected[40];
static int expected_count;
static int host_calls;
static int failures;

int kengine_n64_vsnprintf_o64(char* destination, size_t capacity,
                             const char* format, const void* arguments) {
    (void)destination; (void)capacity; (void)format;
    const unsigned long long* slots = arguments;
    ++host_calls;
    for (int i = 0; i < expected_count; ++i) {
        if (slots[i] != expected[i]) ++failures;
    }
    return 123;
}

static int call_vsnprintf(char* destination, size_t capacity,
                          const char* format, ...) {
    va_list arguments;
    __builtin_va_start(arguments, format);
    int result = kengine_n64_vsnprintf_o32(destination, capacity, format, arguments);
    __builtin_va_end(arguments);
    return result;
}

int main(void) {
    char buffer[16];
    char text[] = "text";
    int number = 0;
    expected_count = 12;
    expected[0] = -42LL;
    expected[1] = 0xffffffffULL;
    expected[2] = -0x123456789LL;
    expected[3] = 0xfedcba9876543210ULL;
    expected[4] = (__UINTPTR_TYPE__)text;
    expected[5] = (__UINTPTR_TYPE__)&number;
    expected[6] = 'Q';
    expected[7] = 123;
    expected[8] = -17LL;
    expected[9] = -88LL;
    expected[10] = 0x123456789ULL;
    expected[11] = (__UINTPTR_TYPE__)&number;
    if (kengine_n64_snprintf_o32(buffer, sizeof(buffer),
            "%d %u %lld %llu %s %p %c %zu %td %ld %ju %n", -42,
            0xffffffffU, -0x123456789LL, 0xfedcba9876543210ULL, text,
            (void*)&number, 'Q', 123U, -17, -88L, 0x123456789ULL, &number) != 123)
        return 1;

    expected_count = 5;
    expected[0] = -8LL;
    expected[1] = 3;
    expected[2] = 0x3ff4000000000000ULL; /* 1.25 */
    expected[3] = 0x4004000000000000ULL; /* 2.5 */
    expected[4] = 0x400e000000000000ULL; /* 3.75 */
    if (call_vsnprintf(buffer, sizeof(buffer), "%+0*.*f %% %a %Lf",
                      -8, 3, 1.25, 2.5, (long double)3.75) != 123)
        return 2;

    expected_count = 34;
    for (int i = 0; i < expected_count; ++i) expected[i] = i + 1;
    if (kengine_n64_snprintf_o32(buffer, sizeof(buffer),
            "%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d%d",
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17,
            18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34) != 123)
        return 3;

    expected_count = 0;
    if (kengine_n64_snprintf_o32(0, 0, "literal %%") != 123) return 4;
    int calls_before_error = host_calls;
    buffer[0] = 'x';
    if (kengine_n64_snprintf_o32(buffer, sizeof(buffer), "%1$d", 1) != -1 || buffer[0]) return 5;
    if (kengine_n64_snprintf_o32(0, 0, "%") != -1) return 6;
    if (host_calls != calls_before_error || failures) return 7;
    return 0;
}
