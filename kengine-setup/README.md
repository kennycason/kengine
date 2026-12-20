# Kengine Setup

Create a standalone Kotlin game for Apple Silicon, Nintendo 64 or Nintendo Switch.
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

## Create a project

| Starter | Mac launcher | Console build |
|---|---|---|
| **Portable 2D** (default) | Move a square left and right using portable draw commands | Optional N64 ROM |
| **N64 3D** | Overhead collision map | N64 ROM with two streamed courtyards, a moving lift, a ramp and a crystal |
| **Switch** | 960 × 540 preview of the star game | 1280 × 720 homebrew NRO |
| **Desktop 2D** | Animated stars, a robot and a text HUD using SDL geometry and fonts | — |
| **Desktop 3D** | A tiled 3D board, rotating collectibles and a robot using SDL GPU and Metal | — |

Choose **Portable 2D** to start with the command buffer or **Desktop 2D** to
use the full desktop engine. The two desktop games and Switch share the
[same rules](templates/stars/FirstFrame.kt). Collect the five stars with
WASD or the arrow keys and press Space to reset. The desktop launchers
target Apple Silicon. The 3D scene requires a Metal display.

<img src="screenshots/project_setup_01.png" width="760" alt="New project form with a game title, Kotlin package, parent folder and Nintendo 64 support enabled" />

1. Type a game title. **Star Lane** creates `star-lane/`. Use ASCII letters,
   digits, spaces and hyphens. The N64 cartridge header allows 20 characters.
2. Press Tab to edit the suggested Kotlin package. The suggestion follows
   the game title until you customize it. Command+A, C, X and V work in both fields.
3. Choose a parent folder. The default places the new game next to Kengine.
   Setup refuses to replace an existing file, link or folder.
4. For **Portable 2D**, turn off **Add Nintendo 64 support** for a Mac-only
   launcher. The other starters include the targets shown in the table.
   Click **Create project** or press Return.

## Run your game

Click **Show in Finder** to locate the new folder and open it as its own IntelliJ
project. You can also copy a Terminal command that changes to the game folder
before running the build.

<img src="screenshots/project_setup_02.png" width="760" alt="Project created screen with the output folder, Mac and N64 commands, and Show in Finder button" />

Edit gameplay in `src/commonMain/kotlin/MainGame.kt`. From the new game folder, run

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

### Build for Nintendo Switch

Select **Switch** to generate a Mac preview and a separate console script.
Follow the [Switch guide](../docs/NINTENDO_SWITCH.md) to configure the compiler
fork and devkitPro. Run `./build-switch.sh` in the game folder. For Star Lane,
the result is `build/switch/external-star-lane.nro`. Move with the D-pad or
stick and reset with A. Both launchers use `src/commonMain/kotlin/SwitchGame.kt`.

### Play the 3D room

Walk north through the gate into Ember. Pick up the crystal, then head south
through the gate to bring it back to Tide. Your progress lasts until reset.

For a shorter test, walk right from spawn until you are underneath the
gold-edged lift. Jump through the deck and release the controls. The robot
will ride it in both directions. Jump again or walk off the edge.

| Action | Mac | N64 |
|---|---|---|
| Move relative to the camera | Arrow keys or WASD | Stick or D-pad |
| Jump | Space | A |
| Turn up to 45° either way | Q / E | L / R or C-Left / C-Right |
| Face north | B | B |
| Reset | Return | Start |

The Mac map stays north-up. The white line shows the direction of forward
movement. The N64 compass points north as the camera turns. Both views
use the same simulation. The generated `MainGameTest.kt` checks the 400-tick
round trip and a 205-tick lift ride with camera turns, a jump and a landing.

Ease the stick forward to walk and push farther to run. The robot turns
with its movement. Its feet stop when a wall blocks it or the lift carries
it. Edit `playerMesh` in `MainGame.kt` to select poses and `robot` in the
baker to change their shapes. Seven poses and six props use 13 resident
mesh slots. The baker reports raw geometry and room buffer sizes.

Edit `src/jvmMain/kotlin/BakeRoom.kt` to change the meshes. Run `./gradlew bakeRoom`
to inspect the header and `rooms.bin` under `build/generated/n64/` without
Docker. The ROM script runs this task automatically. Room geometry loads
on entry. Shared props stay resident. The camera hides a blocking column
or south post until the player moves clear. Its base stays visible. The
lift keeps its rim when the deck obscures the robot. See [how the N64 host loads meshes](../docs/NINTENDO_64.md#game-and-renderer-paths).

## Command line

Use the same generator without opening a window. The parent must already exist.
Omit `--package` for the suggested package. Choose one starter flag.
Portable 2D is the default and accepts `--no-n64` to omit the ROM script.

```sh
./gradlew :kengine-setup:linkDebugExecutableMacosArm64
app=kengine-setup/build/bin/macosArm64/debugExecutable/kengine-setup.kexe
"$app" new "Star Lane" --package dev.example.starlane --parent ..
"$app" new "Sky Gate" --room --package dev.example.sky --parent ..
"$app" new "Star Port" --switch --parent ..
"$app" new "Star Field" --desktop-2d --parent ..
"$app" new "Star Board" --desktop-3d --parent ..
```

## How the projects fit together

- [First frame](../docs/examples/first-frame/README.md) is the runnable source
  template. Setup reads an explicit list of files, the wrapper and the Kotlin
  version in the checkout's version catalog. It leaves Git initialization to you.
- The desktop build consumes Kengine through a Gradle composite. Both builds
  look for `../kengine` by default. Setup writes an ignored `kengine.local` with
  the checkout path for other locations. Update or remove that line if you move
  either folder. Keep the checkout revision and Kotlin version aligned on each Mac.
- Each console script registers the game for a single engine invocation through
  an init script and `n64.gradle.kts` or `switch.gradle.kts`. It leaves engine
  settings alone. Game artifacts use the prefix `external-` to keep engine samples separate. Give independent games
  distinct titles because backend intermediates are keyed by artifact name.
- The [room template](templates/room/) replaces the 2D game and test and adds
  a JVM mesh baker. It selects the view with [`render.supportsWorld3D`](../docs/ARCHITECTURE.md#sharing-3d-gameplay).

## Verify changes

```sh
./gradlew :kengine-setup:jvmTest
./kengine-setup/verify.sh
./kengine-setup/verify.sh --n64
./kengine-setup/verify.sh --replay --switch --gpu
```

The Mac script opens Setup with dummy SDL drivers, uses a temporary directory
with spaces and checks overwrite protection and target selection. It runs
the C room lifetime test and JVM tests for each starter, links all five Mac
games and submits a frame on each 2D launcher. Combine any of these options
and put Gradle flags such as `--offline` last.

- `--gpu` submits a real 3D frame on a Mac with a display.
- `--switch` builds the NRO and checks its magic bytes.
- `--n64` checks both ROM headers and titles and compares the staged room
  pack and header with the baker output.

`--replay` includes the N64 checks and builds a [looping test](verify/RoomReplay.kt)
in a temporary project. It first runs [ten laps](verify/RoomReplayTest.kt)
on the JVM and macOS, checking 20 streamed room IDs. Open
`kengine-setup/build/replay/sun-court.z64` in ares. Each 607-tick lap
covers the crystal route, a reset, the lift ride and another reset. The
lower right should alternate between **D-PAD** and **STICK** each lap.
**FAILED** stays visible if a checkpoint fails. Watch `L` increase at
each room change and compare `H` at the same points on successive laps.
The drop count after `+` should stay zero. This test injects portable input and works
without a controller. Generated games retain their normal controls.
