# Kengine framework review

Reviewed 2026-12-19 at `b1c5723`. The [architecture guide](ARCHITECTURE.md) covers
how to work in the tree. The [N64 study](N64_PERFORMANCE.md) covers measured size,
visibility, audio and hardware experiments separately.

**Build the smallest game outside this repository first.** It gives a project
generator a real target, catches release failures that an in-tree game cannot
see, and lets a second game own its content and version schedule. I tested this
with [First frame](examples/first-frame/README.md), a standalone project using a
local Kengine checkout. Its JVM test passed, its macOS ARM64 executable linked,
and it submitted a frame and shut down with dummy SDL drivers. The same game
also built a 352 KiB N64 ROM from a folder outside Kengine.

## Priorities after the review

| Order | Change | First proof of value |
|---|---|---|
| 1 | [Kengine Setup](../kengine-setup/README.md) for Apple Silicon | A generated project in a path containing spaces passes its JVM test, submits a Mac frame and builds an N64 ROM |
| 2 | Make the portable contract testable across hosts | The same recorded input produces the same game state and commands. Every host reports unsupported commands and dropped work |
| 3 | Extract the N64 asset builder and room lifecycle | An external game can build and revisit a small room with bounded memory use |
| 4 | Make 3D capability and resource lifetime explicit | On each supported GPU backend, the viewer can open a scene, change models, resize and close without losing resources |
| Later | Repair Windows setup and the published dependency graph | A clean consumer links against a temporary Maven repository with no Kengine source checkout or credential requirement |

