#!/bin/bash
# Use the MinGW SDKs published by SDL. Git Bash and MSYS2 can both run this script.
set -euo pipefail
cd "$(dirname "$0")/.."
downloads="$PWD/kengine-setup/build/windows"
sdk="$downloads/sdk"
mkdir -p "$sdk"

verify_archive() {
    local expected=$1 archive=$2
    local actual
    if command -v sha256sum >/dev/null; then
        actual=$(sha256sum "$archive")
    else
        actual=$(shasum -a 256 "$archive")
    fi
    [[ ${actual%% *} == "$expected" ]]
}

install_sdk() {
    local repo=$1 library=$2 version=$3 checksum=$4
    local filename="$library-devel-$version-mingw.tar.gz"
    local archive="$downloads/$filename"
    if [[ ! -f "$archive" ]] || ! verify_archive "$checksum" "$archive"; then
        curl --fail --location --retry 3 --output "$archive" \
            "https://github.com/libsdl-org/$repo/releases/download/release-$version/$filename"
        verify_archive "$checksum" "$archive" || { echo "Checksum mismatch for $filename" >&2; return 1; }
    fi
    tar -xzf "$archive" -C "$sdk" --strip-components=2 "$library-$version/x86_64-w64-mingw32"
}

install_sdk SDL SDL3 3.4.0 991cb59e28328a3e4598515e181011e5041f5111bae0ec83cca7eedfd25a1f86
install_sdk SDL_image SDL3_image 3.4.0 00da563a2446c0c10cbd63b97b93b5a0fa23c1d96053de45cf927ee5e6839de0
install_sdk SDL_ttf SDL3_ttf 3.2.0 cf5a79e6a6c04573d76c8148132e6c6751714358ab0b69275c0ad32320983ef3
echo "Windows SDL SDK ready at $sdk"
