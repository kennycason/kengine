# Kengine Architecture

## Overview

Kengine has a portable Kotlin layer, two desktop renderers and two experimental console hosts.
Choose the entry point based on where the game will run.

| Goal | Start here | Boundary |
|---|---|---|
| New project on Apple Silicon | [Kengine Setup](../kengine-setup/README.md) | A Kengine desktop app generates a separate Gradle root from First frame |
| Desktop 2D with sprites, scenes or UI | [Hello World](../games/helloworld/src/nativeMain/kotlin/HelloWorldLauncher.kt) | `Game`, SDL renderer, contexts and hooks |
| Portable 2D | [First frame](examples/first-frame/README.md), [Boxxle core](../games/boxxle-core/), [desktop launcher](../games/boxxle-desktop/src/nativeMain/kotlin/BoxxleLauncher.kt) | `PortableGame` in common Kotlin, separate host for input and presentation |
| Desktop 3D | [GPU demo](../games/kengine-3d-demos/src/nativeMain/kotlin/Kengine3dDemosLauncher.kt), [viewer](../kengine-3d-model-viewer/README.md) | `RenderBackend.SDL_GPU_3D`, `GpuContext`, GPU resources |
| N64 | [Boxxle wrapper](../games/boxxle-n64/build.gradle.kts), [3D sample](../games/mario-n64/), [build guide](NINTENDO_64.md) | Direct Kotlin/Native compilation, static archive, libdragon host |
| Switch | [Hextris wrapper](../games/hextris-switch/build.gradle.kts), [build guide](NINTENDO_SWITCH.md) | Direct Kotlin/Native compilation, static archive, libnx host |

## Portable frame contract

[PortableGame](../kengine-core/src/commonMain/kotlin/com/kengine/PortableGame.kt)
owns game state. The host attaches storage and reuses input and command buffers.
For a headless test, use the same ordering as the host.

```kotlin
val input = InputState()
val audio = AudioContext(16)
val render = RenderContext(512)
game.attachStorage(InMemoryPortableStorage())
try {
    input.reset()
    input.set(InputButton.RIGHT)
    game.update(input)
    audio.beginFrame()
    game.audio(audio)
    render.beginFrame(320, 240)
    game.draw(render)
    check(render.droppedCommandCount == 0 && audio.droppedCommandCount == 0)
    // Inspect values and text here, before the next beginFrame.
} finally {
    game.cleanup()
}
```

Advance state in `update`. Consume queued sounds in `audio`. Capture the
previous button mask or copy input if it must survive the tick. Hosts reset
the same input object. Use stable `RenderAssetId` and `AudioAssetId` values.
In-memory test storage does not simulate console capacity or persistence.

| Host | Default render / audio slots | Rendering |
|---|---:|---|
| [Desktop adapter](../kengine/src/nativeMain/kotlin/com/kengine/PortableGameAdapter.kt) | 256 / 32 | Portable SDL 2D. Supply an audio sink for sound |
| [Switch](../kengine-nintendo-switch/src/main/kotlin/KengineSwitchRuntime.kt) | 1,024 / 32 | Portable framebuffer 2D |
| [N64](../kengine-n64/src/main/kotlin/KengineN64Runtime.kt) | 512 / 16 | CPU 2D or libdragon GL world and meshes with 2D overlay |

For command changes, start with [RenderCommandBuffer](../kengine-core/src/commonMain/kotlin/com/kengine/render/RenderCommandBuffer.kt)
or [AudioCommandBuffer](../kengine-core/src/commonMain/kotlin/com/kengine/audio/AudioCommandBuffer.kt).
Render records are eight integers with text indexed separately. Audio records
are four integers. Test packing, invalid input and overflow, then check the
[SDL renderer](../kengine/src/nativeMain/kotlin/com/kengine/render/RenderContextSdlRenderer.kt),
[Switch C host](../kengine-nintendo-switch/src/main/c/main.c) and
[N64 C host](../kengine-n64/src/main/c/main.c). An accepted command in Kotlin
can still be ignored by a host. See [known differences](FRAMEWORK_REVIEW.md#3-strengthen-the-portable-game-loop).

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

### Sharing 3D gameplay

Keep the two presentation paths independent. The desktop GPU scene owns
materials, skeletons, passes and GPU resource lifetimes. A small N64 game API
can wrap the existing `drawWorld3D` and `drawMesh3D` calls in [RenderContext](../kengine-core/src/commonMain/kotlin/com/kengine/render/RenderContext.kt).
Start with one camera and a baked room, then submit visible mesh instances
and finish with a 2D HUD. Reuse buffers and report rejected draws. This is
a proposed boundary. The portable SDL adapter currently skips these 3D commands.

Use a small original room on both hosts to decide what belongs in common code.
Replay the same inputs through a slope, a landing and a doorway. Compare player
position, ground contact, active room and visible asset IDs at each tick.
Let each renderer map those IDs to its own assets. Document units, axes,
angle conventions and mesh scale at the adapter before sharing transforms.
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
