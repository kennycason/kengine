# Kengine Architecture

## Overview

Kengine has a portable Kotlin layer, two desktop renderers and two experimental console hosts.
Choose the entry point based on where the game will run.

| Goal | Start here | Boundary |
|---|---|---|
| New project on Apple Silicon, Debian amd64 or Windows x64 | [Kengine Setup](../kengine-setup/README.md) | Four starters on Linux and Windows and five on Mac generate a standalone Gradle build, native launcher and JVM tests |
| Desktop 2D with sprites, scenes or UI | [Hello World](../games/helloworld/src/nativeMain/kotlin/HelloWorldLauncher.kt) | `Game`, SDL renderer, contexts and hooks |
| Portable 2D | [First frame](examples/first-frame/README.md), [Boxxle core](../games/boxxle-core/), [desktop launcher](../games/boxxle-desktop/src/nativeMain/kotlin/BoxxleLauncher.kt) | `PortableGame` in common Kotlin, separate host for input and presentation |
| Desktop 3D | [GPU demo](../games/kengine-3d-demos/src/nativeMain/kotlin/Kengine3dDemosLauncher.kt), [viewer](../kengine-3d-model-viewer/README.md) | `RenderBackend.SDL_GPU_3D`, `GpuContext`, GPU resources |
| N64 | [Boxxle wrapper](../games/boxxle-n64/build.gradle.kts), [3D sample](../games/mario-n64/), [build guide](NINTENDO_64.md) | Direct Kotlin/Native compilation, static archive, libdragon host |
| Switch | [Hextris wrapper](../games/hextris-switch/build.gradle.kts), [build guide](NINTENDO_SWITCH.md) | Direct Kotlin/Native compilation, static archive, libnx host |

## Portable frame contract

[PortableGame](../kengine-core/src/commonMain/kotlin/com/kengine/PortableGame.kt)
owns game state. The host attaches storage and reuses input and command buffers.
For a headless test, [PortableFrameDriver](../kengine-core/src/commonMain/kotlin/com/kengine/PortableFrameDriver.kt)
attaches storage once and calls update, audio, the audio sink and draw in order.

```kotlin
val input = InputState()
val trace = InputTrace(120)
val driver = PortableFrameDriver(game)
try {
    input.set(InputButton.RIGHT)
    input.setLeftStick(500, 0)
    check(trace.record(input))
    input.reset()
    check(trace.record(input))
    for (tick in 0 until trace.size) {
        driver.step(trace, tick)
        check(driver.render.droppedCommandCount == 0)
        check(driver.audio.droppedCommandCount == 0)
        // Inspect values and text here, before the next step.
    }
} finally {
    game.cleanup()
}
```

Advance state in `update`. Consume queued sounds in `audio`. Hosts reset
the same input object. Use stable `RenderAssetId` and `AudioAssetId` values.
In-memory test storage does not simulate console capacity or persistence.

Keep one [`InputEdges`](../kengine-core/src/commonMain/kotlin/com/kengine/input/InputEdges.kt)
per player and call `edges.update(input)` first in every simulation tick,
including menus. `edges.justPressed(A)` and `edges.justReleased(A)` report
transitions. `edges.isHeld(A)` includes the first tick. A stick crossing
such as `edges.justTilted(UP, 650)` is independent of the digital Up bit.
Use `input.horizontalDirection(300)` for stick steering with digital fallback.
Thresholds are strict. Use `leftStickMagnitudeSquared` for a radial dead zone
and `leftStickMagnitude` for integer length when aiming.

For a menu, keep an [`InputRepeat`](../kengine-core/src/commonMain/kotlin/com/kengine/input/InputRepeat.kt)
per repeating control. `InputRepeat(delayTicks = 24, intervalTicks = 4)`
emits a held value at ticks 0, 24, 28 and so on. Pass the signed step to
`update` every tick. A changed step fires immediately. Pass zero or call
`reset()` when leaving the menu.

[`InputTrace`](../kengine-core/src/commonMain/kotlin/com/kengine/input/InputTrace.kt)
stores three integers per tick, the mask and two stick axes. A full trace returns
`false` from `record` and retains the original ticks. SDL and N64 both use
`-1000..1000`, with right and up positive. Switch currently supplies buttons.

