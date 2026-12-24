# Kengine Setup

Create a standalone Kotlin game on Apple Silicon, Linux x86-64 or Windows x64. You can
also generate Nintendo 64 and Nintendo Switch builds. The window runs in
Kengine, including the pixel landscape, fonts, event loop and editing controls.

## Download and install

[Setup releases](https://github.com/kennycason/kengine/releases?q=kengine-setup-v)
include the starter files and matching engine sources. Once installed, Setup
can create projects offline without a Kengine checkout or developer tools.
Choose the download for your platform below, or [build from source](#run-from-source).

### Debian 13 (amd64)

Download **Kengine-Setup-linux-amd64.deb** and its `.sha256` file to the
same directory. In that directory, run

```sh
sha256sum -c Kengine-Setup-linux-amd64.deb.sha256
sudo apt install ./Kengine-Setup-linux-amd64.deb
```

APT installs SDL3 and the required fonts. Open **Kengine Setup** from the
applications menu or run `kengine-setup`. For a headless machine, use the
[command line](#command-line). To remove Setup, run `sudo apt remove kengine-setup`.
Your projects and their private engine copies remain in place.

### Windows 10 or 11 (x64)

Download **Kengine-Setup-windows-x64.zip**, extract it and open
**kengine-setup.exe** in the **Kengine Setup** folder. Keep the extracted
folder together so Setup can find its SDL libraries and engine sources.
The ZIP is portable and requires no administrator access.

To verify the ZIP in PowerShell, compare the hash from
`Get-FileHash .\Kengine-Setup-windows-x64.zip` with the accompanying
`.zip.sha256` file.

### Apple Silicon (macOS 15 or later)

1. Download **Kengine-Setup-macos-arm64.zip** from the newest Setup release.
2. Unzip the file, drag **Kengine Setup.app** into **Applications** and open it.
3. The app is ad-hoc signed and has no Apple notarization. If macOS blocks
   a download you trust, open **System Settings → Privacy & Security**,
   choose **Open Anyway** and confirm.

To check the ZIP before opening it, download the accompanying `.zip.sha256`
file into the same folder and run `shasum -a 256 -c Kengine-Setup-macos-arm64.zip.sha256` there.

### Run from source

On Mac, install JDK 17, Xcode and the [Homebrew dependencies](../README.md#installation).
On Debian 13 amd64, install the [game build dependencies](#run-your-game)
plus `xdg-utils` and either a desktop portal or Zenity for the folder picker.
On Windows, use JDK 17 or 21 and open the checkout in Git Bash. Prepare
the SDL libraries with these commands before running Setup.

```sh
bash kengine-setup/prepare-windows-sdl.sh
export KENGINE_DEPENDENCY_ROOT="$(cygpath -am kengine-setup/build/windows/sdk)"
export PATH="$PWD/kengine-setup/build/windows/sdk/bin:$PATH"
```

From the Kengine root on any supported host, run

```sh
./gradlew :kengine-setup:run
```

To build a local Mac app, run `./gradlew :kengine-setup:packageMacApp`
and open `Kengine-setup.app`. Keep the app in
`kengine-setup/build/dist` so it can find the checkout and starter files.

## Create a project

| Starter | Desktop launcher | Console build |
|---|---|---|
| **Portable 2D** (default) | Move a square left and right using portable draw commands | Optional N64 ROM |
| **N64 3D** | Overhead collision map | N64 ROM with two streamed courtyards, a moving lift, a ramp and a crystal |
| **Switch** | 960 × 540 preview of the star game | 1280 × 720 homebrew NRO |
| **Desktop 2D** | Animated stars, a robot and a text HUD using SDL geometry and fonts | — |
| **Desktop 3D** (Mac only) | A tiled 3D board, rotating collectibles and a robot using SDL GPU and Metal | — |

Choose **Portable 2D** to start with the command buffer or **Desktop 2D** to
use the full desktop engine. The two desktop games and Switch share the
[same rules](templates/stars/FirstFrame.kt). Collect the five stars with
WASD or the arrow keys and press Space to reset. Setup generates a launcher
for the current host (`macosArm64`, `linuxX64` or `mingwX64`). Desktop 3D requires
Metal shaders and is only offered on Mac. The N64 3D room includes an
overhead map on both platforms.

<img src="screenshots/project_setup_01.png" width="760" alt="New project form with a game title, Kotlin package, parent folder and Nintendo 64 support enabled" />

1. Type a game title. **Star Lane** creates `star-lane/`. Use ASCII letters,
   digits, spaces and hyphens. The N64 cartridge header allows 20 characters.
2. Press Tab to edit the suggested Kotlin package. The suggestion follows
   the game title until you customize it. Use Command on Mac or Ctrl on Linux and Windows with
   A, C, X and V in either field.
3. Choose a parent folder. The download defaults to your home folder.
   When run from source, Setup defaults to the folder containing the checkout.
   Setup refuses to replace an existing file, link or folder.
4. For **Portable 2D**, turn off **Add Nintendo 64 support** for a desktop-only
   launcher. The other starters include the targets shown in the table.
   Click **Create project** or press Return.

## Run your game

**Windows x64** requires [JDK 17 or 21](https://adoptium.net/) and
[Git for Windows](https://git-scm.com/download/win). The commands below
assume the standard Git install location. From your new game folder in
PowerShell, run

```powershell
$engine = Get-Content .\kengine.local
& 'C:\Program Files\Git\bin\bash.exe' "$engine/kengine-setup/prepare-windows-sdl.sh"
$env:KENGINE_DEPENDENCY_ROOT = "$engine/kengine-setup/build/windows/sdk"
$env:Path = "$env:KENGINE_DEPENDENCY_ROOT/bin;$env:Path"
.\gradlew.bat jvmTest runDebugExecutableMingwX64
```

The SDL download is shared by games that use the same engine copy.
In a new PowerShell session, set the two environment variables again before
running the Gradle wrapper. Use MSYS2 or Git Bash to run the console scripts.
Start them with `bash ./build-n64.sh` or `bash ./build-switch.sh`.

**Debian 13 amd64** requires the SDL development headers and a JDK.
Install these once, then run the second command in your game folder.

```sh
sudo apt install openjdk-21-jdk-headless libsdl3-dev libsdl3-image-dev libsdl3-ttf-dev fonts-liberation
./gradlew jvmTest runDebugExecutableLinuxX64
```

On **macOS**, install [JDK 17](https://adoptium.net/temurin/releases/?version=17)
and [Xcode](https://developer.apple.com/xcode/). Open Xcode once to finish setup.
Install the desktop libraries using [Homebrew](https://brew.sh/), then run
the second command in your game folder.

```sh
brew install sdl3 sdl3_image sdl3_ttf sdl3_mixer
./gradlew jvmTest runDebugExecutableMacosArm64
```

The first build downloads Gradle and Kotlin. The console toolchains are optional.

Use the folder button to open the new project in IntelliJ. Setup can also
copy a terminal command that changes to the game folder before running the build.

<img src="screenshots/project_setup_02.png" width="760" alt="Project created screen with the output folder, Mac and N64 commands, and Show in Finder button" />

Edit gameplay in `src/commonMain/kotlin/MainGame.kt`.

After [setting up N64](../docs/NINTENDO_64.md#build-commands), start Docker and run

```sh
./build-n64.sh
```

Open `build/n64/external-star-lane.z64` in ares for the example title.
The compiler hint checks the local target setting and compiler executables.
Building the ROM exercises the toolchain. Generating files and playing on
the desktop work without the console fork or Docker.

### Build for Nintendo Switch

Select **Switch** to generate a desktop preview and a separate console script.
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

| Action | Desktop | N64 |
|---|---|---|
| Move relative to the camera | Arrow keys or WASD | Stick or D-pad |
| Jump | Space | A |
| Turn up to 45° either way | Q / E | L / R or C-Left / C-Right |
| Face north | B | B |
| Reset | Return | Start |

The desktop map stays north-up. The white line shows the direction of forward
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

On Debian, run

```sh
kengine-setup new "Star Lane" --parent "$HOME"
kengine-setup --help
```

On Windows, from the extracted **Kengine Setup** folder in PowerShell, run

```powershell
.\kengine-setup.exe new "Star Lane" --parent "$env:USERPROFILE"
.\kengine-setup.exe --help
```

For the downloaded Mac app, run

```sh
"/Applications/Kengine Setup.app/Contents/MacOS/kengine-setup" new "Star Lane" --parent "$HOME"
```

From a Mac checkout, run

```sh
./gradlew :kengine-setup:linkDebugExecutableMacosArm64
app=kengine-setup/build/bin/macosArm64/debugExecutable/kengine-setup.kexe
"$app" new "Star Lane" --package dev.example.starlane --parent ..
"$app" new "Sky Gate" --room --package dev.example.sky --parent ..
"$app" new "Star Port" --switch --parent ..
"$app" new "Star Field" --desktop-2d --parent ..
"$app" new "Star Board" --desktop-3d --parent ..
```

On Linux, replace `MacosArm64` with `LinuxX64` and `macosArm64` with
`linuxX64` in the source commands. Omit the Metal-only `--desktop-3d` example.

## How the projects fit together

- On first launch the downloaded app copies its engine to
  `~/.kengine/engines/<commit>/kengine`. The game's `kengine.local` points
  there. You can update or remove Setup and keep building existing games.
  Keep each engine folder while games use it. For N64 or Switch, configure
  [the compiler fork](../kengine-kotlin/README.md) in that engine's
  `kengine-kotlin/local.properties`.
- [First frame](../docs/examples/first-frame/README.md) is the runnable source
  template. Setup reads an explicit list of files, the wrapper and the Kotlin
  version in the checkout's version catalog. It leaves Git initialization to you.
- The desktop build consumes Kengine through a Gradle composite. Both builds
  look for `../kengine` by default. Setup writes an ignored `kengine.local` with
  the checkout path for other locations. Update or remove that line if you move
  either folder. Keep the checkout revision and Kotlin version aligned on each machine.
- Each console script registers the game for a single engine invocation through
  an init script and `n64.gradle.kts` or `switch.gradle.kts`. It leaves engine
  settings alone. Game artifacts use the prefix `external-` to keep engine samples separate. Give independent games
  distinct titles because backend intermediates are keyed by artifact name.
- The [room template](templates/room/) replaces the 2D game and test and adds
  a JVM mesh baker. It selects the view with [`render.supportsWorld3D`](../docs/ARCHITECTURE.md#sharing-3d-gameplay).

## Release Kengine Setup

The [Kengine Setup workflow](https://github.com/kennycason/kengine/actions/workflows/kengine-setup.yml)
builds the Apple Silicon ZIP, Debian amd64 package and Windows x64 ZIP in separate jobs.
Choose **Run workflow** for downloadable Actions artifacts without publishing.
Pull requests and pushes to `main` that change Setup or its packaging inputs
also get a test build.

Push a new `kengine-setup-vX.Y.Z` tag on the reviewed commit to publish.
The tag sets the package versions. After the checks pass, GitHub publishes
the downloads and their SHA-256 checksums in one release marked Latest. The
separate `v*` package workflow does not run for these tags.

### Reproduce the Windows ZIP

Use JDK 17 or 21, CMake and Git Bash. The package script also supports
cross-building on Linux or macOS. Run the verification command on Windows.

```sh
git submodule update --init --depth 1 sdl3/SDL_ttf
git -C sdl3/SDL_ttf submodule update --init --depth 1 external/freetype external/harfbuzz external/plutovg external/plutosvg
./kengine-setup/package-windows.sh 0.1.2
./kengine-setup/verify.sh --release
```

### Reproduce the Debian package

From a clean checkout on Debian 13 amd64, install the [game build dependencies](#run-your-game)
and run the following commands, substituting your release version. Omit the
version for a local `0.0.0~dev` package.

```sh
sudo apt install git gcc dpkg-dev xdg-utils desktop-file-utils
./kengine-setup/package-deb.sh 0.1.1
./kengine-setup/verify.sh --release
```

### Reproduce the Mac ZIP

Install the [source build dependencies](../README.md#installation) and run

```sh
git submodule update --init sdl3/SDL_ttf
git -C sdl3/SDL_ttf submodule update --init external/freetype
./kengine-setup/package-release.sh 0.1.1
./kengine-setup/verify.sh --release
```

The builds write to `kengine-setup/build/release/`. The engine and templates
come from `git archive HEAD`. The release check extracts the package outside
the checkout, checks the checksum and platform metadata, generates the games
using a temporary home and removes Setup before testing and linking the games.

The Mac ZIP includes SDL3, SDL3_ttf and FreeType. Portions of this software
are copyright © 2023 The FreeType Project (www.freetype.org). All rights reserved.
See `Contents/Resources/Licenses` inside the app for the license texts.

## Verify changes

```sh
./gradlew :kengine-setup:jvmTest
./kengine-setup/verify.sh
./kengine-setup/verify.sh --n64
./kengine-setup/verify.sh --replay --switch --gpu
```

The script opens Setup with dummy SDL drivers, uses a temporary directory
with spaces and checks overwrite protection and target selection. It runs
JVM tests, links five Mac games or four Linux and Windows games, and submits
a frame on each 2D launcher. Mac and Linux also run the C room lifetime test.
Put Gradle flags such as `--offline` last.

- `--gpu` submits a real 3D frame on a Mac with a display.
- `--switch` builds the NRO and checks its magic bytes.
- `--n64` checks both ROM headers and titles and compares the staged room
  pack and header with the baker output.

On Apple Silicon, `--replay` includes the N64 checks and builds a [looping test](verify/RoomReplay.kt)
in a temporary project. It first runs [ten laps](verify/RoomReplayTest.kt)
on the JVM and macOS, checking 20 streamed room IDs. Open
`kengine-setup/build/replay/sun-court.z64` in ares. Each 607-tick lap
covers the crystal route, a reset, the lift ride and another reset. The
lower right should alternate between **D-PAD** and **STICK** each lap.
**FAILED** stays visible if a checkpoint fails. Watch `L` increase at
each room change and compare `H` at the same points on successive laps.
The drop count after `+` should stay zero. This test injects portable input and works
without a controller. Generated games retain their normal controls.
