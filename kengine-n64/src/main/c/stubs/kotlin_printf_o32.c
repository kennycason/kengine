typedef unsigned int size_t;
typedef __builtin_va_list va_list;

extern void* malloc(size_t size);
extern void free(void* ptr);
extern int kengine_n64_vsnprintf_o64(char*, size_t, const char*, const void*);

/* O32 uses four-byte variadic slots; libdragon's O64 libc uses eight-byte
 * slots and writes a larger register save area. Repack only Kotlin's calls,
 * then cross the ABI boundary through a non-variadic, four-argument function.
 * Positional arguments are not used by the Kotlin runtime and are rejected.
 */
static int pack_arguments(const char* format, va_list arguments,
                          unsigned long long* slots) {
    unsigned int count = 0;
#define PACK(value) do { \
    if (count >= ((unsigned int)-1) / sizeof(*slots)) return -1; \
    if (slots) slots[count] = (unsigned long long)(value); \
    ++count; \
} while (0)

    for (const char* p = format; *p; ++p) {
        if (*p != '%') continue;
        ++p;
        if (*p == '%') continue;
        while (*p == '-' || *p == '+' || *p == ' ' || *p == '#' ||
               *p == '0' || *p == '\'') ++p;
        if (*p == '*') {
            int width = __builtin_va_arg(arguments, int);
            PACK(width);
            ++p;
        } else {
            while (*p >= '0' && *p <= '9') ++p;
        }
        if (*p == '.') {
            ++p;
            if (*p == '*') {
                int precision = __builtin_va_arg(arguments, int);
                PACK(precision);
                ++p;
            } else {
                while (*p >= '0' && *p <= '9') ++p;
            }
        }

        char length = 0;
        if (*p == 'h') {
            ++p;
            if (*p == 'h') ++p;
        } else if (*p == 'l') {
            length = *p++;
            if (*p == 'l') { length = 'q'; ++p; }
        } else if (*p == 'j' || *p == 'z' || *p == 't' || *p == 'L') {
            length = *p++;
        }

        unsigned long long value;
        switch (*p) {
            case 'd': case 'i':
                if (length == 'q' || length == 'j')
                    value = __builtin_va_arg(arguments, long long);
                else if (length == 'l')
                    value = __builtin_va_arg(arguments, long);
                else
                    value = __builtin_va_arg(arguments, int);
                break;
            case 'u': case 'o': case 'x': case 'X':
                if (length == 'q' || length == 'j')
                    value = __builtin_va_arg(arguments, unsigned long long);
                else if (length == 'l')
                    value = __builtin_va_arg(arguments, unsigned long);
                else
                    value = __builtin_va_arg(arguments, unsigned int);
                break;
            case 'c':
                value = __builtin_va_arg(arguments, int);
                break;
            case 's': case 'p': case 'n':
                value = (__UINTPTR_TYPE__)__builtin_va_arg(arguments, void*);
                break;
            case 'a': case 'A': case 'e': case 'E':
            case 'f': case 'F': case 'g': case 'G': {
                union { double number; unsigned long long bits; } number;
                if (length == 'L')
                    number.number = __builtin_va_arg(arguments, long double);
                else
                    number.number = __builtin_va_arg(arguments, double);
                value = number.bits;
                break;
            }
            default:
                return -1;
        }
        PACK(value);
    }
#undef PACK
    return (int)count;
}

int kengine_n64_vsnprintf_o32(char* destination, size_t capacity,
                             const char* format, va_list arguments) {
    va_list copy;
    __builtin_va_copy(copy, arguments);
    int count = pack_arguments(format, copy, 0);
    __builtin_va_end(copy);
    unsigned long long local_slots[32];
    unsigned long long* slots = local_slots;
    if (count > 32) slots = malloc((size_t)count * sizeof(*slots));
    if (count < 0 || !slots) {
        if (capacity) destination[0] = '\0';
        return -1;
    }
    __builtin_va_copy(copy, arguments);
    pack_arguments(format, copy, slots);
    __builtin_va_end(copy);
    int result = kengine_n64_vsnprintf_o64(destination, capacity, format, slots);
    if (slots != local_slots) free(slots);
    return result;
}

int kengine_n64_snprintf_o32(char* destination, size_t capacity,
                            const char* format, ...) {
    va_list arguments;
    __builtin_va_start(arguments, format);
    int result = kengine_n64_vsnprintf_o32(destination, capacity, format, arguments);
    __builtin_va_end(arguments);
    return result;
}
