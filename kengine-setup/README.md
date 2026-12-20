# Kengine Setup

Create a standalone Kotlin game for Apple Silicon and optionally Nintendo 64.
The window runs in Kengine, including the pixel landscape, fonts, event loop
and editing controls. AppKit handles directory selection, Finder and the clipboard.

## Launch

From the Kengine root, use JDK 17, Xcode tools and Homebrew SDL3, SDL3_image
and SDL3_ttf under `/opt/homebrew`. See [installation](../README.md#installation).

```sh
./gradlew :kengine-setup:run
```

For a double-clickable local app, run `./gradlew :kengine-setup:packageMacApp`
and open `Kengine-setup.app`. Keep the app in
`kengine-setup/build/dist` so it can find the checkout and starter files.

1. Type a game title. **Star Lane** creates `star-lane/`. Use ASCII letters,
   digits, spaces and hyphens. The N64 cartridge header allows 20 characters.
2. Press Tab to edit the suggested Kotlin package. The suggestion follows
   the game title until you customize it. Command+A, C, X and V work in both fields.
3. Choose a parent folder. The default places the new game next to Kengine.
   Setup refuses to replace an existing file, link or folder.
4. Leave **Add Nintendo 64 support** enabled for a ROM build, or turn it off
   for a Mac-only launcher. Click **Create project** or press Return.
5. Open the new folder as its own IntelliJ project. The success screen can
   reveal it in Finder or copy a Terminal command that includes the directory.

The game starts with a square you can move left and right. The landscape is
part of Setup. All gameplay lives in `src/commonMain/kotlin/MainGame.kt`.
From the new game folder, run

```sh
./gradlew jvmTest runDebugExecutableMacosArm64
```

After [setting up N64](../docs/NINTENDO_64.md#build-commands), start Docker and run

```sh
./build-n64.sh
```

Open `build/n64/external-star-lane.z64` in ares for the example title.
The compiler hint checks the local target setting and compiler executables.
Building the ROM exercises the toolchain. Generating files and playing on
macOS work without the console fork or Docker.

## Command line

Use the same generator without opening a window. The parent must already exist.
Omit `--package` for the suggested package, or add `--no-n64` for desktop only.

```sh
./gradlew :kengine-setup:linkDebugExecutableMacosArm64
app=kengine-setup/build/bin/macosArm64/debugExecutable/kengine-setup.kexe
"$app" new "Star Lane" --package dev.example.starlane --parent ..
```

## How the projects fit together

- [First frame](../docs/examples/first-frame/README.md) is the runnable source
  template. Setup reads an explicit list of files, the wrapper and the Kotlin
  version in the checkout's version catalog. It leaves Git initialization to you.
- The desktop build consumes Kengine through a Gradle composite. Both builds
  look for `../kengine` by default. Setup writes an ignored `kengine.local` with
  the checkout path for other locations. Update or remove that line if you move
  either folder. Keep the checkout revision and Kotlin version aligned on each Mac.
- The N64 script includes the game in one engine invocation with an init script
  and `n64.gradle.kts`. It leaves engine settings alone. Game artifacts use the
  prefix `external-` to keep engine samples separate. Give independent games
  distinct titles because backend intermediates are keyed by artifact name.
- The template covers portable 2D. For 3D see [renderer boundaries](../docs/ARCHITECTURE.md#sharing-3d-gameplay).
  The Mac portable launcher currently ignores N64 mesh commands.

## Verify changes

```sh
./gradlew :kengine-setup:jvmTest
./kengine-setup/verify.sh
./kengine-setup/verify.sh --n64
```

The Mac script opens Setup with dummy SDL drivers, uses a temporary directory
with spaces, checks overwrite protection and both target choices, runs a generated
JVM test, links the game and submits a frame. The last command also builds the
ROM and checks its big-endian header and title. Both accept Gradle flags such as
`--offline` after the optional `--n64` flag.
