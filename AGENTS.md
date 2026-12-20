# Kotlin compiler fork

Kengine maintains its own Kotlin/Native compiler fork at
https://github.com/kennycason/kengine-kotlin, normally checked out beside this
repository as `../kengine-kotlin` on `kengine/consoles`.

The unified fork provides Nintendo Switch (`switch_arm64`) and Nintendo 64
(`n64_mips32`) support. Preserve both targets when upgrading upstream Kotlin.
The `kengine-kotlin/` directory inside this repository contains helper tooling,
not the compiler sources. Machine-local compiler paths and target overrides live
in `kengine-kotlin/local.properties`.

Desktop builds use the published Kotlin Gradle plugin. Enabled console tasks
invoke the fork's `kotlinc-native` and `cinterop` directly. Keep the Kotlin version
in `gradle/libs.versions.toml`, the buildSrc Kotlin Gradle plugin dependencies, and
the fork's upstream base aligned. Kotlin's compiler bootstrap version is an
upstream build requirement and is separate from the version being built.

## Finding the right code

- Start with [architecture and host contracts](docs/ARCHITECTURE.md).
  [First frame](docs/examples/first-frame/README.md) is a standalone consumer
  with a JVM command test, a macOS smoke test and an opt-in N64 build.
  Its desktop build has a separate Gradle root.
- [Kengine Setup](kengine-setup/README.md) reads First frame for the base
  project, [room files](kengine-setup/templates/room/) for N64 3D and
  [star game files](kengine-setup/templates/stars/) for Switch and desktop.
  Run `./kengine-setup/verify.sh` on Apple Silicon after changing the template,
  wrapper or generator. Add `--n64` to exercise both external ROM builds.
  Use `--replay` for a looping 20-ID room test, `--switch` for the NRO and
  `--gpu` for a Metal frame. Flags can be combined. Watch heap and load counts.
  Keep the JVM room pack layout and `kengine_n64_rooms.h` in sync.
- For portable gameplay, follow `games/boxxle-core`, its desktop launcher and
  the tiny `games/boxxle-n64` wrapper. Keep common logic free of SDL. Check the
  Kotlin buffer, SDL adapter and both C hosts when changing a command field.
- Desktop 3D uses SDL GPU. N64 3D uses portable commands and libdragon.
  Read [N64 setup](docs/NINTENDO_64.md) and the [performance study](docs/N64_PERFORMANCE.md)
  before changing the host, ABI, collision data or asset generators.
  The N64 build uses `gc=noop`. Avoid per-frame Kotlin allocations.
- Edit generators before regenerating tracked assets. The platformer baker
  lives in `games/mario-n64/build.gradle.kts`. The model demo has its own
  generator and different projection limits.
- [Framework review](docs/FRAMEWORK_REVIEW.md) separates verified behavior
  from proposed features. Keep hardware, emulator, headless and build-only
  results distinct when reporting changes.
