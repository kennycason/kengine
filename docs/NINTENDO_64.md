# Nintendo 64 development

Kengine builds N64 homebrew ROMs with a custom Kotlin/Native compiler and a
libdragon C host. The desktop SDL GPU demos and the N64 renderer share ideas,
math and offline source assets. Their runtime rendering APIs differ.

- [Build commands](#build-commands) cover the game targets and prerequisites.
- [First frame](examples/first-frame/README.md#build-an-n64-rom) builds a game from a separate directory without a settings edit.
- [Performance study](N64_PERFORMANCE.md) covers memory, asset packing, visibility,
  presentation, storage limits and proposed benchmarks.
- [Platformer physics notes](MARIO_N64_PHYSICS.md) record earlier controller,
  rendering and ABI experiments. Treat historical timings as checkpoints.
- [Architecture](ARCHITECTURE.md) covers portable command layout and host differences.

## Current Direction

### N64-Style 3D Track

The main validation bed is `games:mario-3d`. It already exercises a Mario 64-style third-person platformer loop with imported GLB assets, terrain collision, camera-relative movement, animation, enemies, collectibles, and a GPU UI HUD.

The engine work behind that demo lives mostly in:

- `kengine-3d`: SDL GPU rendering, cameras, model loading, animation, scene submission, collision helpers, debug rendering, and GPU resource management.
- `kengine-3d-ui`: GPU-compatible UI controls and text rendering for 3D windows.
- `kengine-3d-model-viewer`: model inspection, preset loading, animation playback, lighting/background tuning, and asset diagnostics.
- `kengine-3d-importer`: preflight boundary for runtime-ready model formats versus source formats that must be exported externally.
- `kengine-math`: common math primitives shared by core, desktop 3D, Switch, and N64 harness code.
- `tools/extract_glb_animations.py`: extracts the repo-safe animated Mario GLB from the larger local source asset.

### Kotlin/Native Target Track

Kengine maintains [its own Kotlin fork](https://github.com/kennycason/kengine-kotlin), checked out at `../kengine-kotlin` on the unified `kengine/consoles` branch. It provides both the Nintendo Switch `switch_arm64` and Nintendo 64 `n64_mips32` Kotlin/Native targets. Both console modules use opt-in Gradle tasks, direct `kotlinc-native`/`cinterop` invocation, Kotlin static libraries, a small C host, converted assets, and portable command buffers owned by `:kengine-core`.

The earlier separate `kengine-kotlin-n64` and Switch checkouts have been superseded by the unified fork. Compiler paths are configured in `kengine-kotlin/local.properties`; preserve both targets and their runtime/toolchain changes when updating the fork's upstream Kotlin base. See [Kengine Kotlin Fork](../kengine-kotlin/README.md).

### Game and renderer paths

For a separate game repository on Apple Silicon, launch [Kengine Setup](../kengine-setup/README.md)
with `./gradlew :kengine-setup:run`. Choose **N64 3D** or enable Nintendo
64 in **Portable 2D**. Run `./build-n64.sh` in the new game directory.
The ROM lands in the game's `build/n64/` directory.

| Module | What it exercises |
|---|---|
| [boxxle-n64](../games/boxxle-n64/build.gradle.kts) | Delegates to `boxxle-core` with N64 timing. Imports sprites and effects and explicitly adds the main music track |
| [north-gate-n64](../games/north-gate-n64/) | Original third-person platformer with two streamed rooms, layered collision and a replay ROM |
| [snake-n64](../games/snake-n64/) | Software-projected wireframe game through the 2D command buffer |
| [n64-demo](../games/n64-demo/README.md) | OBJ/MTL model lab, software projection, asset preflight and sound |
| [mario-n64](../games/mario-n64/README.md) | Triangle-grid camera clearance, baked actors, patrols, summit fight and a replay ROM |

A wrapper applies `kengine.n64-game` and sets `mainClass` to a no-argument
`PortableGame` implementation. `gameSourceProject` adds another project's common
sources. `assetsFrom` imports portable sprites and sound effects. Add individual
tracks with `music` to control resident PCM size.

### Random worlds

Emulators can repeat the same CPU tick count on every cold boot. For a new
default world on each launch, set `realTimeClock.set(true)` in `kengineN64`.
This requests Joybus RTC support in the ROM header. A game can put a
console-specific entry point in `src/n64Main/kotlin` alongside its shared
`src/commonMain/kotlin` code. Call
[`kengine.n64runtime.n64SessionRandom()`](../kengine-n64/src/main/kotlin/KengineN64Random.kt)
once in that entry point. Pass the resulting Kotlin `Random` to the
shared game's title menu. The adapter handles native interop. The N64
build compiles the game and runtime together, so the Kotlin helper can
stay internal and out of the generated C API.

The host mixes libdragon entropy with the cartridge time when available.
Without a clock, deterministic emulators can repeat the initial roll. Keep
the suggested seed separate from the generator so a player can enter a code
and revisit that world. See [reproducible worlds](ARCHITECTURE.md#reproducible-worlds)
for the portable code editor and deterministic generator. Leave the clock
disabled for fixed replays.

### Cartridge saves

Set `sram.set(true)` inside `kengineN64` to back the game's `PortableStorage`
with 32 KiB SRAM. Both ROM builders declare SRAM in the header and can combine
it with RTC. Check that the emulator or flashcart uses SRAM 256 Kbit. Follow
the cart's instructions for flushing saves before changing ROMs.

The first 256 bytes are reserved for boot probes. There are eight keys,
each up to 1,968 bytes. The combined namespace, dot and
key must fit 31 ASCII characters. Without SRAM, the default remains 16 volatile
512-byte slots. A save alternates between two checksummed banks, commits the
header last and reads back the result. Startup selects the newest valid copy.
Check save/delete results and version your own payload. Save at checkpoints,
outside rendering. The host performs synchronous DMA. Run
`sh kengine-n64/test-runtime-stubs.sh` for simulated power loss and corruption.

### Simulation timing and diagnostics

By default the N64 host updates once per rendered frame and displays performance
counters. For a game whose jumps and acceleration are tuned in 60 Hz ticks, set
these options in the game's N64 wrapper.

```kotlin
kengineN64 {
    updateHz.set(60)
    showPerformanceOverlay.set(false)
}
```

`updateHz` accepts 1–60, or 0 for the default cadence. The host waits until the
next tick before polling the controller. If rendering falls behind, it runs up to
four update/audio pairs with the same input sample and draws once. Longer stalls
skip the remaining overdue ticks. Update an [`InputEdges`](ARCHITECTURE.md#portable-frame-contract)
tracker once per simulation tick so a fresh press fires only once.
The overlay reports presented frames per second, so a 30 FPS
scene can still advance the simulation at 60 Hz.

The [controller packer](../kengine-n64/src/main/c/kengine_n64_input.h) puts
held and newly pressed buttons in the low 14 bits using `InputState`'s
layout. A raw stick axis beyond ±20 also sets its digital direction.
When either axis crosses that threshold the host keeps both signed bytes,
including the smaller component of a shallow aim. Kotlin normalizes each
axis to ±1000 at ±85. A deeper flick can therefore cross a game's analog
threshold after the digital direction is already held.

With `showPerformanceOverlay` enabled, `CMD=210/446+0` means 210 render
commands this draw, a peak of 446 and zero drops since boot. `A` uses the
same format for the last audio tick, including every catch-up tick in its
peak and drop total. The first line turns red after a drop. Missing GL
resources count toward render drops. Audio drops count rejected commands,
so a zero here does not rule out a playback underrun.

`K` and `R` report Kotlin and rendering time in milliseconds. `F` counts
frames, `H` shows used and total heap, and `MIN` is the least free heap
sampled at the end of a frame, in KiB. Compare `H` at matching points on
successive laps after loading the meshes. `S` counts updates skipped by the
four-tick catch-up cap. Room packs also show a load count under `L`.

By default, for GL games with sound the host submits audio commands and fills available
buffers before recording a scene, after rendering and during long waits. This
keeps the mixer's RSP work outside display list recording. Avoid blocking
during a scene because it can drain the buffers. Channel zero sustains music.
Notes and effects use seven more channels. The mixer prefers a free channel,
then the sound closest to finishing. Other games keep the audio interrupt
callback and three rotating channels for effects.

Games with long updates or frequent voice changes can set
`cpuAudioMixer.set(true)` in `kengineN64`. This mixes resident 22,050 Hz mono
samples on the CPU with one looping channel and seven one-shots. The host
fills the third audio buffer between frames while the first two play or
wait for DMA. If an update runs long, an AI interrupt can refill the queue
without touching the RSP. Each gain change takes about 6 ms. A soft limiter
handles overlapping peaks. Check both frame time and the audio queue when
enabling this option.

For longer tracks, the Docker build can stream all declared `music(...)`
assets from DragonFS. Set both `cpuAudioMixer.set(true)` and
`streamMusic.set(true)`. Use the same `AudioAssetId.music(...)`,
`loopMusic` and `stopMusic` calls. Reissuing an ID changes its gain without
restarting it. Fade to zero with `MusicLoop` before changing tracks.
One-shot effects stay resident and mix into both sides before limiting.

By default the converter writes 22,050 Hz 16-bit stereo PCM (88,200 bytes
per second). The foreground refills a 256 KiB ring in 1,024-frame chunks.
For smaller tracks, also set `adpcmMusic.set(true)`. This requires both
options above. FFmpeg writes raw stereo IMA ADPCM blocks, each containing
1,017 stereo frames in 1,024 bytes (about 22,200 bytes per second). The
foreground decodes up to four blocks per call into the same PCM ring.
This saves cartridge space at the cost of lossy encoding and CPU time.

Budget less than 16 MiB per encoded track and 64 MiB for the whole cartridge.
The full ring holds just under three seconds of audio. The AI interrupt
reads only published frames and never decodes or runs filesystem code.
A stall longer than the available read-ahead can still interrupt music.
Test level generation, track changes, long sessions and loop boundaries
on the intended target. With room streaming enabled the same DragonFS
image contains both the room pack and the tracks.

For a sequenced score, use the [portable audio helpers](ARCHITECTURE.md#sequencing-music-and-effects)
once per simulation tick. Both N64 mixers change the volume of a repeated
music ID without restarting the sample. Several ticks can run between
buffer refills. At 60 Hz Astra 64 uses `MusicLoop(fadeStep = 35, silentTicks = 6)`
to leave time for the outgoing loop to reach silence. Cue priorities
choose which sounds to submit for a tick. Once submitted, a sound uses
the host's usual channel selection.

N64 static libraries use `gc=noop` with the manual scheduler. No collection
runs during play. Reuse objects and check heap use during a long session.
See the [Astra 64 measurements](N64_PERFORMANCE.md#astra-64-frame-and-audio-timing).

### Streaming rooms and keeping shared meshes

The [room baker](../kengine-setup/templates/room/BakeRoom.kt) runs on the JVM.
It uses [N64World](../kengine-core/src/jvmMain/kotlin/com/kengine/n64/N64World.kt)
to index signed 16-bit positions and group triangles by opaque RGB color.
Use distinct nonzero IDs across rooms, procedural meshes and imported poses.

| Baker call | Render command | Lifetime |
|---|---|---|
| `world.mesh(id) { … }` | `drawMesh3D` or `drawWorld3D` | Resident header data and one GL slot per baked mesh |
| `world.model(id, model)` | `drawMesh3D` | Resident GLB rest pose |
| `world.pose(id, model, name, seconds)` | `drawMesh3D` | One resident frame sampled from a GLB clip |
| `world.animation(clip, model, name)` | `drawMesh3D(clip.meshAt(tick), …)` | One resident mesh per sampled frame |
| `world.room(id) { … }` | `drawWorld3D` | One buffer sized for the largest room, drawn directly from packed index batches |

The generated header sizes the GL table for the resident mesh count.
The baker rejects more than 64 meshes. Older headers without a count
keep 16 slots. A room-only build reserves one unused slot. Each slot
costs 144 bytes on this target before first-use GL allocations.
`world.report()` gives raw geometry sizes, pack size and the largest
room buffer. Leave headroom for descriptors, display lists and textures.

The generated script runs `./gradlew bakeRoom` before building the ROM.
The game sets two properties in `n64.gradle.kts`.

```kotlin
kengineN64.worldMeshHeader.set(layout.buildDirectory.file("generated/n64/kengine_n64_world_mesh.h"))
kengineN64.worldRoomPack.set(layout.buildDirectory.file("generated/n64/rooms.bin"))
```

The Docker staging task tracks both files and rejects missing inputs. Each
room's offset and length live in the header. The binary pack goes into
DragonFS as `/rooms.bin`. For resident geometry alone, omit `worldRoomPack`.
Existing games can also leave their header at `src/main/c/kengine_n64_world_mesh.h`
for automatic discovery. A header enables GL and RDPQ.

The [room loader](../kengine-n64/src/main/c/kengine_n64_rooms.h) opens the
pack once. A change of streamed room ID triggers a synchronous read after
the previous frame's RDP wait. The loader checks lengths, IDs, indices and
color batches before drawing. GL consumes the unsigned 16-bit indices in
place. This path supports untextured, opaque scenery. Budget the largest
room, resident meshes and the directory together. Large rooms can stall the
transition frame.
The overlay's `L` counts successful room reads. Missing meshes, invalid rooms
and cache overflow show a warning and contribute to the drop count after `+`.

Emit a clear, one `drawWorld3D`, then `drawMesh3D` instances and 2D HUD commands.
The host uses the first valid world and draws the later instances with that
camera and depth buffer. Earlier 2D commands other than the clear are skipped.
The software world fallback cannot draw transformed mesh instances.

### Importing textured GLB models and animations

The [North Gate II baker](../games/north-gate-n64/src/jvmMain/kotlin/northgate/BakeWorld.kt)
uses the [Sunwing GLB](../games/north-gate-n64/assets/sunwing.glb) directly.
The JVM samples the skeleton and converts images during the build. The
console selects an integer mesh ID and draws a display list.

To try this in an N64 3D project from Setup, copy the GLB to
`assets/sunwing.glb`. In `build.gradle.kts`, replace the `args(...)` line
in `bakeRoom` with the following. Declaring the input makes Gradle rebake
after an art edit.

```kotlin
val glb = layout.projectDirectory.file("assets/sunwing.glb")
inputs.file(glb)
args(worldHeader.get().asFile.absolutePath, roomPack.get().asFile.absolutePath, glb.asFile.absolutePath)
```

In common code, import `com.kengine.three.MeshClip3D` and add a shared
definition inside `object Room`. IDs 40 through 47 are free in the starter.

```kotlin
val FLIGHT = MeshClip3D(firstMeshId = 40, frameCount = 8, ticksPerFrame = 2)
```

In `src/jvmMain/kotlin/BakeRoom.kt`, import `com.kengine.n64.N64Glb`.
Add these lines after creating `world` and before writing the header.

```kotlin
val model = N64Glb(File(args[2]), unitsPerMeter = 100.0)
println(model.report())
world.animation(Room.FLIGHT, model, "Flutter")
```

In `MainGame`, initialize `private var flightTick = 0`. Advance it once in
`update` and reset it on Start. Place the draw at the end of the 3D branch
after `drawObstacles(render, 1)` to preserve the starter tests' player and
lift command positions.

```kotlin
// update
flightTick = (flightTick + 1) % Room.FLIGHT.durationTicks

// draw
render.drawMesh3D(Room.FLIGHT.meshAt(flightTick), -96, 84, 180)
```

Run `./gradlew bakeRoom jvmTest` and `./build-n64.sh`. The butterfly
hovers to the left of the starting point on N64. The Mac view stays a map.

#### Timing and cost

- `model.clips` lists source names and durations in seconds. An unnamed clip
  uses `animation_0`, `animation_1`, etc. Choose unique names when exporting.
- Loops sample the whole duration at equal intervals, leaving out the
  repeated endpoint. With `loop = false`, the final frame samples the end
  and holds. A one-frame clip samples time zero. For one particular pose
  use `world.pose(48, model, "Flutter", seconds = 0.125)`. For static art
  use `world.model(49, model)`.
- Playback speed belongs to the game. Eight frames held for two updates
  each give a 16-tick loop. For locomotion, pass `CharacterAnimation3D.ticks`
  to `meshAt` to restart on motion changes. Keep movement clips in place
  when the motor already supplies world movement. The baker preserves
  root motion, the authored origin and Y-up axes across poses.
- Reuse one `N64Glb` instance across clips and poses. They share triangle,
  color and texture tables and the GL upload. Each frame adds a display
  list slot and 10 bytes per textured vertex (6 for wholly flat models).
  `model.report()` gives per-pose and shared sizes. `world.report()` counts
  shared data once. Budget display lists and linker padding separately.

#### Export settings

Export a binary glTF 2.0 file with one embedded buffer, a default scene,
triangle lists and embedded PNG or JPEG base color images. Use the following
subset for the libdragon GL renderer.

| Feature | Supported data |
|---|---|
| Geometry | Indexed or unindexed triangles, dense float positions, up to 65,536 vertices across the scene. Positions must fit signed 16-bit game units after scaling |
| UVs | `TEXCOORD_0` as floats or normalized unsigned bytes or shorts. The top left is (0, 0). UVs use signed 16-bit values in units of 1/1024 |
| Materials | Up to 32 used materials. Flat base color or a tinted base color texture with `OPAQUE` or `MASK`. Lighting, metallic, roughness and normal maps have no effect |
| Textures | Nearest sampling, each axis rounded down to a power of two up to 32. RGBA5551, at most 2 KiB per texture. Repeat, mirrored repeat and clamp-to-edge wrap modes |
| Nodes | Static matrices or translation, rotation and scale. Animated nodes use `LINEAR` or `STEP` keys, with shortest-arc quaternion interpolation for linear rotation |
| Skinning | Up to four joints per vertex, `JOINTS_0`, `WEIGHTS_0`, optional inverse bind matrices. Put the joints in the selected scene |

Bake UV transforms and vertex colors into the source assets. Disable
compression, sparse accessors, morph targets and blended transparency.
Resample cubic animation curves on export. Collision stays in game code.

### Character movement and camera

The [room starter](../kengine-setup/templates/room/FirstFrame.kt) uses
integer coordinates with +Y up and +Z south. All gameplay runs in common
Kotlin. See [controls and replay](../kengine-setup/README.md#play-the-3d-room).

- Build a [CharacterMotor3D](../kengine-core/src/commonMain/kotlin/com/kengine/three/CharacterMotor3D.kt)
  once. Supply X/Z bounds, solid wall rectangles and a continuous terrain
  height query. Call `reset(x, z)` at spawn and on room changes. The two
  rectangle axes are X and Z. The walls extend through the full height.
- For bridges, caves and ledges, set `height` and pass an array of
  [SolidBox3D](../kengine-core/src/commonMain/kotlin/com/kengine/three/SolidBox3D.kt)
  bounds in `solids`. Use `reset(x, y, z)` for an upper-floor spawn.
  The square body slides along sides, lands on the highest crossed top,
  and stops rising at the nearest ceiling. Its `floorY` excludes moving
  decks. Check `support` for a ride. A rising lift releases a rider at a roof.
- `stepHeight` defaults to zero. Raise it to climb low boxes and follow
  shallow steps down. Set `maxGroundChange` to the largest expected terrain
  height change in one tick. Higher rises block that axis and larger drops
  start a fall. The default follows continuous terrain. Terrain samples use
  the center at axis endpoints, so use solids for thin barriers.
- Author the geometry from the same data. Use `box(bounds, rgb)` for a
  solid and `terrain(ground, xs, zs) { column, row -> rgb }` for a grid.
  Include every slope break in the sorted grid edges. Between samples the
  renderer interpolates planar triangles. A curved or stepped height function
  needs an appropriate grid or separate geometry.
- Call `MovingPlatform3D.moveTo` once per tick before stepping any riders,
  including ticks when the platform stands still. Pass the same active
  platform array to each motor. A jump edge detaches the rider immediately.
  Landing uses the foot center and a downward crossing of the moving top.
  Keep the mesh origin at deck height. The lift and rim use resident mesh
  IDs, so their motion never triggers a room read.
- Call [CharacterAnimation3D.update](../kengine-core/src/commonMain/kotlin/com/kengine/three/CharacterAnimation3D.kt)
  once after the motor moves. Reset both on room entry. Specify run speed in
  units per tick, step length in world units and landing duration in ticks.
  A jump always interrupts the landing pose. The room maps idle, walk, run,
  rise, fall and land to seven baked poses, including a blink. Each pose
  uses one cache slot, and only the current pose draws.
- Set [PortableThirdPersonCamera](../kengine-core/src/commonMain/kotlin/com/kengine/three/PortableThirdPersonCamera.kt)
  yaw before converting right and forward input with `worldX` and `worldZ`.
  One turn is 1024 units. North is 512. Follow the terrain under the player
  after movement to keep jumps out of the camera motion. Call `snap` when
  the player teleports. The room limits yaw to 384–640 and uses the
  eye-to-player segment to hide props.
- [CharacterControls3D](../kengine-core/src/commonMain/kotlin/com/kengine/three/CharacterControls3D.kt)
  reads stick and digital input, rotates through the camera and limits diagonal
  speed. Keep one instance and call `controls.read(input, camera)` before
  `body.step(controls.dx, controls.dz, jump, platforms)`.

[North Gate II](../games/north-gate-n64/) uses the same box for collision,
baking and a vertical camera target. Keep obscuring geometry in separate
resident meshes so the game can hide individual spans.

```kotlin
// Within draw, after the world command. The mesh was baked at world coordinates.
if (!camera.obstructed(body.x, body.y + 4, body.z, bridge, targetHeight = 46)) {
    render.drawMesh3D(bridgeId, 0, 0, 0)
}
```

## Working Principles

- Desktop runtime models use GLB, GLTF or OBJ. Bake N64 geometry offline. Source formats such as FBX, USD, and USDZ should be exported outside the runtime before Kengine loads them.
- Keep the runtime loader small and predictable. Do not add Blender, Assimp, FBX SDK, or USD dependencies to game runtime code.
- Keep the N64 work game-facing first. Features should be proven in `games:mario-3d` or the model viewer before becoming reusable engine APIs.
- Prefer clear low-poly, readable silhouettes, simple lighting, chunky textures, and stable controls over high-fidelity rendering.
- Keep proprietary or oversized source assets out of the repo. The repo can contain the smaller runtime-ready assets we are allowed to keep.
- Keep the Kotlin/Native target work opt-in and machine-local, following the Switch model. Normal Kengine builds must continue to use the stock Kotlin Gradle plugin.
- Do not destabilize `switch_arm64` while experimenting with an N64 target. Shared fork/tooling changes should make both targets easier to maintain.
- Keep any real N64 backend on the portable `:kengine-core` surface first. Do not depend on SDL, desktop `:kengine`, or modern GPU APIs for the hardware-target path.
- Keep libdragon, C interop, ABI support and ROM packaging in `:kengine-n64`.
- Keep shared math in `:kengine-math` so low-level renderer, model, collision, and command-buffer code can use the same types without depending on SDL or desktop engine modules.
- Use software-projected wireframe demos as cheap N64 3D design probes, then promote only the stable parts into reusable N64 renderer code.

## Emulator Compatibility

Modern libdragon uses custom RSP microcode (`rspq`) and sends raw RDP commands directly. This is how real N64 hardware works, but it is incompatible with emulators that use HLE (High-Level Emulation) for the RSP.

HLE RSP plugins (like mupen64plus's default `rsp-hle`) work by recognizing specific microcode patterns from Nintendo's official SDK (F3DEX, F3DEX2, S2DEX, etc.) and reimplementing them on the host CPU. They do not recognize libdragon's custom microcode, resulting in a black screen.

### Recommended Emulators

| Emulator | RSP Mode | libdragon Support | Notes |
|----------|----------|-------------------|-------|
| **ares** | LLE | Works | Recommended for homebrew development. Accurate hardware emulation. `brew install --cask ares-emulator` on macOS. |
| **simple64** | LLE (parallel-rsp/parallel-rdp) | Works | Also accurate. Good alternative to ares. |
| **mupen64plus** (default plugins) | HLE | Black screen | Default `rsp-hle` does not recognize libdragon microcode. |
| **mupen64plus** (parallel plugins) | LLE | Works | Requires `mupen64plus-rsp-parallel` and `mupen64plus-video-parallel` plugins (not in standard Homebrew package). |
| **Real N64 hardware** (EverDrive 64, 64drive) | N/A | Test per build | Verify console RAM configuration and flashcart save settings. |

### Why This Matters

The black screen on mupen64plus does NOT indicate a broken ROM. Commercial N64 games used Nintendo's proprietary microcodes which HLE plugins know about. Homebrew with custom microcodes (all modern libdragon output) requires LLE — actual instruction-by-instruction emulation of the RSP hardware. Check memory size, cache coherency, timing, input, audio and saves on a real console before claiming hardware compatibility.

## Current Assets

`games/mario-3d/assets/models` currently includes:

- `Super Mario 64 Bob-Omb Battlefield.glb`: textured world mesh used for rendering and terrain collision.
- `Mario 64 Model.glb`: static textured Mario mesh.
- `Mario64Animated.glb`: repo-safe animated Mario asset with skinned mesh, skeleton, textures, and gameplay clips.
- `Animated Goomba Super Mario Bros.glb`: node-animated Goomba enemy.
- `Super Mario 64 Bowser.glb`: static Bowser landmark/enemy mesh.
- `Ridley64.glb`: animated N64-era character test asset used by the model viewer.

`games/mario-n64/assets/models/mario-static` contains the first N64-ready static derivative of `Mario 64 Model.glb`, including its nine source textures and attribution/provenance note. Its glTF clamp/repeat modes are retained by the generated N64 mesh contract, preventing the face and cap edge textures from wrapping across their opposite sides.

The [N64 platformer](../games/mario-n64/README.md) now bakes 25 player
poses and both enemy meshes directly from the desktop GLBs. Its Python 3
[baker](../games/mario-n64/bake_actors.py) uses `tools/bake_glb_pose.py`
for offline skinning. The Gradle generator shares indices and textures
across poses. The original seven COLLADA poses remain as reference assets.
The console advances walk and run by distance traveled and submits a
single player mesh per visible frame.

The larger local Mario animation source remains outside the repo at `~/code/mario64-assets/assets/models/Mario 64 Odyssey All Animations 2025.glb`.

To regenerate the split animated Mario asset:

```shell
python3 tools/extract_glb_animations.py "$HOME/code/mario64-assets/assets/models/Mario 64 Odyssey All Animations 2025.glb" games/mario-3d/assets/models/Mario64Animated.glb
```

## Workstreams

### 1. Platformer Feel

- Keep camera-relative movement stable across keyboard and controller.
- Tune walk, run, crouch-walk, jump, double jump, long jump, backflip, falling, landing, damage, and braking states.
- Make movement transitions deterministic enough to test without flattening the game feel.
- Keep controller axis calibration and deadzone shaping reusable for other 3D games.
- Add better state debug output for animation and movement issues.

### 2. Camera

- Keep improving the third-person follow camera as a reusable `kengine-3d` system.
- Support orbit, follow smoothing, distance presets, pitch/yaw limits, collision-aware camera distance, and target height controls.
- Add camera preset/save controls to the model viewer.
- Add debug visualization for camera target, desired camera, actual camera, and obstruction tests.

### 3. Collision And World Interaction

- Improve terrain collision beyond the current height-aware baseline.
- Add slope limits, ledge handling, world bounds, richer static collision volumes, and debug overlays.
- Keep collision data reusable from parsed model source so rendering and gameplay share the same asset flow.
- Add enemy stomp volumes, damage volumes, collectible pickup volumes, and simple trigger zones as reusable helpers.
- Track collision regressions with small deterministic tests where possible.

### 4. Animation

- Keep Mario on the default `AUTO` animated skinning path, which uses GPU joint-palette skinning when the asset fits renderer limits and keeps CPU skinning as fallback.
- Continue exercising static models, node animation, CPU skinned animation, and GPU skinned animation in the model viewer.
- Map platformer movement states to named animation clips through reusable animation controllers.
- Add cleaner blend/transition support where abrupt clip changes hurt readability.
- Keep per-instance animated render state reusable for crowds or repeated enemies.

### 5. N64 Visual Style

- Define a deliberate N64-inspired visual profile: low-poly meshes, compact textures, crisp silhouettes, simple lighting, restrained material complexity, and readable fog/backgrounds.
- Add asset and renderer knobs for nearest/linear filtering, texture scale, draw distance, fog color, ambient strength, and directional light strength.
- Keep normal-map support available, but do not let it become the default look for N64-style content.
- Add model viewer presets that make asset style problems obvious before they reach the game.

### 6. Model And Asset Pipeline

- Keep GLB/GLTF/OBJ as the supported runtime formats.
- Use `kengine-3d-importer` to identify unsupported source formats and give export guidance.
- Continue splitting or trimming large source assets into repo-safe runtime GLBs.
- Track model health in the viewer: part count, vertex count, materials, textures, animation clips, skins, and unsupported features.
- Add clear asset provenance notes for anything that is bundled.
- Avoid checking in ROMs, proprietary source dumps, or assets that we cannot redistribute.

### 6.5 Shared Math Foundation

- Keep `Vec2` and `Vec3` as the preferred public names for common vector math.
- Keep longer `Vector2` and `Vector3` names only as compatibility aliases unless a future API has a strong readability reason.
- Move repeated 3D math into `:kengine-math` only when it is useful to both desktop 3D and N64 host or gameplay code.
- Add matrix and rotation types incrementally as renderer work demands them: start with `Mat4` extraction or a new common matrix type only after the N64 3D probes need transforms outside `:kengine-3d`.
- Keep target-specific renderer structures separate when hardware constraints make reuse awkward; shared math should support both paths without forcing one renderer abstraction.

### 7. Gameplay Slice

- Keep the current Mario 3D slice playable: exploration, movement, coins, Goombas, Bowser encounter, energy, and HUD.
- Add more deliberate level goals: exploration coins, enemy rewards, checkpoint/start positions, and simple completion conditions.
- Improve enemy patrol and terrain following.
- Add better feedback for pickups, damage, enemy defeats, and boss interactions.
- Keep gameplay additions small enough that each one also validates an engine feature.

### 8. Tooling

- Keep improving `kengine-3d-model-viewer` as the main asset debugging tool.
- Add camera preset/save controls.
- Keep native file picking for GLB, GLTF, and OBJ.
- Keep asset health and preflight messages visible in the UI.
- Add model comparison workflows when we need to compare static, node-animated, CPU-skinned, and GPU-skinned paths.

### 9. Packaging And Cross-Platform Runtime

- Keep macOS native debug runs as the fastest iteration path.
- Keep the 3D stack native-first until the renderer and asset story are stable.
- Verify Linux and Windows SDL GPU shader artifact paths after Metal is solid.
- Keep shader generation backend-aware: Metal now, SPIR-V and DXIL when the cross-compilation workflow is wired.
- Keep the Switch and N64 hosts independent while preserving both targets in the unified compiler.

### 10. Kotlin/Native Nintendo 64 target

- Use the [fork workflow](../kengine-kotlin/README.md) and explicitly select `n64_mips32`.
- Preserve the O32 Kotlin archive, O32 support objects and O64 host boundary.
  Kotlin variadic formatting uses dedicated adapters. The host keeps libc calls.
- Check long-lived allocations with `gc=noop`, especially text, saves and level transitions.
- Compare a saved input trace, link map and boot behavior across compiler revisions.

## Milestones

### Milestone 1: Stable N64 Platformer Baseline

- Mario movement, camera-relative input, jump states, terrain collision, collectibles, Goombas, Bowser, and HUD remain working.
- The model viewer can load and inspect every bundled N64-style asset.
- Debug rendering can show player collision, enemy collision, terrain contacts, and camera targets.

### Milestone 2: Reusable 3D Gameplay Helpers

- Camera, controller calibration, shared math types, animation state playback, terrain actor movement, trigger volumes, collectibles, enemy stomp handling, and actor-to-node sync move behind reusable APIs where the demo has proven them.
- `games:mario-3d` keeps game-specific rules but stops owning generic engine glue.

### Milestone 3: Asset Pipeline Discipline

- Runtime-ready assets are documented, preflighted, and reproducible from source where source can be referenced.
- Oversized or non-redistributable source assets stay outside the repo.
- The viewer reports enough asset health to catch unsupported files before runtime.

### Milestone 4: Visual Profile

- N64-style render settings are explicit and easy to switch on.
- Texture filtering, fog/background, lighting, and material defaults produce a coherent low-poly look.
- Model viewer presets reveal whether an asset matches the style before it lands in the game.

### Milestone 5: Cross-Platform 3D Confidence

- The Mario 3D demo and model viewer build and run on the target native desktops.
- Shader artifacts are generated for the relevant SDL GPU backends.
- Rendering, input, audio, asset loading, and cleanup are stable enough for longer play sessions.

### Milestone 6 — Console reliability

Keep all game ROMs building with the same compiler used by Switch.
Record real hardware results separately from emulator boots and offline tests.
For measurements and follow-ups see the [N64 performance study](N64_PERFORMANCE.md).

## Build commands

Use JDK 17, the [console compiler distribution and local properties](../kengine-kotlin/README.md),
the matching LLVM tools, FFmpeg for sprite/audio conversion and a Docker daemon
that can run `linux/amd64` images. The default SDK volume is
`kengine-n64-toolchain`. A compatible cached image and SDK can run offline.
The `runN64` tasks use macOS `open -a ares`. Elsewhere load the built file
in a suitable emulator.

### Check setup and game registration

The host C tests cover argument packing, controller input, clock catch-up, PCM mixing,
display-list recording and room loading. They run without an emulator.

```sh
./gradlew -Pkengine.enableNintendo64=true \
  :kengine-n64:validateN64KotlinToolchain :kengine-n64:n64GameInfo
sh kengine-n64/test-runtime-stubs.sh
```

### North Gate II

```sh
./gradlew :games:north-gate-n64:jvmTest :games:north-gate-n64:bakeWorld
./gradlew -Pkengine.enableNintendo64=true :games:north-gate-n64:buildN64Z64
```

See [the walkthrough and replay](../games/north-gate-n64/README.md).
The ROM task runs the JVM baker automatically.

### Model lab and 3D platformer

```sh
./gradlew :games:n64-demo:preflightN64DemoAssets :games:mario-n64:jvmTest
./gradlew -Pkengine.enableNintendo64=true \
  :games:n64-demo:buildN64Z64 :games:mario-n64:buildN64Z64
```

For the GL sample edit the generator in `games/mario-n64/build.gradle.kts`.
Run `:games:mario-n64:generateMario64ModelAssets` through Gradle and review
the generated model metadata, collision tables and C mesh header together.

### Boxxle N64 ROM

```shell
./gradlew :games:boxxle-n64:buildN64Z64 -Pkengine.enableNintendo64=true
open -a ares games/boxxle-n64/build/n64/boxxle-n64.z64
```

The wrapper includes the tile sheet, `finish.wav` and `main.wav`. It leaves the title music out.

### Snake 64 ROM

```shell
./gradlew :games:snake-n64:runN64 -Pkengine.enableNintendo64=true
```

`games:snake-n64` is the first standalone N64 3D shape-snake game probe. It uses software-projected wireframe shapes through the portable 2D command buffer.

<img src="../games/snake-n64/screenshot.png" width="65%" />

Controls: Stick/D-pad Left/Right steer, Up/A climb, Down/B dive, C-Up/C-Down zoom, Z/L/R orbit the camera, and START resets.

[Watch the Snake 64 demo on YouTube](https://youtu.be/ylaNiM8IkDs)

## Module layout

| Path | Responsibility |
|---|---|
| [KengineN64GamePlugin](../buildSrc/src/main/kotlin/KengineN64GamePlugin.kt) | Per-game `buildN64Z64` and macOS `runN64` |
| [Backend Gradle tasks](../kengine-n64/build.gradle.kts) | Game discovery, converters, Kotlin archive, bridge and Docker staging |
| [Kotlin runtime](../kengine-n64/src/main/kotlin/KengineN64Runtime.kt) | Decode input, step the game and copy render/audio commands |
| [Storage](../kengine-n64/src/main/kotlin/KengineN64Storage.kt) | Kotlin adapter for the C host's volatile slots |
| [Host](../kengine-n64/src/main/c/main.c) | libdragon startup, display, controllers, audio, storage and rendering |
| [Mesh types](../kengine-n64/src/main/c/kengine_n64_world_mesh_types.h) | Generated geometry and material contract |
| [Support objects](../kengine-n64/src/main/c/stubs/) | O32 runtime, C++ and formatting adapters |

Find finished ROMs at `games/<module>/build/n64/<artifact>.z64`.
The Docker staging directory, generated factory and KLIBs are disposable
outputs under `kengine-n64/build/n64/games/<artifact>/`.