For a fixed simulation rate, create one `FixedStepClock(60)` and call
`driver.advance(clock, elapsedNanos) { trace.read(nextTick++, it) }` for each
display interval. Supply one sample for every tick, including catch-up ticks.
The driver delivers audio for each update and draws once per interval.
After a stall the clock runs up to four ticks by default, counts the excess in
`droppedTicks` and retains the fractional tick. This scheduler is opt-in.
The [replay tests](../kengine-core/src/commonTest/kotlin/com/kengine/PortableFrameDriverTest.kt)
compare 30, 60, 120 and irregular display rates.

Each render and audio context owns a reusable
[`CommandBudget`](../kengine-core/src/commonMain/kotlin/com/kengine/CommandBudget.kt).
Use `render.budget.remaining` to leave slots for essential HUD elements.
`count`, `remaining` and `dropped` describe the current draw or audio tick.
`peak` is the largest number of slots used in any single sample and
`totalDropped` accumulates rejected commands for the lifetime of the buffer.
This includes unsupported render commands. For a full replay, check both
`driver.render.budget.totalDropped` and `driver.audio.budget.totalDropped`
after the last frame. This catches an overflow in an earlier catch-up tick
even when the last audio buffer is empty.

For a scripted game, subclass [`PortableReplay`](../kengine-core/src/commonMain/kotlin/com/kengine/PortableReplay.kt).
Drive `game.update` from the replay's `update`, call `fail()` on a missed
checkpoint, and optionally draw a label in `drawStatus`. The wrapper
forwards the game's audio, drawing and lifecycle. Its `failed` flag also
stays set after a dropped audio or render command, including the label.

| Host | Default render / audio slots | Rendering |
|---|---:|---|
| [Desktop adapter](../kengine/src/nativeMain/kotlin/com/kengine/PortableGameAdapter.kt) | 256 / 32 | Portable SDL 2D. Supply an audio sink for sound |
| [Switch](../kengine-nintendo-switch/src/main/kotlin/KengineSwitchRuntime.kt) | 1,024 / 32 | Portable framebuffer 2D |
| [N64](../kengine-n64/src/main/kotlin/KengineN64Runtime.kt) | 512 / 16 | CPU 2D or libdragon GL world and meshes with 2D overlay |

