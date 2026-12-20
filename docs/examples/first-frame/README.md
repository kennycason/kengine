# First frame

A standalone game for Apple Silicon and N64. The arrow keys
move a square. One JVM test checks the portable commands. The macOS executable
also has a single-frame mode for testing startup and shutdown without opening
a real window. This is an independent Gradle build, outside Kengine's module list.

Use JDK 17, Xcode and the SDL libraries under `/opt/homebrew`. The app links
SDL3, SDL3_image and SDL3_ttf. See [Kengine installation](../../../README.md#installation)
for the engine checkout prerequisites. The first build may download dependencies.

## Run from the Kengine root

```sh
sample=docs/examples/first-frame
./gradlew -p "$sample" -PkengineDir="$PWD" jvmTest linkDebugExecutableMacosArm64
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy \
  "$sample/build/bin/macosArm64/debugExecutable/first-frame.kexe" --smoke
```

Omit the environment variables and `--smoke` to play. A smoke pass ends with
`First frame submitted`. This mode drives the adapter directly so a thrown
rendering error fails the process. The dummy driver cannot validate pixels.

## Start a separate project

On Apple Silicon, run `./gradlew :kengine-setup:run` at the Kengine root.
[Kengine Setup](../../../kengine-setup/README.md) uses this sample as its template.
The following manual steps also work.

Copy this folder's `src`, Gradle scripts and `.gitignore` into an empty directory
beside the `kengine` checkout. Copy `gradlew`, `gradlew.bat` and `gradle/wrapper`
from the checkout, preserving the wrapper directory structure. From the new root run

```sh
./gradlew jvmTest runDebugExecutableMacosArm64
```

The default engine path is `../kengine`. Override with `-PkengineDir=/absolute/path/to/kengine`.
The `local.kengine` coordinates are local Gradle substitutions. No GitHub Packages
credentials are involved. Keep the Kotlin plugin version aligned with the checkout.

## Build an N64 ROM

Use a checkout with the [N64 prerequisites](../../NINTENDO_64.md#build-commands).
From the separate game directory, run the engine wrapper with the init script
for this invocation only. Change `engine` if the two folders are elsewhere.

```sh
engine=../kengine
"$engine/gradlew" -p "$engine" -I "$PWD/n64.init.gradle.kts" \
  -PfirstFrameDir="$PWD" -Pkengine.enableNintendo64=true \
  :games:first-frame-n64:buildN64Z64
```

To run the command from this example directory inside Kengine, set
`engine=../../..` in place of the first line. Open
`build/n64/first-frame-n64.z64` in ares. The D-pad moves the square.

The init script includes this directory as a project in Kengine and selects
`n64.gradle.kts` only for that invocation. The normal JVM and desktop build
keeps its own settings. Both hosts compile `src/commonMain/kotlin`. The N64
factory imports the package-qualified no-argument class `firstframe.FirstFrame`.
Choose a unique project path and artifact name for a new game because the
engine stages intermediates by artifact name. Keep the init script local to
the command. There is no need to install it in Gradle's global init directory.