**Progress since the review.** Setup now has five standalone starters.
The [room test](../kengine-setup/templates/room/FirstFrameTest.kt) replays a
jump, slope, doorway, pickup and return trip on the overhead and 3D paths.
The [asset builder](../kengine-core/src/jvmMain/kotlin/com/kengine/n64/N64World.kt)
streams opaque rooms from DragonFS and keeps shared meshes resident. The
looping test cycles through 20 room IDs using two layouts. It also covers
jumping onto a moving platform, turning the camera through both limits,
riding through reversals and stepping off.
[North Gate II](../games/north-gate-n64/README.md) adds a separate replay
for the bridge, cave, low ceilings, lift and return trip. It exercises 28
resident meshes across two streamed rooms, including eight poses from
[a textured GLB](NINTENDO_64.md#importing-textured-glb-models-and-animations). Next measure transition time
with larger rooms. See the [3D boundary](ARCHITECTURE.md#sharing-3d-gameplay).

## 1. Make installation reliable

### Confirmed release blockers

- **Windows CI fails before Kotlin runs.** In the [merged build log](https://github.com/kennycason/kengine/actions/runs/50578889288/job/156067362986#step:5:34)
  the checksum passes and GNU tar reports `Cannot connect to D: resolve failed`.
  The Chipmunk step in [build.yml](../.github/workflows/build.yml) passes a
  Windows drive path to MSYS2 tar. I reproduced the same error with GNU tar
  1.34. Set `chipmunk_temp="$(cygpath -u "$RUNNER_TEMP")"` once and use it
  for archive, extraction and CMake paths. Verify the whole Windows job,
  including DLL loading. The current `linkDebugTestMingwX64 || true` plus an
  optional executable can silently skip tests.
- **A package consumer cannot resolve the current engine graph.** The [root
  publication list](../build.gradle.kts) omits `kengine-core`, although
  [kengine](../kengine/build.gradle.kts) exports it and [core](../kengine-core/build.gradle.kts)
  exports math. Locally generated POMs request `kengine:kengine-core:unspecified`
  and `kengine:kengine-core-macosarm64:unspecified`. This finding is about a new
  release from this commit. Existing releases were not audited.
- [publish.yml](../.github/workflows/publish.yml) also omits math and 3D from
  its explicit publication tasks and still uses `macos-14` and the removed
  MINGW64 Chipmunk package. Share dependency setup across build and publish.
  Generate per-platform publication tasks from a single module list. Decide
  explicitly whether 3D UI is public and keep the model viewer an app.

Reproduce the POM check on Apple Silicon without publishing anything.

```sh
./gradlew :kengine:generatePomFileForKotlinMultiplatformPublication \
  :kengine:generatePomFileForMacosArm64Publication
grep -A2 'kengine-core' kengine/build/publications/*/pom-default.xml
```

Add a CI consumer that publishes into a fresh file repository, checks both
Gradle module metadata and POMs, then builds from a separate directory with
composite substitution disabled. Test the native variant as well as JVM.
A local composite build can mask this exact packaging defect.

### Two independent games today

The [sample settings](examples/first-frame/settings.gradle.kts) map two local
coordinates explicitly with Gradle [composite builds](https://docs.gradle.org/8.14.9/userguide/composite_builds.html).
This works even while core lacks a published version. For desktop development
it avoids copying engine sources. Pin the checkout revision in the game’s build
instructions so teammates can reproduce it.

N64 has an extra constraint. [KengineN64GamePlugin](../buildSrc/src/main/kotlin/KengineN64GamePlugin.kt)
looks up `:kengine-n64` in the current root. The backend discovers game extensions
from `rootProject.allprojects`, then compiles source roots and generated factories.
An included build has its own project graph and its own private `buildSrc`.

The [example init script](examples/first-frame/n64.init.gradle.kts) registers
the external directory as a game project for **one Gradle invocation**. Its
[alternate build script](examples/first-frame/n64.gradle.kts) applies the
existing N64 plugin to the same portable source. I built from an external
directory without editing the engine settings or copying game code into the
engine. The game owns its ROM output. The engine owns intermediate files
keyed by artifact name. Assign distinct names when adapting the example.

This is the shortest route to a separate repository today. For long-term
distribution move the conventions to a Gradle plugin build, make host sources
and tools versioned inputs, and remove hard-coded root project names. Test an
asset-bearing consumer as well as the small procedural sample.

## 2. A setup program worth maintaining

[libGDX Liftoff](https://libgdx.com/wiki/start/project-generation) lets the user
choose targets, extensions and a template before generating a normal Gradle
project. Kengine's most useful addition would be a **doctor** that tells users
which requested targets work on their machine before they compile.

I found host detection in 18 game build scripts. [KengineNativePlugin](../buildSrc/src/main/kotlin/KengineNativePlugin.kt)
also assumes an in-tree engine project and has its own linker options. Consolidate
on [KengineBuildTarget](../buildSrc/src/main/kotlin/KengineBuildTarget.kt) and
[PlatformConfig](../buildSrc/src/main/kotlin/PlatformConfig.kt). Generate only
the game, tests and thin launchers. Avoid copying compiler and packaging logic
into every new game.

The [Mac app and CLI](../kengine-setup/README.md) now share a generator.
Portable 2D includes an optional N64 build script. N64 3D adds a JVM mesh
baker and overhead map. Switch and both desktop starters share a star game
with three renderers. The [verification script](../kengine-setup/verify.sh)
tests all five projects and offers ROM, NRO and Metal checks. The UI checks
local console target settings and compiler paths. Further work could include the following.

- **Doctor** — check JDK, host/target, SDL headers and libraries, optional module
  dependencies and shader formats. For requested consoles check the actual fork
  target list, target runtime, SDK revision and converter binaries. Report the
  failing command and remedy. Keep inspection read-only and independent of Docker
  for desktop-only users.
  In particular, the backend scripts currently fall back to `linux_mips32` and
  `linux_arm64` without target overrides. Check for `n64_mips32` and
  `switch_arm64` explicitly. Report inconsistent host selectors too.
  `KengineBuildTarget` still accepts `macosX64` although Kotlin 2.5 removed it.
- **Templates** — Switch 2D and a GPU 3D template once the requested shader
  set is available. Reject combinations that would silently lose commands.

## 3. Strengthen the portable game loop

Keep the small [PortableGame](../kengine-core/src/commonMain/kotlin/com/kengine/PortableGame.kt)
interface. [Boxxle](../games/boxxle-n64/src/commonMain/kotlin/boxxle/BoxxleN64Game.kt)
already handles a platform difference with one delegated class. The useful
abstraction is a tested host contract.

| Implemented since the review | Next test |
|---|---|
| SDL and N64 expose both stick axes, positive Y forward. `InputTrace` records normalized values and buttons | Check controller dead zones and disconnects on hardware. Switch still supplies buttons |
| All three text decoders read scale from `FIELD_WIDTH`. N64 clips scaled pixels at the screen edge | Compare glyph pixels at multiple scales on each host |
| `RenderContext.supportsWorld3D` gates world and mesh commands. Rejections count as drops | Expose the N64 host’s missing-mesh and cache diagnostics in automated tests |
| The headless driver supports one tick per step and an optional fixed-step clock with bounded catch-up | Test opting into the clock on a live host, including short button taps between ticks. Preserve the existing default cadence |
| Replay tests compare command fields, text, storage, audio events and drops | Extend coverage to host output, including sprite tint and clipping |

The [portable frame contract](ARCHITECTURE.md#portable-frame-contract) includes
a replay example. The [N64 study](N64_PERFORMANCE.md#4-frame-time-and-memory-on-target)
records a command-copy allocation problem uncovered during repeated room visits.

## 4. Desktop 2D, 3D and supporting systems

| Area | What to keep and where to invest |
|---|---|
| SDL, hooks and scenes | Keep `createGameContext` as the owner. In [SceneManager](../kengine/src/nativeMain/kotlin/com/kengine/scene/SceneManager.kt), an animated pop/replace removes the old scene before its completion callback. Shutdown or another transition can discard that callback. Test exit and cleanup exactly once on interruption, including a transition started in `to.update()` |
| 2D rendering and UI | Keep the existing scene stack, sprite batch and view system. Add atlas/tint and text comparison fixtures across hosts before expanding the UI API. Desktop and N64 both ignore the supplied tint on a successful portable sprite draw |
| GPU support | The [shader build](../kengine-3d/build.gradle.kts) compiles Metal and creates empty SPIR-V and DXIL directories. This checkout produced 14 Metal libraries from seven shader pairs. A requested format bit cannot supply missing shaders. Check complete vertex/fragment pairs and [SDL binding conventions](https://wiki.libsdl.org/SDL3/SDL_CreateGPUShader), then render a textured depth-tested scene on each advertised backend |
| GPU lifecycle | Keep `GpuResourceScope3D` and explicit owned/borrowed resources. In [GpuContext.render](../kengine-3d/src/nativeMain/kotlin/com/kengine/three/GpuContext.kt), an exception from the draw block bypasses pass end and submission. Test failure paths with SDL's [swapchain restrictions](https://wiki.libsdl.org/SDL3/SDL_CancelGPUCommandBuffer) in mind |
| Scene cost | [Scene3D](../kengine-3d/src/nativeMain/kotlin/com/kengine/three/Scene3D.kt) traverses visible items in insertion order. Preparation allocates pose-validation collections. Count visible bounds, draws, state changes, skinning mode and upload bytes in the viewer before adding opaque sorting or reusing scratch storage. Preserve transparent and UI order |
| Collision | [StaticMeshCollider3D.resolveCapsule](../kengine-3d/src/nativeMain/kotlin/com/kengine/three/StaticMeshCollider3D.kt) uses `return@repeat` on no contact. It runs the remaining iterations, scanning all triangles again at the same position. Break on no penetration and measure a large empty-space query. Add a grid or BVH only after comparing candidate counts and contact equality |
| Models and tooling | Reuse the importer and model viewer. Share a build-time report for material count, decoded bytes, texture restrictions, collision bounds and unsupported animation. Move the reusable parts of the 1,184-line level baker out of the game Gradle script while keeping per-game material policy in the game |
| Sound, physics and network | Keep SDL_mixer, Chipmunk and SDL_net optional. Test scene teardown with active audio, bodies and open connections. Drive physics with the simulation tick. Keep network reads and audio callbacks independent of rendering |
| Verification | Current build jobs explicitly skip broad test tasks and run selected native binaries. Add a fast JVM portable job, noninteractive 3D tests and the external consumer. Keep GPU, controller and console soak runs clearly labeled. Playdate remains blocked on CPU targeting |

### What to share between projects

For a free-camera platformer, test a slope, a moving support, a jump and camera
obstruction. For a room-based exploration game, test a doorway, return trip,
a persistent pickup and a cold boot. Both benefit from stable asset IDs,
compact collision queries, an input trace, bounded room loading and a versioned
save record. Keep traversal rules, camera policy, inventory, characters, level
layouts and asset rights in each game. Use original or licensed fixtures for
framework tests and generated projects.

### Verification scope

This is a source and build review across the module graph with targeted runtime
checks. At the reviewed commit, 69 JVM tests passed across core, Boxxle core and
the two N64 test modules. The macOS native binaries passed 142 3D, 5 GPU UI,
8 importer and 12 viewer tests under dummy drivers with the existing CI filter.
The standalone smoke test checks startup, command submission and shutdown.
I also unpacked the starter outside the checkout in a path containing spaces,
ran the JVM test, linked and ran the desktop smoke test, and verified the
N64 output size, big-endian header and title. The ROM was built with a cached
SDK. GPU output, controller feel and console execution were outside that review.

The follow-up room check used keyboard input on Apple Silicon and a scripted
route in ares v148. Both reached the pickup and returned home. The
[replay instructions](../kengine-setup/README.md#verify-changes) describe how
to repeat the emulator check. The [streaming follow-up](N64_PERFORMANCE.md#streamed-room-test)
reached 39 room loads across 20 IDs in ares. The three new Mac previews
rendered, accepted keyboard input and collected a star. The Switch build
produced an NRO with the expected header. Physical console tests remain open.
