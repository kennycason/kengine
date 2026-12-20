#!/usr/bin/env sh
set -eu

module_dir="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
test_dir="$(mktemp -d "${TMPDIR:-/tmp}/kengine-n64-stubs.XXXXXX")"
trap 'rm -rf "$test_dir"' EXIT HUP INT TERM

if [ "$(uname -s)" = Darwin ]; then
    set -- "$(xcrun --find clang)" -isysroot "$(xcrun --sdk macosx --show-sdk-path)"
else
    set -- "${CC:-gcc}"
fi
"$@" -std=c11 -ffreestanding -Wall -Wextra -Werror \
    "$module_dir/src/test/c/kotlin_printf_o32_test.c" -o "$test_dir/printf-test"
"$test_dir/printf-test"
echo "N64 printf argument packing tests passed."
