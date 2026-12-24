#!/bin/sh
# End-to-end desktop check. Pass Gradle flags after the Setup options.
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

games="lake-run sun-court star-port star-field"
case "$(uname -s)-$(uname -m)" in
    Darwin-arm64)
        compile_c() { xcrun --sdk macosx clang "$@"; }
        target=macosArm64
        suffix=MacosArm64
        games="$games star-board"
        ;;
    Linux-x86_64)
        compile_c() { cc "$@"; }
        target=linuxX64
        suffix=LinuxX64
        if [ "$gpu" = true ] || [ "$replay" = true ]; then
            echo "--gpu and --replay require Apple Silicon." >&2
            exit 1
        fi
        ;;
    MINGW*-x86_64|MSYS*-x86_64)
        target=mingwX64
        suffix=MingwX64
        if [ "$gpu" = true ] || [ "$rom" = true ] || [ "$switch" = true ]; then
            echo "The Windows verifier checks the desktop launchers and room baker." >&2
            exit 1
        fi
        bash kengine-setup/prepare-windows-sdl.sh
        windows_sdk="$root/kengine-setup/build/windows/sdk"
        KENGINE_DEPENDENCY_ROOT=$(cygpath -am "$windows_sdk")
        export KENGINE_DEPENDENCY_ROOT
        ;;
    *) echo "Setup requires Apple Silicon, Linux x86-64 or Windows x64." >&2; exit 1 ;;
esac

work=$(mktemp -d "${TMPDIR:-/tmp}/Kengine test.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
test_profile="$work/Home"
original_home=$HOME
if [ "$release" = true ]; then
    if [ "$rom" = true ] || [ "$switch" = true ]; then
        echo "Console toolchains are configured in the source checkout. Omit --release." >&2
        exit 1
    fi
    ./gradlew :kengine-core:jvmTest :kengine-setup:jvmTest "$@"
    revision=$(git rev-parse HEAD)
    if [ "$target" = mingwX64 ]; then
        zip=Kengine-Setup-windows-x64.zip
        (
            cd kengine-setup/build/release
            cmake -E sha256sum "$zip" | cmp - "$zip.sha256"
        )
        (
            cd "$work"
            cmake -E tar xf "$root/kengine-setup/build/release/$zip"
        )
        app="$work/Kengine Setup"
        setup="$app/kengine-setup.exe"
        test -f "$app/SDL3.dll"
        test -f "$app/SDL3_ttf.dll"
        test -s "$app/version.txt"
        case "${GITHUB_REF:-}" in
            refs/tags/kengine-setup-v*)
                test "$(cat "$app/version.txt")" = "${GITHUB_REF#refs/tags/kengine-setup-v}"
                ;;
        esac
        test_windows_profile=$(cygpath -am "$test_profile")
    elif [ "$target" = linuxX64 ]; then
        deb=Kengine-Setup-linux-amd64.deb
        app="$work/extracted"
        (
            cd kengine-setup/build/release
            sha256sum -c "$deb.sha256"
            test "$(dpkg-deb -f "$deb" Package)" = kengine-setup
            test "$(dpkg-deb -f "$deb" Architecture)" = amd64
            dpkg-deb -x "$deb" "$app"
        )
        desktop-file-validate "$app/usr/share/applications/kengine-setup.desktop"
        test -s "$app/usr/share/icons/hicolor/256x256/apps/kengine-setup.png"
        setup="$app/usr/bin/kengine-setup"
        export HOME="$test_profile"
    else
        zip=Kengine-Setup-macos-arm64.zip
        (
            cd kengine-setup/build/release
            shasum -a 256 -c "$zip.sha256"
            ditto -x -k "$zip" "$work"
        )
        app="$work/Kengine Setup.app"
        codesign --verify --deep --strict "$app"
        setup="$app/Contents/MacOS/kengine-setup"
        export CFFIXED_USER_HOME="$test_profile"
    fi
    mkdir "$test_profile"
else
    ./gradlew :kengine-core:jvmTest :kengine-setup:jvmTest ":kengine-setup:linkDebugExecutable$suffix" "$@"
    setup="$root/kengine-setup/build/bin/$target/debugExecutable/kengine-setup.kexe"
    if [ "$target" = mingwX64 ]; then
        setup="$root/kengine-setup/build/bin/$target/debugExecutable/kengine-setup.exe"
        export PATH="$windows_sdk/bin:$PATH"
    fi