For command changes, start with [RenderCommandBuffer](../kengine-core/src/commonMain/kotlin/com/kengine/render/RenderCommandBuffer.kt)
or [AudioCommandBuffer](../kengine-core/src/commonMain/kotlin/com/kengine/audio/AudioCommandBuffer.kt).
Render records are eight integers with text indexed separately. Text scale
uses `FIELD_WIDTH`. Audio records are four integers. Test packing, invalid
input and overflow, then check the
[SDL renderer](../kengine/src/nativeMain/kotlin/com/kengine/render/RenderContextSdlRenderer.kt),
[Switch C host](../kengine-nintendo-switch/src/main/c/main.c) and
[N64 C host](../kengine-n64/src/main/c/main.c). An accepted command in Kotlin
can still be ignored by a host. See [known differences](FRAMEWORK_REVIEW.md#3-strengthen-the-portable-game-loop).

### Reproducible worlds

Use separate streams for title suggestions and level generation. The
[`HexSeedCode`](../kengine-core/src/commonMain/kotlin/com/kengine/random/HexSeedCode.kt)
class in `com.kengine.random` supports fixed widths of one to eight digits.
Keep one instance for the menu. `codes.suggest(sessionRandom, previous)` consumes one roll and
advances a repeated suggestion by one. `step` wraps the entire code and
`stepDigit` edits one digit, counting from the left, without carrying.
Use `parse` and `format` in tools and `drawHex` in the frame loop.
Eight-digit codes use all 32 bits, so a valid code can be a negative `Int`.

```kotlin
val codes = HexSeedCode(6)
val world = XorShift32()
val seed = codes.parse("000000")
world.reset(seed + 1) // Map every six-digit code to a nonzero state.
val room = world.nextInt(12)
val checkpoint = world.state
val exit = world.nextInt(4)
world.reset(checkpoint)
check(world.nextInt(4) == exit)
```

[`XorShift32`](../kengine-core/src/commonMain/kotlin/com/kengine/random/XorShift32.kt)
uses the same 32-bit operations on every target. `nextInt(bound)` consumes
one draw even when the bound is one. It uses the high 31 bits modulo the
bound, which can introduce bias. Keep the code-to-state mapping, retry
rules and order of draws stable to preserve existing levels. Give effects
and unrelated systems their own streams.

### Drawing a portable HUD

The [HUD helpers](../kengine-core/src/commonMain/kotlin/com/kengine/render/HudText.kt)
in `com.kengine.render` use the built-in bitmap font at scale 1 by default.
`drawCenteredText` and `drawRightAlignedText` each submit a single label.
They use `textWidth` to measure a single line of ASCII. The default six-pixel
cell includes spaces, matching N64. For SDL or Switch spacing, pass
`spaceWidth = 4` to both measurement and drawing.

```kotlin
render.drawDecimalRight(score, right = 74, y = 8, color = white)
render.drawHex(seed, 8, 20, white, digitCount = 6, advance = 7)
val x = (render.width - elapsedTimeWidth(ticks)) / 2
render.drawElapsedTime(ticks, x, 8, white, accentColor = gold)
```

Numbers reuse glyph strings and cost one text command per glyph. The timer
uses 60 ticks per second by default. Pass the same scale and tick rate to
both functions. It truncates to hundredths and grows from `59:59.98` to
`1:00:00.00` at the first hour. Budget eight slots before an hour, then one
more for the separator and one per hour digit. For small effects,
[`drawStar` and `drawSpark`](../kengine-core/src/commonMain/kotlin/com/kengine/render/Sparks.kt)
use three and two ordinary shape commands respectively.

### Sequencing music and effects

The helpers in `com.kengine.audio` write ordinary audio commands. Construct
them once and reuse them across ticks. Keep each song's notes, instrument
IDs and mix levels in the game.

- Give each song a distinct [`StepPattern`](../kengine-core/src/commonMain/kotlin/com/kengine/audio/StepSequencer.kt).
  Call `sequencer.tick(pattern)` in `audio` before reading `bar`, `step` and
  `tickInBar`. Trigger notes only when `onStep` is true. A pattern change
  starts at the first step, even if both songs use the same tempo.
  Call `reset()` when leaving the score to restart it on return.
- Call [`MusicLoop.sustain`](../kengine-core/src/commonMain/kotlin/com/kengine/audio/MusicLoop.kt)
  every tick with the desired asset and volume. It sends changes only,
  fades the old loop before replacing it and retries rejected commands
  on the next request. Use one owner for the music channel, including stops.
- For competing effects, call [`SoundCueSlot.beginTick`](../kengine-core/src/commonMain/kotlin/com/kengine/audio/SoundCue.kt)
  in `update`, offer reusable `SoundCue` instances as events happen, then
  call `slot.play(audio)` once in `audio`. Higher priority wins. The last
  eligible cue wins a tie. A shared cooldown starts when the slot accepts
  a cue, even if another effect replaces it. Call `reset()` on a fresh run.

### Desktop 3D lifetime

Create the game context with `renderBackend = RenderBackend.SDL_GPU_3D`. Inside
it use `useContext(GpuContext.create(sdl), cleanup = true)`. Track owned
resources in `GpuResourceScope3D`, keep borrowed caches alive for all users
and clean up the scope in `finally` before the GPU context exits. Update the
camera, transforms and animation, call `scene.prepareForDraw()` before the
render pass, then submit with `gpu.render(enableDepth = true) { frame -> … }`.
Keep `GpuFrame` inside the callback. Use `kengine-3d-ui` for GPU windows.
The [3D plan](KENGINE_3D_PLAN.md#current-implementation) describes loaders
and skinning. N64 instead consumes offline-baked geometry through commands.

For a small example see the [Desktop 3D starter](../kengine-setup/templates/stars/Desktop3D.kt).
It shares [gameplay](../kengine-setup/templates/stars/FirstFrame.kt) with
[Desktop 2D](../kengine-setup/templates/stars/Desktop2D.kt) and
[Switch](../kengine-setup/templates/stars/SwitchGame.kt). Each renderer owns
its resources. Only Desktop 3D adds the GPU module to the generated build.

### Sharing 3D gameplay

The desktop GPU scene owns materials, skeletons, passes and GPU resources.
The [room template](../kengine-setup/templates/room/FirstFrame.kt) shares movement,
collision and pickup state. It draws an overhead map through portable SDL 2D.
The N64 GL host gets a clear, one world with a camera, mesh instances and a 2D
HUD. The room uses +Y for height, +Z for south, 1024 angle units per turn and
1000 for unit scale. See the [baker](../kengine-setup/templates/room/BakeRoom.kt)
and [round-trip test](../kengine-setup/templates/room/FirstFrameTest.kt).

[CharacterMotor3D](../kengine-core/src/commonMain/kotlin/com/kengine/three/CharacterMotor3D.kt)
sweeps a square footprint against vertical walls and finite boxes.
[North Gate II](../games/north-gate-n64/) uses the same boxes for
collision, camera cutaways and mesh baking. A height field drives the
walkable slope and the vertices of the terrain grid.
A moving platform supplies its displacement to all riders on the same tick.
[PortableThirdPersonCamera](../kengine-core/src/commonMain/kotlin/com/kengine/three/PortableThirdPersonCamera.kt)
rotates movement into world space, follows a target and checks sight lines
with integer math. The game chooses turn limits, ground tracking and which
meshes to hide. Columns keep their bases and the lift keeps its rim.
Visibility never changes collision.

[CharacterAnimation3D](../kengine-core/src/commonMain/kotlin/com/kengine/three/CharacterAnimation3D.kt)
reads the motor after each simulation tick. It derives facing and stride
from actual travel relative to the platform. The game maps these values
and the current motion to art. The room's map and 3D view sample the same
pose. Extra draws never advance the animation.

Use `N64World.room` for streamed opaque scenery and `N64World.mesh` for
resident procedural props. The [JVM GLB importer](NINTENDO_64.md#importing-textured-glb-models-and-animations)
bakes textured models and named animations into the same resident table.
Share a `MeshClip3D` definition between the baker and gameplay code. The [host](../kengine-n64/src/main/c/kengine_n64_rooms.h)
reuses one room buffer and submits its color batches directly. The baker
sizes the resident table for up to 64 shared meshes. See [packing and lifetime](NINTENDO_64.md#streaming-rooms-and-keeping-shared-meshes).

Check [`render.supportsWorld3D`](../kengine-core/src/commonMain/kotlin/com/kengine/render/RenderContext.kt)
inside `draw`. The N64 host enables it for GL builds with a mesh header.
Portable SDL, Switch and a default headless driver disable it. Rejected world
and mesh commands increment `unsupportedCommandCount`, a subset of
`droppedCommandCount`, without consuming buffer space. Both reset each frame.
The two-argument `beginFrame` accepts all command types for existing recorders.
This flag describes the command family. It cannot validate individual mesh IDs.

Promote collision queries and asset metadata when both games need the same
behavior. Keep camera policy, movement rules and inventory in each game.

## Desktop GameRunner loop

```
GameRunner(frameRate = 60) { MyGame() }
    └── GameLoop.start()
            ├── pollEvents()        → SDLEventContext dispatches to input contexts
            ├── game.update()       → Game logic, physics, state changes
            ├── game.draw()         → Rendering via SDL3
            └── frame pacing        → Delta time, sleep to hit target FPS
```

### Game Interface

The desktop `GameRunner` accepts this interface.

```kotlin
interface Game {
    fun update()   // Called each frame for logic
    fun draw()     // Called each frame for rendering
    fun cleanup()  // Called on shutdown
}
```

## Context System

The engine is organized as a set of **Context** objects, each managing one subsystem. Contexts are created during `GameContext.create()` and accessed via hook-style functions.

### Context Hierarchy

```
GameContext (singleton, owns all subsystems)
├── SDLContext           → Window, renderer, screen management
├── SDLEventContext      → Raw SDL event polling and dispatch
├── ClockContext         → Delta time, frame timing, intervals
├── KeyboardContext      → Key state tracking
├── MouseContext         → Mouse position, buttons, scroll
├── ControllerContext    → Gamepad/joystick support (Xbox, PS, Switch, etc.)
├── SpriteContext        → Sprite loading and rendering
├── TextureContext       → Texture management and caching
├── FontContext          → TTF font loading and text rendering
├── GeometryContext      → Primitive drawing (lines, rects, circles)
├── ViewContext          → Flex-based UI layout system
├── EventContext         → Application-level event bus
├── ActionContext        → Scheduled actions (timers, intervals, tweens)
├── LoggerContext        → Configurable logging
└── (optional modules)
    ├── SoundContext     → Audio playback (kengine-sound)
    ├── PhysicsContext   → Chipmunk 2D physics (kengine-physics)
    └── NetworkContext   → TCP/UDP networking (kengine-network)
```

### Accessing Contexts

`createGameContext` owns teardown. The loop borrows the context and
`GameRunner` calls the game's cleanup in `finally`. Register optional contexts
once with `registerContext`. Ordinary `useXxxContext` calls borrow by default.

```kotlin
// During resource initialization
useGameContext {
    useSpriteContext {
        addSpriteFromFilePath("player", "assets/player.png")
    }
}

// Direct access (for one-off reads)
val clock = getClockContext()
val dt = clock.deltaTimeSec
```

## Hooks System (kengine-reactive)

React-inspired hooks for managing state in a functional style:

| Hook | Purpose |
|------|---------|
| `useState(initial)` | Reactive state variable with get/set |
| `useEffect(deps) { ... }` | Side effects that run when dependencies change |
| `useContext<T> { ... }` | Scoped context access with optional cleanup |
| `useMemo(deps) { ... }` | Memoized computation |
| `useReducer(reducer, initial)` | State machine / complex state transitions |

## SDL3 Integration

SDL3 is integrated via Kotlin/Native **cinterop** — C header bindings generated at compile time.

### Interop Definitions

Located in `kengine/src/nativeInterop/cinterop/`:
- `sdl3.def` → Core SDL3 (windowing, events, rendering)
- `sdl3_image.def` → Image loading (PNG, JPG, WebP)
- `sdl3_ttf.def` → TrueType font rendering
- `sdl3_mixer.def` → Audio mixing (in kengine-sound)
- `sdl3_net.def` → Networking (in kengine-network)

### SDL3 Source Build

SDL3 libraries are built from source via git submodules:
```
sdl3/
├── SDL/            → Core SDL3
├── SDL_image/      → Image codec support
├── SDL_mixer/      → Audio mixer
├── SDL_net/        → Network sockets
├── SDL_ttf/        → Font rendering
└── build_sdl.sh    → Cross-platform build script
```

## Build System

### Gradle Plugins (buildSrc/)

| Plugin | Purpose |
|--------|---------|
| `PlatformConfig` | Detects OS/arch, provides compiler/linker flags |
| `KengineAssetPlugin` | Copies game assets to build output |
| `SdlDylibPlugin` | Manages SDL3 shared library copying |
| `KengineNativePlugin` | Common native compilation setup |

### Platform Detection

The build auto-detects the host platform and selects the appropriate Kotlin/Native target:
- macOS arm64 → `macosArm64()`
- Linux arm64 → `linuxArm64()`
- Linux x64 → `linuxX64()`
- Windows → `mingwX64()`

Kotlin 2.5 no longer supports Intel macOS targets.

## Module Dependency Graph

```
portable game logic → kengine-core → kengine-math
desktop launcher → kengine → kengine-core + kengine-reactive
desktop add-ons → kengine-sound / kengine-physics / kengine-network
desktop GPU apps → kengine-3d-ui (optional) → kengine-3d → kengine
console build → game sources + core/math + host bridge → native archive
native archive + C host + assets → .z64 (N64) or .nro (Switch)

kengine-test provides test utilities. Playdate remains experimental and opt-in.
```

## Key Design Decisions

1. **Composition over inheritance**: No deep class hierarchies. Game objects compose behaviors via hooks and contexts
2. **Native-first**: Primary target is Kotlin/Native with direct C interop to SDL3. JVM/JS targets exist for non-SDL code sharing
3. **Functional patterns**: useState/useEffect bring React-like ergonomics to game development
4. **Context as DI**: Instead of a DI framework, the context stack provides scoped access to engine services
5. **Modular architecture**: Optional features (sound, physics, network) are separate modules with their own SDL3 bindings

## Package Organization (kengine core)

```
com.kengine/
├── action/        Scheduled actions (timers, intervals, move tweens)
├── entity/        Base Entity class for game objects
├── event/         Event bus for decoupled communication
├── font/          TTF font loading and text rendering
├── geometry/      Primitive drawing (lines, rects, circles, polygons)
├── graphics/      Sprites, textures, animation, sprite batching, color
├── input/         Keyboard, mouse, and controller (with per-device mappings)
├── log/           Logger with configurable levels and stream builder
├── map/tiled/     Tiled map loader (TMJ/TMX format)
├── particle/      Particle effects (smoke, rainbow, waveform, sacred geometry)
├── sdl/           Low-level SDL3 wrapper (context, events, colors)
├── time/          Clock, delta time, useInterval, useTimer
└── ui/            Flex-based layout (View, Button, Slider, Knob, TextView, SpriteView)
```

Shared math primitives live in `kengine-math`, including `Vec2`, `Vec3`, `Rect`, `IntVec2`, `IntRect`, rectangular grid helpers, and numeric extensions. `kengine-core` exposes that module as an API dependency so engine and game modules can use the same lightweight types.
