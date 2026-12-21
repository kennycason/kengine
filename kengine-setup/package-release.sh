#!/bin/bash
# Build a relocatable Apple Silicon app from a release checkout.
set -euo pipefail
cd "$(dirname "$0")/.."
build="$PWD/kengine-setup/build"
work=$(mktemp -d "${TMPDIR:-/tmp}/kengine-package.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
args=()
if [[ $# -gt 0 ]]; then
    [[ $1 =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Expected a version like 0.1.0" >&2; exit 1; }
    args+=("-Pkengine.setup.version=$1")
fi

# Use the pinned SDL_ttf and FreeType without Homebrew's optional codec and
# text shaping dependency trees. Only SDL3 itself needs a bundled dylib.
ttf="$build/release-ttf"
cmake -S sdl3/SDL_ttf -B "$ttf" -DCMAKE_OSX_SYSROOT="$(xcrun --sdk macosx --show-sdk-path)" \
    -DCMAKE_OSX_DEPLOYMENT_TARGET=15.0 -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DBUILD_SHARED_LIBS=OFF -DSDLTTF_VENDORED=ON -DSDLTTF_SAMPLES=OFF \
    -DSDLTTF_HARFBUZZ=OFF -DSDLTTF_PLUTOSVG=OFF -DSDLTTF_INSTALL=OFF
cmake --build "$ttf" --parallel 4
args+=("-Pkengine.setup.ttf=$ttf/libSDL3_ttf.a")
./gradlew :kengine-setup:packageMacApp "${args[@]}"

# Stage only the files we ship, even if a previous local build left extras.
local_app="$build/dist/Kengine-setup.app/Contents"
app="$work/Kengine Setup.app"
contents="$app/Contents"
resources="$contents/Resources"
engine="$resources/kengine"
exe="$contents/MacOS/kengine-setup"
mkdir -p "$contents/MacOS" "$contents/Frameworks" "$engine" "$resources/Licenses"
cp "$local_app/MacOS/kengine-setup" "$exe"
cp "$local_app/Resources/kengine.icns" "$resources/"
cp "$local_app/Info.plist" "$contents/"
plutil -replace CFBundleName -string "Kengine Setup" "$contents/Info.plist"
plutil -replace CFBundleDisplayName -string "Kengine Setup" "$contents/Info.plist"
plutil -replace LSMinimumSystemVersion -string 15.0 "$contents/Info.plist"
if [[ $# -gt 0 ]]; then
    [[ $(plutil -extract CFBundleShortVersionString raw "$contents/Info.plist") == "$1" ]]
fi

# Gradle needs a writable composite. Ship only tracked files for the starters
# and their engine modules, never a developer's local.properties or build tree.
modules=(kengine kengine-math kengine-core kengine-reactive kengine-test kengine-3d
         kengine-n64 kengine-nintendo-switch kengine-kotlin)
git rev-parse HEAD > "$engine/revision"
git archive HEAD -- gradle gradlew gradlew.bat gradle.properties build.gradle.kts buildSrc \
    docs/examples/first-frame kengine-setup/templates "${modules[@]}" \
    ':!kengine*/src/*Test/*' ':!kengine-n64/screenshots' | tar -x -C "$engine"
{
    echo 'rootProject.name = "kengine"'
    printf 'include("%s")\n' "${modules[@]}"
} > "$engine/settings.gradle.kts"
test ! -e "$engine/kengine-kotlin/local.properties"

sdl=$(brew --prefix sdl3)
lib=libSDL3.0.dylib
dylib="$contents/Frameworks/$lib"
cp "$sdl/lib/$lib" "$dylib"
chmod u+w "$dylib"
ref="@executable_path/../Frameworks/$lib"
install_name_tool -change "$(otool -D "$sdl/lib/$lib" | tail -1)" "$ref" "$exe"
install_name_tool -id "$ref" "$dylib"
cp "$sdl/LICENSE.txt" "$resources/Licenses/SDL3.txt"
cp sdl3/SDL_ttf/LICENSE.txt "$resources/Licenses/SDL3_ttf.txt"
cp sdl3/SDL_ttf/external/freetype/docs/FTL.TXT "$resources/Licenses/FreeType.txt"

# Fail closed if a new library would require Homebrew on the user's Mac.
for binary in "$exe" "$dylib"; do
    otool -L "$binary" | awk -v bundled="$ref" '
        NR == 1 || $1 == bundled || $1 ~ /^\/(usr\/lib|System\/Library)\// { next }
        { print "Unbundled dependency: " $1; exit 1 }
    '
done
codesign --force --sign - "$dylib"
codesign --force --sign - "$app"
cd "$work"
zip=Kengine-Setup-macos-arm64.zip
ditto -c -k --norsrc --keepParent "$app" "$zip"
shasum -a 256 "$zip" > "$zip.sha256"
mkdir -p "$build/release"
mv "$zip" "$zip.sha256" "$build/release/"
echo "Created $build/release/$zip"
