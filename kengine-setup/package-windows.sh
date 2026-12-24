#!/bin/bash
# Build a portable Windows x64 download. Can cross-build on macOS or Linux.
set -euo pipefail
cd "$(dirname "$0")/.."
version=${1:-0.0.0-dev}
if [[ $# -gt 0 && ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Expected a version like 0.1.0" >&2
    exit 1
fi

build="$PWD/kengine-setup/build"
bash kengine-setup/prepare-windows-sdl.sh
sdk="$build/windows/sdk"
export KENGINE_TARGET=mingwX64
if command -v cygpath >/dev/null; then
    export KENGINE_DEPENDENCY_ROOT
    KENGINE_DEPENDENCY_ROOT=$(cygpath -am "$sdk")
else
    export KENGINE_DEPENDENCY_ROOT="$sdk"
fi
./gradlew :kengine-setup:linkReleaseExecutableMingwX64 "-Pkengine.setup.version=$version"

work=$(mktemp -d "${TMPDIR:-/tmp}/kengine-windows.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
app="$work/Kengine Setup"
mkdir -p "$app/Licenses"
cp "$build/bin/mingwX64/releaseExecutable/kengine-setup.exe" "$app/"
for library in SDL3 SDL3_ttf; do
    cp "$sdk/bin/$library.dll" "$app/"
    cp "$sdk/share/licenses/$library/LICENSE.txt" "$app/Licenses/$library.txt"
done
cp sdl3/SDL_ttf/external/freetype/docs/FTL.TXT "$app/Licenses/FreeType.txt"
cp sdl3/SDL_ttf/external/harfbuzz/COPYING "$app/Licenses/HarfBuzz.txt"
cp sdl3/SDL_ttf/external/plutovg/LICENSE "$app/Licenses/PlutoVG.txt"
cp sdl3/SDL_ttf/external/plutosvg/LICENSE "$app/Licenses/PlutoSVG.txt"
printf '%s\n' "$version" > "$app/version.txt"
bash kengine-setup/stage-engine.sh "$app/kengine" kengine-setup/prepare-windows-sdl.sh

cd "$work"
archive=Kengine-Setup-windows-x64.zip
cmake -E tar cf "$archive" --format=zip -- "Kengine Setup"
cmake -E sha256sum "$archive" > "$archive.sha256"
mkdir -p "$build/release"
mv "$archive" "$archive.sha256" "$build/release/"
echo "Created $build/release/$archive"