fi
if [ "$target" != mingwX64 ]; then
    compile_c -std=c11 -Wall -Wextra -Werror -Ikengine-n64/src/main/c kengine-n64/src/test/c/rooms_test.c -o "$work/rooms-test"
    "$work/rooms-test"
fi
run_setup() {
    if [ "$target" = mingwX64 ] && [ "$release" = true ]; then
        USERPROFILE="$test_windows_profile" "$setup" "$@"
    else
        "$setup" "$@"
    fi
}
check_script() {
    if [ "$target" = mingwX64 ]; then
        test -f "$1"
    else
        test -x "$1"
    fi
}
cd "$work"
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy run_setup --smoke
if [ "$release" = true ]; then
    engine="$test_profile/.kengine/engines/$revision/kengine"
    check_script "$engine/gradlew"
    test -f "$engine/gradlew.bat"
    test ! -e "$engine/kengine-kotlin/local.properties"
    echo preserve > "$engine/kengine-kotlin/local.properties"
    run_setup new "Home Game" --no-n64
    game_engine=$(cat "$test_profile/home-game/kengine.local")
    test "$(cd "$game_engine" && pwd -P)" = "$(cd "$engine" && pwd -P)"
    grep -qx preserve "$engine/kengine-kotlin/local.properties"
fi
run_setup new "Lake Run" --parent . --package dev.example.lake
check_script lake-run/gradlew
check_script lake-run/build-n64.sh
test ! -e lake-run/kengine-kotlin
cmp "$root/gradle/wrapper/gradle-wrapper.jar" lake-run/gradle/wrapper/gradle-wrapper.jar
echo preserve > lake-run/README.md
if run_setup new "Lake Run" --parent .; then exit 1; fi
grep -qx preserve lake-run/README.md
if [ "$target" = mingwX64 ]; then
    mkdir empty-folder
    if run_setup new "Empty Folder" --parent .; then exit 1; fi
    test -z "$(ls -A empty-folder)"
    if run_setup new "CON" --parent .; then exit 1; fi
else
    ln -s missing empty-link
    if run_setup new "Empty Link" --parent .; then exit 1; fi
    test -L empty-link
fi
test -z "$(find . -name '.kengine-*' -print)"
run_setup new "Clouds" --no-n64 --parent .
if run_setup new "No Target" --no-n64 --room --parent .; then exit 1; fi
if run_setup new "No Target" --switch --desktop-3d --parent .; then exit 1; fi
test ! -e no-target
test ! -e clouds/build-n64.sh
test ! -e clouds/n64.gradle.kts
test ! -e clouds/n64.init.gradle.kts
run_setup new "Sun Court" --room --parent . --package dev.example.court

run_setup new "Star Port" --switch --parent .
run_setup new "Star Field" --desktop-2d --parent .
if [ "$target" = macosArm64 ]; then
    run_setup new "Star Board" --desktop-3d --parent .
else
    if run_setup new "Star Board" --desktop-3d --parent .; then exit 1; fi
    test ! -e star-board
fi

extension=kexe
if [ "$target" = mingwX64 ]; then
    extension=exe
    # Only generated games use the development DLLs. Setup was tested with its bundled DLLs.
    export PATH="$windows_sdk/bin:$PATH"
fi

if [ "$release" = true ]; then
    unset CFFIXED_USER_HOME
    export HOME="$original_home"
    # A generated game must still build after the downloaded app is removed.
    rm -rf "$app"
fi

for game in $games; do
    cd "$work/$game"
    if [ "$game" = sun-court ]; then
        title="Sun Court"
        sh ./gradlew bakeRoom jvmTest "linkDebugExecutable$suffix" "$@"
        header=build/generated/n64/kengine_n64_world_mesh.h
        pack=build/generated/n64/rooms.bin
        test -s "$header"
        test -s "$pack"
    else
        title="Lake Run"
        sh ./gradlew jvmTest "linkDebugExecutable$suffix" "$@"
    fi
    executable="./build/bin/$target/debugExecutable/$game.$extension"
    if [ "$game" = star-board ]; then
        if [ "$gpu" = true ]; then "$executable" --smoke; fi
    else
        SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy "$executable" --smoke
    fi
    if [ "$game" = star-port ]; then
        check_script build-switch.sh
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
