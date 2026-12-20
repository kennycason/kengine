#!/bin/sh
# End-to-end Apple Silicon check. Pass Gradle flags such as --offline after --n64.
set -eu
cd "$(dirname "$0")/.."
root=$PWD
rom=false
if [ "${1:-}" = --n64 ]; then
    rom=true
    shift
fi

./gradlew :kengine-setup:jvmTest :kengine-setup:linkDebugExecutableMacosArm64 "$@"
setup="$root/kengine-setup/build/bin/macosArm64/debugExecutable/kengine-setup.kexe"
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy "$setup" --smoke

work=$(mktemp -d "${TMPDIR:-/tmp}/Kengine test.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
cd "$work"
"$setup" new "Lake Run" --parent . --package dev.example.lake
test -x lake-run/gradlew
test -x lake-run/build-n64.sh
test ! -e lake-run/kengine-kotlin
cmp "$root/gradle/wrapper/gradle-wrapper.jar" lake-run/gradle/wrapper/gradle-wrapper.jar
echo preserve > lake-run/README.md
if "$setup" new "Lake Run" --parent .; then exit 1; fi
grep -qx preserve lake-run/README.md
ln -s missing empty-link
if "$setup" new "Empty Link" --parent .; then exit 1; fi
test -L empty-link
test -z "$(find . -name '.kengine-*' -print)"
"$setup" new "Clouds" --no-n64 --parent .
test ! -e clouds/build-n64.sh
test ! -e clouds/n64.gradle.kts
test ! -e clouds/n64.init.gradle.kts

cd lake-run
./gradlew jvmTest linkDebugExecutableMacosArm64 "$@"
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy \
    ./build/bin/macosArm64/debugExecutable/lake-run.kexe --smoke
if [ "$rom" = true ]; then
    ./build-n64.sh "$@"
    file=build/n64/external-lake-run.z64
    test "$(xxd -p -l 4 "$file")" = 80371240
    test "$(xxd -p -s 32 -l 8 "$file")" = "$(printf 'Lake Run' | xxd -p)"
fi
echo "Kengine Setup verification passed"
