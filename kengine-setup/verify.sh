#!/bin/sh
# End-to-end Apple Silicon check. Combine console and GPU checks, then pass Gradle flags.
set -eu
cd "$(dirname "$0")/.."
root=$PWD
rom=false
replay=false
switch=false
gpu=false
release=false
while [ "$#" -gt 0 ]; do
    case "$1" in
        --n64) rom=true ;;
        --replay) rom=true; replay=true ;;
        --switch) switch=true ;;
        --gpu) gpu=true ;;
        --release) release=true ;;
        *) break ;;
    esac
    shift
done

work=$(mktemp -d "${TMPDIR:-/tmp}/Kengine test.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
if [ "$release" = true ]; then
    if [ "$rom" = true ] || [ "$switch" = true ]; then
        echo "Console toolchains are configured in the source checkout. Omit --release." >&2
        exit 1
    fi
    ./gradlew :kengine-core:jvmTest :kengine-setup:jvmTest "$@"
    revision=$(git rev-parse HEAD)
    (
        cd kengine-setup/build/release
        zip=Kengine-Setup-macos-arm64.zip
        shasum -a 256 -c "$zip.sha256"
        ditto -x -k "$zip" "$work"
    )
    app="$work/Kengine Setup.app"
    codesign --verify --deep --strict "$app"
    setup="$app/Contents/MacOS/kengine-setup"
    # Give Foundation a disposable home, with no existing engine or compiler settings.
    export CFFIXED_USER_HOME="$work/Home"
    mkdir "$CFFIXED_USER_HOME"
else
    ./gradlew :kengine-core:jvmTest :kengine-setup:jvmTest :kengine-setup:linkDebugExecutableMacosArm64 "$@"
    setup="$root/kengine-setup/build/bin/macosArm64/debugExecutable/kengine-setup.kexe"
fi
xcrun --sdk macosx clang -std=c11 -Wall -Wextra -Werror -Ikengine-n64/src/main/c kengine-n64/src/test/c/rooms_test.c -o "$work/rooms-test"
"$work/rooms-test"
cd "$work"
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy "$setup" --smoke
if [ "$release" = true ]; then
    engine="$CFFIXED_USER_HOME/.kengine/engines/$revision/kengine"
    test -x "$engine/gradlew"
    test ! -e "$engine/kengine-kotlin/local.properties"
    echo preserve > "$engine/kengine-kotlin/local.properties"
    "$setup" new "Home Game" --no-n64
    test "$(cat "$CFFIXED_USER_HOME/home-game/kengine.local")" -ef "$engine"
    grep -qx preserve "$engine/kengine-kotlin/local.properties"
fi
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
if "$setup" new "No Target" --no-n64 --room --parent .; then exit 1; fi
if "$setup" new "No Target" --switch --desktop-3d --parent .; then exit 1; fi
test ! -e no-target
test ! -e clouds/build-n64.sh
test ! -e clouds/n64.gradle.kts
test ! -e clouds/n64.init.gradle.kts
"$setup" new "Sun Court" --room --parent . --package dev.example.court

"$setup" new "Star Port" --switch --parent .
"$setup" new "Star Field" --desktop-2d --parent .
"$setup" new "Star Board" --desktop-3d --parent .

if [ "$release" = true ]; then
    unset CFFIXED_USER_HOME
    # A generated game must still build after the downloaded app is removed.
    rm -rf "$app"
fi

for game in lake-run sun-court star-port star-field star-board; do
    cd "$work/$game"
    if [ "$game" = sun-court ]; then
        title="Sun Court"
        ./gradlew bakeRoom jvmTest linkDebugExecutableMacosArm64 "$@"
        header=build/generated/n64/kengine_n64_world_mesh.h
        pack=build/generated/n64/rooms.bin
        test -s "$header"
        test -s "$pack"
    else
        title="Lake Run"
        ./gradlew jvmTest linkDebugExecutableMacosArm64 "$@"
    fi
    executable="./build/bin/macosArm64/debugExecutable/$game.kexe"
    if [ "$game" = star-board ]; then
        if [ "$gpu" = true ]; then "$executable" --smoke; fi
    else
        SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy "$executable" --smoke
    fi
    if [ "$game" = star-port ]; then
        test -x build-switch.sh
        test ! -e build-n64.sh
        if [ "$switch" = true ]; then
            ./build-switch.sh "$@"
            test "$(xxd -p -s 16 -l 4 build/switch/external-star-port.nro)" = 4e524f30
        fi
    elif [ "$game" = star-field ] || [ "$game" = star-board ]; then
        test ! -e build-n64.sh
        test ! -e build-switch.sh
    elif [ "$rom" = true ]; then
        ./build-n64.sh "$@"
        file=build/n64/external-$game.z64
        test "$(xxd -p -l 4 "$file")" = 80371240
        test "$(xxd -p -s 32 -l "${#title}" "$file")" = "$(printf %s "$title" | xxd -p)"
        if [ "$game" = sun-court ]; then
            stage="$root/kengine-n64/build/n64/games/external-$game/docker-build"
            cmp "$header" "$stage/src/kengine_n64_world_mesh.h"
            cmp "$pack" "$stage/filesystem/rooms.bin"
            test -s "$stage/build/rooms.dfs"
        fi
    fi
done
if [ "$replay" = true ]; then
    # Only change the temporary game. Keep the normal ROM check above intact.
    cd "$work/sun-court"
    cp "$root/kengine-setup/verify/RoomReplay.kt" src/commonMain/kotlin/
    cp "$root/kengine-setup/verify/RoomReplayTest.kt" src/commonTest/kotlin/
    # Exercise 20 distinct world IDs over ten laps without changing the playable game.
    sed -i.bak 's/drawWorld3D(room,/drawWorld3D(room + replayOffset,/' src/commonMain/kotlin/MainGame.kt
    sed -i.bak 's/world.room(Room.TIDE)/for (offset in 0..180 step 20) world.room(Room.TIDE + offset)/;
        s/world.room(Room.EMBER)/for (offset in 0..180 step 20) world.room(Room.EMBER + offset)/' src/jvmMain/kotlin/BakeRoom.kt
    grep -q 'room + replayOffset' src/commonMain/kotlin/MainGame.kt
    printf '\n%s\n' 'kengineN64.mainClass.set("dev.example.court.RoomReplay")' >> n64.gradle.kts
    ./gradlew jvmTest macosArm64Test "$@"
    ./build-n64.sh "$@"
    grep -q '{ 182, ' build/generated/n64/kengine_n64_world_mesh.h
    output="$root/kengine-setup/build/replay"
    mkdir -p "$output"
    cp build/n64/external-sun-court.z64 "$output/sun-court.z64"
    echo "Open $output/sun-court.z64 in ares for the looping test."
fi
echo "Kengine Setup verification passed"
