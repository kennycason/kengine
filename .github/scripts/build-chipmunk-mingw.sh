#!/usr/bin/env bash
# MSYS2 no longer packages Chipmunk for Kotlin/Native's MINGW64 runtime.
set -euo pipefail

# GNU tar treats the drive letter in RUNNER_TEMP (D:\...) as a remote host.
# Work in an MSYS temp directory and pass only relative archive paths.
work=$(mktemp -d /tmp/chipmunk.XXXXXXXX)
trap 'cd / && rm -rf "$work"' EXIT
cd "$work"
curl --fail --location --retry 3 \
    https://github.com/slembcke/Chipmunk2D/archive/Chipmunk-7.0.3.tar.gz \
    --output chipmunk.tar.gz
echo "1e6f093812d6130e45bdf4cb80280cb3c93d1e1833d8cf989d554d7963b7899a  chipmunk.tar.gz" | sha256sum --check
tar -xzf chipmunk.tar.gz

cmake -S Chipmunk2D-Chipmunk-7.0.3 -B build -G "MinGW Makefiles" \
    -DCMAKE_MAKE_PROGRAM=mingw32-make -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX=/mingw64 -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DBUILD_DEMOS=OFF -DBUILD_SHARED=ON -DINSTALL_STATIC=ON
cmake --build build --parallel 2
cmake --install build

test -s /mingw64/include/chipmunk/chipmunk.h
test -s /mingw64/lib/libchipmunk.dll.a
test -s /mingw64/bin/libchipmunk.dll
