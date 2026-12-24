# Kengine

Kotlin Native Game Engine (`KNGN`?)

Kengine is a Kotlin game framework with SDL3 desktop rendering, portable game logic and experimental Nintendo Switch and Nintendo 64 backends.

**[Get Kengine Setup for Apple Silicon, Debian amd64 or Windows x64](kengine-setup/README.md#download-and-install)** ·
[Setup releases](https://github.com/kennycason/kengine/releases?q=kengine-setup-v)

The app includes the starter files and matching engine sources. You can create a game without cloning this repository.
From a source checkout, run `./gradlew :kengine-setup:run`.
Choose **Portable 2D**, **N64 3D**, **Switch**, **Desktop 2D** or **Desktop 3D** (Mac only).
Every starter creates a standalone game with a native launcher for your host and JVM tests.
Try the streamed N64 courtyards, build a Switch homebrew NRO or explore the desktop Metal renderer.

<p align="center">
  <img src="kengine-setup/screenshots/project_setup_01.png" width="48%" alt="Kengine Setup showing the new project form with Nintendo 64 support enabled" />
  <img src="kengine-setup/screenshots/project_setup_02.png" width="48%" alt="Project created screen with commands to run the Mac game and build the N64 ROM" />
</p>

Explore the [playable template](docs/examples/first-frame/README.md), [architecture](docs/ARCHITECTURE.md), [framework review](docs/FRAMEWORK_REVIEW.md) and [N64 performance study](docs/N64_PERFORMANCE.md).

The project is still in early dev mode, contributors welcome. 

This has also been an experiment with ChatGPT + Claude to help with coding + design mixed with some other hobby projects.

# Table of Contents

- [Kengine](#kengine)
  - [Introduction](#introduction)
  - [Example Games](#example-games)
    - [Hello, World](#hello-world)
    - [Boxxle](#boxxle)
    - [Snake 64](#snake-64)
    - [Hextris](#hextris)
    - [Osc3x Synth](#osc3x-synth)
  - [Documentation](#documentation)
    - [Graphics](#graphics)
      - [Textures](#textures)
      - [Sprites](#sprites)
      - [Animated Sprites](#animated-sprites)
      - [Geometry](#geometry)
    - [Time](#time)
    - [Input](#input)
      - [Mouse Input](#mouse-input)
      - [Keyboard Input](#keyboard-input)
      - [Controller Input](#controller-input)
    - [Entities](#entities)
    - [Event Handling](#event-handling)
- [Tiled Map](#tiled-map)
- [Actions & Tweens](#actions--tweens)
  - [Easing Functions](#easing-functions)
  - [Tweens](#tweens)
  - [Move with Easing](#move-with-easing)
  - [Sequences](#sequences)
- [Scene Management](#scene-management)
- [Functional Hooks](#functional-hooks)
  - [useState](#usestate)
  - [useContext](#usecontext)
  - [useEffect](#useeffect)
  - [useMemo](#usememo)
  - [useReducer](#usereducer)
  - [Logging](#logging)
  - [Math Utilities](#math-utilities)
- [3D / SDL GPU](#3d--sdl-gpu)
- [Nintendo 64 plan](docs/NINTENDO_64.md)
- [Unit Testing](kengine-test/)
- [Dev](#dev)
  - [Project structure](#project-structure)
  - [Project structure for a Kengine game](#project-structure-for-a-kengine-game)
  - [Installation](#installation)
  - [Using GitHub Packages](#using-github-packages)
- [Roadmap](#roadmap)


## Introduction

A Simple Example

```kotlin
fun main() {
    useContext(
        GameContext.create(
            title = "Bouncing Ball Game",
            width = 800,
            height = 600
        )
    ) {
        GameRunner(frameRate = 60) {
            BouncingBallGame()
        }
    }
}

class BouncingBallGame : Game {
    private val ball = BallSpriteEntity()

    override fun update() {
        ball.update()
    }

    override fun draw() {
        useSDLContext {
            fillScreen(0u, 0u, 0u) // or fillScreen(Color.black)
            ball.draw()
            flipScreen()
        }
    }

    override fun cleanup() {
        ball.cleanup()
    }
}

class BallSpriteEntity : SpriteEntity(
    sprite = Sprite.fromFilePath("assets/sprites/ball.bmp"),
    p = Vec2(400.0, 300.0),  // initial position
    v = Vec2(30.0, 30.0) // initial velocity (pixels/sec)
), Logging {
    private var bounceCounter = 0

    override fun update() {
        val clock = getContext<ClockContext>()

        // update position
        p += v * clock.deltaTimeSec

        // handle screen boundaries
        useSDLContext {
            if (p.x < 0 || p.x + width > screenWidth) {
                direction.x *= -1
                bounceCounter++
            }
            if (p.y < 0 || p.y + height > screenHeight) {
                direction.y *= -1
                bounceCounter++
            }
        }

        useKeyboardContext {
            if (keyboard.isRPressed()) {
                logger.info { "Reset ball" }
                p.set(400.0, 300.0)
                p.set(30.0, 30.0)
            }
        }

        logger.info { "Wall bounces: $bounceCounter" }
    }
}
```


## Example Games

### [Hello, World](helloworld/)

A sample game app to help get started.

### [Boxxle](games/boxxle-core/)

A portable Sokoban-style game split across desktop and Nintendo 64 targets.

Controls:
- **D-Pad / WASD / Arrows:** Movement
- **B / Start / Return:** Reset level
- **L / R:** Previous / next level

There are 41 levels total.

<img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/games/boxxle-desktop/screenshot.png" width="50%" />

```kotlin
import boxxle.BoxxleAssets
import boxxle.BoxxleGame
import com.kengine.PortableGameRunner
import com.kengine.sound.PortableAudioSdlRenderer

fun main() {
    createGameContext(
        title = "Kengine - Boxxle Desktop",
        width = 640,
        height = 480
    ) {
        PortableGameRunner(
            frameRate = 60,
            audioSink = PortableAudioSdlRenderer(BoxxleAssets)
        ) {
            BoxxleGame()
        }
    }
}
```

<img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/games/boxxle-n64/screenshot.png" width="50%" />

The Nintendo 64 ROM target lives in [`games/boxxle-n64/`](games/boxxle-n64/) and runs the shared [`boxxle-core`](games/boxxle-core/) game logic and assets.

### [North Gate II](games/north-gate-n64/)

Jump onto a bridge, walk underneath it and ride a lift through two streamed
N64 rooms. The [example](games/north-gate-n64/README.md) includes a Mac
collision map, a replay ROM and a [GLB baker](docs/NINTENDO_64.md#importing-textured-glb-models-and-animations)
that turns a textured butterfly rig into eight poses for the console.

```shell
./gradlew :games:north-gate-n64:runN64 -Pkengine.enableNintendo64=true
```

### [Snake 64](games/snake-n64/)

A Nintendo 64 wireframe 3D shape-snake demo built on Kengine's portable command-buffer runtime.

<img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/games/snake-n64/screenshot.png" width="50%" />

```shell
./gradlew :games:snake-n64:runN64 -Pkengine.enableNintendo64=true
```

[Watch the Snake 64 demo on YouTube](https://youtu.be/ylaNiM8IkDs)

### [Hextris](games/hextris-core/)

Hextris is split into shared core logic plus desktop and Nintendo Switch targets. The Switch demo target lives in [`games/hextris-switch/`](games/hextris-switch/), with a demo video on [YouTube](https://youtu.be/f7y5omH15mU).

### [Osc3x Synth](games/osc3x-synth/) + [V2](games/osc3x-synth-v2/)



Explore sound synthesis with a3x Oscillator and a variety of visual effects. This also showcases the `UI` library and state handling via `useState`.

<img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/games/osc3x-synth/screenshot.png" width="48%"/><img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/games/osc3x-synth-v2/screenshot.png" width="48%"/>

[Video of Synth on IG](https://www.instagram.com/p/DEnebatzN3V/?igsh=MTZ0ZTJ1ZDE4ejVuag==)


## Documentation

### Graphics

#### Textures

`Textures` are central to rendering 2D graphics in Kengine. They are managed using the `TextureManager`, which caches textures for efficient reuse.

Example: Loading and Using a Texture

```kotlin
useTextureContext {
    addTexture("ball", "assets/sprites/ball.bmp")
    val ballTexture = getTexture("ball")
}
```

#### Sprites

Sprites represent drawable objects on the screen. They can be created from textures or sprite sheets and drawn with transformations like scaling and
rotation.

Example: Drawing a Sprite

```kotlin
val sprite = Sprite.fromFilePath("assets/sprites/ball.bmp")
sprite.draw(x = 100.0, y = 200.0)
```

#### Animated Sprites

Animated sprites cycle through a sequence of images (frames) to create animations. The AnimatedSprite class makes this process straightforward.

Example:

```kotlin
val animatedSprite = AnimatedSprite(
    sprites = listOf(
        Sprite.fromFilePath("samus01.bmp"),
        Sprite.fromFilePath("samus02.bmp"),
        Sprite.fromFilePath("samus03.bmp")
    ),
    frameRate = 10
)

animatedSprite.draw(Vec2(100.0, 200.0))
```

Another example loading from a `SpriteSheet`.

```kotlin
val spriteSheet = SpriteSheet.fromFilePath("assets/sprites/metroid.bmp", tileWidth = 32, tileHeight = 32)
private val animatedMetroid = AnimatedSprite.fromSpriteSheet(spriteSheet, frameDurationMs = 200L)
```

#### Geometry

Kengine provides simple geometry drawing utilities such as circles, rectangles, and lines, through the `GeometryContext`.

Example:

```kotlin
useGeometryContext {
    drawRectangle(50, 50, 100, 200, 0xFFu, 0x00u, 0x00u, 0xFFu)
    drawCircle(200, 200, 50, 0x00u, 0xFFu, 0x00u, 0xFFu)
    drawLine(0, 0, 300, 300, 0x00u, 0x00u, 0xFFu, 0xFFu)
}
```

### Time

The `ClockContext` handles game time, providing delta times for updates and total elapsed time since the game started.

Example: Using the `ClockContext`

```kotlin
useClockContext {
    logger.info { "Total Time: $totalTimeSec seconds" }
    logger.info { "Delta Time: $deltaTimeSec seconds" }
}
```

### Input

#### Mouse Input

The `MouseContext` provides utilities to handle mouse input events, including button presses, cursor position, and timing.

Example: Handling Mouse Input

```kotlin
useMouseContext {
    if (mouse.isLeftPressed() || mouse.isRightPressed()) {
        p.x = mouse.getCursor().x - width / 2
        p.y = mouse.getCursor().y - height / 2
    }
}
```

Mouse Functions

| Function                         | Description                                                      |
|----------------------------------|------------------------------------------------------------------|
| `mouse.isLeftPressed()`          | Returns `true` if the **left mouse button** is pressed.          |
| `mouse.isRightPressed()`         | Returns `true` if the **right mouse button** is pressed.         |
| `mouse.isMiddlePressed()`        | Returns `true` if the **middle mouse button** is pressed.        |
| `mouse.getCursor()`              | Returns the current cursor position as `Vec2(x, y)`.             |
| `mouse.timeSinceLeftPressed()`   | Returns time (ms) since the **left mouse button** was pressed.   |
| `mouse.timeSinceRightPressed()`  | Returns time (ms) since the **right mouse button** was pressed.  |
| `mouse.timeSinceMiddlePressed()` | Returns time (ms) since the **middle mouse button** was pressed. |

#### Keyboard Input

The KeyboardContext provides utilities for handling keyboard input, including key presses and timings.

Example: Handling Keyboard Input

```kotlin
useKeyboardContext {
    if (keyboard.isWPressed()) {
        logger.info { "Moving up!" }
    }

    if (keyboard.isReturnPressed()) {
        logger.info { "Return key pressed!" }
    }
}
```

Keyboard Functions

| Function                            | Description                                                   |
|-------------------------------------|---------------------------------------------------------------|
| `keyboard.isAPressed()`             | Returns `true` if the **A key** is pressed.                   |
| `keyboard.isSpacePressed()`         | Returns `true` if the **Space key** is pressed.               |
| `keyboard.isReturnPressed()`        | Returns `true` if the **Return/Enter key** is pressed.        |
| `keyboard.isEscapePressed()`        | Returns `true` if the **Escape key** is pressed.              |
| `keyboard.isLeftPressed()`          | Returns `true` if the **Left Arrow key** is pressed.          |
| `keyboard.isRightPressed()`         | Returns `true` if the **Right Arrow key** is pressed.         |
| `keyboard.timeSinceAPressed()`      | Returns time (ms) since the **A key** was pressed.            |
| `keyboard.timeSinceSpacePressed()`  | Returns time (ms) since the **Space key** was pressed.        |
| `keyboard.timeSinceReturnPressed()` | Returns time (ms) since the **Return/Enter key** was pressed. |

#### Controller Input

The ControllerContext handles input from game controllers, supporting PlayStation, Xbox, Nintendo Switch, and generic gamepads.

Example: Handling Controller Input

```kotlin
useControllerContext {
    if (controller.isButtonPressed(Buttons.A)) {
        logger.info { "Jump button pressed!" }
    }

    val axisValue = controller.getAxisValue(0) // Read the left stick horizontal axis
    logger.info { "Axis value: $axisValue" }
}
```

For games that want calibrated analog axes without building a full input binding layer, `CalibratedControllerAxes` samples the current controller, applies neutral calibration, and shapes values through configurable deadzones. `digitalAxis` and `snapAxis` are small helpers for combining keyboard buttons with analog stick input.

Supported Controllers

- PlayStation 4 (DualShock 4)
- PlayStation 5 (DualSense)
- Xbox One
- Xbox Series X/S
- Nintendo Switch Pro Controller
- Logitech
- Ouya
- Steam Controller (needs more testing)
- Generic Gamepads (fallback mapping)

Controller Functions

| Function                                               | Description                                                |
|--------------------------------------------------------|------------------------------------------------------------|
| `controller.isButtonPressed(Buttons.A)`                | Returns `true` if the **A button** is pressed.             |
| `controller.isButtonPressed(Buttons.B)`                | Returns `true` if the **B button** is pressed.             |
| `controller.isButtonPressed(Buttons.START)`            | Returns `true` if the **Start/Options button** is pressed. |
| `controller.isButtonPressed(Buttons.DPAD_UP)`          | Returns `true` if the **D-Pad Up** is pressed.             |
| `controller.getAxisValue(0)`                           | Gets the value of the **Left Stick X-Axis** (-1.0 to 1.0). |
| `controller.getAxisValue(1)`                           | Gets the value of the **Left Stick Y-Axis** (-1.0 to 1.0). |
| `controller.isHatDirectionPressed(0, HatDirection.UP)` | Returns `true` if the **D-Pad Up** direction is pressed.   |

Controller Buttons Overview

Controller Button Mapping Table:

| Button                     | Code Example                                         | PlayStation 5                        | Xbox Series X                      |
|----------------------------|------------------------------------------------------|--------------------------------------|------------------------------------|
| **Buttons.A**              | `controller.isButtonPressed(Buttons.A)`              | X                                    | A                                  |
| **Buttons.B**              | `controller.isButtonPressed(Buttons.B)`              | Circle (O)                           | B                                  |
| **Buttons.X**              | `controller.isButtonPressed(Buttons.X)`              | Square (□)                           | X                                  |
| **Buttons.Y**              | `controller.isButtonPressed(Buttons.Y)`              | Triangle (△)                         | Y                                  |
| **Buttons.L1**             | `controller.isButtonPressed(Buttons.L1)`             | L1                                   | LB (Left Bumper)                   |
| **Buttons.R1**             | `controller.isButtonPressed(Buttons.R1)`             | R1                                   | RB (Right Bumper)                  |
| **Buttons.L2**             | `controller.getAxisValue(4)`                         | L2 Trigger Axis                      | LT (Left Trigger)                  |
| **Buttons.R2**             | `controller.getAxisValue(5)`                         | R2 Trigger Axis                      | RT (Right Trigger)                 |
| **Buttons.L3**             | `controller.isButtonPressed(Buttons.L3)`             | L3 (Left Stick Button)               | LS (Left Stick Button)             |
| **Buttons.R3**             | `controller.isButtonPressed(Buttons.R3)`             | R3 (Right Stick Button)              | RS (Right Stick Button)            |
| **Buttons.START**          | `controller.isButtonPressed(Buttons.START)`          | Options                              | Menu (Start)                       |
| **Buttons.SELECT**         | `controller.isButtonPressed(Buttons.SELECT)`         | Create (Share)                       | View (Back)                        |
| **Buttons.DPAD_UP**        | `controller.isButtonPressed(Buttons.DPAD_UP)`        | D-Pad Up                             | D-Pad Up                           |
| **Buttons.DPAD_DOWN**      | `controller.isButtonPressed(Buttons.DPAD_DOWN)`      | D-Pad Down                           | D-Pad Down                         |

Controller Axes Overview

| Axis Name                 | Code Example                              | PlayStation 5                        | Xbox Series X                      |
|---------------------------|-------------------------------------------|--------------------------------------|------------------------------------|
| **Left Stick X**          | `controller.getAxisValue(0)`              | Left Stick Horizontal Axis           | Left Stick Horizontal Axis         |
| **Left Stick Y**          | `controller.getAxisValue(1)`              | Left Stick Vertical Axis             | Left Stick Vertical Axis           |
| **Right Stick X**         | `controller.getAxisValue(2)`              | Right Stick Horizontal Axis          | Right Stick Horizontal Axis        |
| **Right Stick Y**         | `controller.getAxisValue(3)`              | Right Stick Vertical Axis            | Right Stick Vertical Axis          |
| **Left Trigger Axis**     | `controller.getAxisValue(4)`              | L2 Trigger Axis                      | LT Trigger Axis                    |
| **Right Trigger Axis**    | `controller.getAxisValue(5)`              | R2 Trigger Axis                      | RT Trigger Axis                    |

Controller Modes

Kengine supports two controller input modes that can be configured via environment variable:

**JOYSTICK Mode (Default)**
- Uses custom per-controller mappings (SNES, PS4/PS5, Xbox, Nintendo Switch, etc.)
- Maximum compatibility with all controller types
- D-pad may use HAT events on some controllers
- Games work with existing controller mappings without changes

**GAMEPAD Mode**
- Uses SDL3's standardized gamepad layer
- Automatic button/axis normalization across all controllers
- Fixes duplicate controller detection on macOS
- Single unified mapping for all hardware
- Recommended for new games

Set the mode using the `KENGINE_CONTROLLER_MODE` environment variable:

```bash
# Default: JOYSTICK mode (custom mappings)
./myGame.kexe

# GAMEPAD mode (SDL3 standardized)
export KENGINE_CONTROLLER_MODE=gamepad
./myGame.kexe

# Or inline:
KENGINE_CONTROLLER_MODE=gamepad ./gradlew :games:hextris-desktop:runDebugExecutableMacosArm64
```

**Note**: GAMEPAD mode is recommended on macOS to avoid duplicate controller detection issues with certain controllers (e.g., Nintendo SNES controllers).


### Entities

Entities represent objects in the game world, from players to obstacles. The Entity class provides a base for managing position, velocity, and
actions.

Example: Creating a Custom Entity

```kotlin
class MyEntity : Entity(width = 32, height = 32) {

    override fun update() {
        p.x += 1.0
    }

    override fun draw() {
        // custom drawing logic
    }

    override fun cleanup() {
        // cleanup resources
    }
}
```

### Event Handling

The `EventContext` enables decoupled communication between components using events.

Example: Publishing and Subscribing to Events

```kotlin
useEventContext {
    subscribe("player_died") { data: String ->
        logger.info { "Player died because: $data" }
    }
    publish("player_died", "Fell off a cliff")
}
```


# Tiled Map

## Overview

The **TiledMapLoader** loads and renders maps created with the [Tiled](https://www.mapeditor.org/) map editor. Both JSON and XML formats are supported — the loader auto-detects the format by file extension.

## Key Features

- Loads both formats: `.tmj`/`.tsj` (JSON) and `.tmx`/`.tsx` (XML)
- Multiple tile layers and object layers
- Animated tiles with per-frame durations
- Tile flipping/rotations (all 8 combinations)
- Layer opacity and layer offset support
- Pre-resolved cells at load time for fast rendering (~1.7ms/render avg for complex multi-layer maps)
- External tileset references resolved automatically

---

## Example Usage

### Loading and Drawing a Map

<img src="https://raw.githubusercontent.com/kennycason/kengine/refs/heads/main/images/tiled_map.gif" width="65%" />

```kotlin
// JSON or XML — just change the extension
val tiledMap = TiledMapLoader()
    .loadMap("assets/maps/lungs_25.tmx")

object : Game {
    override fun update() {
        tiledMap.update() // advance animated tiles
    }

    override fun draw() {
        tiledMap.draw() // render all visible layers

        // or draw specific layers by name
        tiledMap.draw("bg")
        tiledMap.draw("main")
        // draw player/enemies between layers
        tiledMap.draw("fg")
    }

    override fun cleanup() {
        tiledMap.cleanup()
    }
}
```

## Actions & Tweens

The action system provides time-based behaviors that run each frame. Tweens interpolate values over time using easing functions for smooth animations.

### Easing Functions

30 built-in easing curves — linear, quad, cubic, quart, sine, expo, circ, back, elastic, bounce (each with in/out/inOut variants).

```kotlin
Easing.linear           // constant speed
Easing.easeOutBounce    // bounces at the end
Easing.easeInOutCubic   // slow start + slow end
Easing.easeOutElastic   // springy overshoot
Easing.easeInBack       // pulls back before accelerating
```

### Tweens

Animate any `Double` value over time with an easing curve.

```kotlin
useActionContext {
    tween(
        from = 0.0, to = 255.0,
        durationMs = 500,
        easing = Easing.easeOutQuad,
        onUpdate = { value -> entity.alpha = value },
        onComplete = { println("fade complete") }
    )
}
```

### Move with Easing

`moveTo` now accepts an optional easing parameter (defaults to linear for backwards compatibility).

```kotlin
useActionContext {
    moveTo(
        entity, Vec2(400.0, 300.0),
        durationMs = 1000,
        easing = Easing.easeOutBounce,
        onComplete = { entity.state = IDLE }
    )
}
```

### Sequences

Chain actions to run one after another.

```kotlin
useActionContext {
    sequence(
        TweenAction(from = 0.0, to = 1.0, durationMs = 300, easing = Easing.easeOutQuad, onUpdate = { alpha = it }),
        TimerAction(delayMs = 500),
        TweenAction(from = 1.0, to = 0.0, durationMs = 300, easing = Easing.easeInQuad, onUpdate = { alpha = it })
    )
}
```

## Scene Management

Manage game states with a scene stack. Scenes have lifecycle hooks and support transitions.

```kotlin
// Scene interface
class MenuScene : Scene {
    override fun enter() { /* called when scene becomes active */ }
    override fun exit() { /* called when scene is removed */ }
    override fun pause() { /* called when another scene is pushed on top */ }
    override fun resume() { /* called when the scene above is popped */ }
    override fun update() { /* game logic */ }
    override fun draw() { /* rendering */ }
    override fun cleanup() { /* free resources */ }
}
```

### Scene Stack Operations

```kotlin
val scenes = SceneContext.get()

scenes.push(GameScene())                          // push with instant cut
scenes.push(PauseScene(), FadeTransition(500))    // push with fade
scenes.pop(FadeTransition(300))                   // pop back to previous scene
scenes.replace(GameOverScene())                   // swap top scene
```

### Quick Setup with SceneGame

```kotlin
createGameContext(title = "My Game", width = 800, height = 600) {
    GameRunner(frameRate = 60) {
        SceneGame(initialScene = MenuScene())
    }
}
```

### Built-in Transitions

- `FadeTransition(durationMs)` — Fade to black and back
- `CutTransition()` — Instant switch

### Functional Hooks

Inspired from React Hooks

#### useState

useState is a utility for managing state in your Kengine applications.
It allows you to track and update values while notifying any subscribed listeners about changes.
This state management mechanism is designed for lightweight use cases and integrates seamlessly with the Context system for broader application state
management.

Creating and Using a State Variable

```kotlin
val count = useState(0)

val callback = { newValue: Int ->
    println("Count changed to $newValue")
}

count.subscribe(callback)
count.set(1) // Output: Count changed to 1

count.unsubscribe(callback)
count.set(2) // No output
```

#### useContext

The Context class in your framework serves as a foundational building block for managing scoped, singleton-like components in your application.
Inspired by React’s Context API, it provides a flexible and extensible way to share functionality or state across different parts of your application
without tightly coupling them.

```kotlin
class SimpleContext : Context() {
    var count: Int = 1
}

val simpleContext = SimpleContext()
ContextRegistry.register(simpleContext)

useContext<SimpleContext> {
    expectThat(count).isEqualTo(1)
    count = 5
    expectThat(count).isEqualTo(5)
}
```

Context can be integrated with State to efficiently share and manage state across multiple classes.

```kotlin
class StatefulContext : Context() {
    val count = useState(0)
}

val statefulContext = StatefulContext()
ContextRegistry.register(statefulContext)

useContext<StatefulContext> {
    expectThat(count.get()).isEqualTo(0)
    count.set(42)
    expectThat(count.get()).isEqualTo(42)

    var countUpdated = false
    var countReceived = 0
    count.subscribe {
        countUpdated = true
        countReceived = it
    }
    count.set(64)
    expectThat(countUpdated).isTrue()
    expectThat(count.get()).isEqualTo(64)
    expectThat(countReceived).isEqualTo(64)
}
```

#### useEffect

useEffect is a utility that allows you to manage side effects in response to changes in state variables.
It subscribes to the provided state dependencies and automatically triggers the effect whenever any of the dependencies change.
The effect can also include a cleanup mechanism, which is executed when dependencies change or when the effect is removed.

Simple Side Effect

In this example, useEffect is used to log a message whenever the count state changes:

```kotlin
val count = useState(0)

useEffect({
    println("The count has changed: ${count.get()}")
}, count)

count.set(1)  // Logs: "The count has changed: 1"
count.set(2)  // Logs: "The count has changed: 2"
```

#### useMemo

useMemo is a utility function for caching expensive computations based on dependencies.
It ensures that a computed value is only recalculated when one of its dependencies changes.

```kotlin
val count = useState(0)
var computedValue = useMemo({ count.get() * 2 }, count)

expectThat(computedValue.get()).isEqualTo(0)

count.set(2) // trigger update
computedValue = useMemo({ count.get() * 2 }, count) // retrieve updated value

expectThat(computedValue.get()).isEqualTo(4)
```

#### useReducer

The useReducer hook is another great addition to the state management toolbox, especially for handling complex state logic.
It provides a predictable way to update state by defining actions and a reducer function.

This example demonstrates using useReducer with simple String actions:

```kotlin
val (count, dispatch) = useReducer(0) { state: Int, action: String ->
    when (action) {
        "increment" -> state + 1
        "decrement" -> state - 1
        else -> state
    }
}

expectThat(count.get()).isEqualTo(0)

dispatch("increment")
expectThat(count.get()).isEqualTo(1)

dispatch("decrement")
expectThat(count.get()).isEqualTo(0)
```

Here’s a more robust example, showcasing useReducer with object-based actions:

```kotlin
data class User(val name: String, val age: Int)
abstract class UserAction
data class UpdateName(val name: String) : UserAction()
data class IncrementAge(val by: Int) : UserAction()

val initialUser = User("John", 25)
val (user, dispatch) = useReducer(initialUser) { state: User, action: UserAction ->
    when (action) {
        is UpdateName -> state.copy(name = action.name)
        is IncrementAge -> state.copy(age = state.age + action.by)
        else -> throw IllegalStateException()
    }
}

expectThat(user.get().name).isEqualTo("John")
expectThat(user.get().age).isEqualTo(25)

dispatch(UpdateName("Jane"))
expectThat(user.get().name).isEqualTo("Jane")

dispatch(IncrementAge(5))
expectThat(user.get().age).isEqualTo(30)
```

#### Logging

The Logger provides utility functions for debugging and monitoring game state.

Example:

```kotlin
logger.info { "Game started!" }
logger.error { "An error occurred." }
logger.error(e) { "An error occurred." }
```

#### Math Utilities

Kengine exposes shared math utilities from `kengine-math`, including `Vec2`, `Vec3`, `Rect`, `IntVec2`, `IntRect`, and 2D grid containers.

Example: Using Vectors

```kotlin
val position = Vec2(10.0, 20.0)
val direction = Vec2(1.0, 0.0)
val newPosition = position + direction * 5.0
logger.info { "New Position: $newPosition" }
```

## 3D / SDL GPU

Kengine has an experimental native 3D layer in `kengine-3d`, built on SDL3's `SDL_GPU` API. SDL3 still handles windowing, input, audio, timing, and platform concerns; Kengine adds the game-facing 3D pieces on top.

The [Nintendo 64 guide](docs/NINTENDO_64.md) covers the separate libdragon renderer and ROM build. Switch and N64 share the [Kotlin/Native compiler fork](kengine-kotlin/README.md).

Current 3D support includes:

- GPU-backed windows via `RenderBackend.SDL_GPU_3D`.
- Meshes, transforms, perspective/orbit/third-person cameras, depth rendering, lighting, textures, debug drawing, scene nodes, and ordered scene submission.
- Static and animated model loading with reusable asset descriptors, path resolution, source caching, GPU upload, texture caching, and model inspection.
- Animation clip playback, enum-driven animation state controllers, node animation, CPU-skinned animation, and GPU joint-palette skinning when an asset fits the renderer limits.
- Gameplay helpers for terrain/static mesh collision, sphere/capsule overlap tests, and kinematic character movement.

Supported runtime model formats:

- `.glb` / `.gltf`: primary runtime format for static, node-animated, and skinned animated models.
- `.obj`: lightweight static mesh path with MTL colors, base-color textures, normal maps, and material texture metadata.
- Source formats like `.fbx`, `.usd`, and `.usdz` should be exported to GLB from an asset tool before runtime use. `kengine-3d-importer` provides preflight checks and clear guidance for these files.

3D tools and demos:

- [`kengine-3d-model-viewer`](kengine-3d-model-viewer/) loads, previews, inspects, and preflights `.glb`, `.gltf`, and `.obj` models.
- [`kengine-3d-importer`](kengine-3d-importer/) identifies runtime-ready assets versus source formats that need external GLB export.
- `games:kengine-3d-demos` exercises primitive, cube, OBJ, texture, lighting, and orbit-camera rendering.
- `games:kengine-3d-space-shooter` is an evolving 3D gameplay test bed with terrain, weapons, pickups, turrets, and bosses.
- `games:rubiks-cube-3d` is a 27-cubie Rubik's cube demo with orbit camera, picking, animated slice turns, scramble, and reset.
- [`games:mario-3d`](games/mario-3d/) is a Mario 64-style textured GLB platformer demo with third-person camera controls, imported world/character models, animation, terrain collision, enemy stomps, collectibles, and a 3D UI HUD.

<a href="games/mario-3d/"><img src="images/mario3d-bowser-demo.png" width="65%" /></a>

Run the Mario 3D demo:

```shell
./gradlew :games:mario-3d:runDebugExecutableMacosArm64
```

<img src="images/space-shooter-3d.png" width="65%" />

Run the space shooter demo:

```shell
./gradlew :games:kengine-3d-space-shooter:runDebugExecutableMacosArm64
```

Space shooter controls:

- Keyboard: `WASD` move, `IJKL` aim, `Space` shoot, `C` cycle weapons, `Caps Lock` brake, `;` boost.
- PlayStation 5 controller: left stick moves, right stick aims, `R2` shoots, `L2` cycles weapons, `L1` brakes, `R1` boosts.

<img src="images/rubiks-cube.png" width="65%" />

Run the Rubik's cube demo:

```shell
./gradlew :games:rubiks-cube-3d:runDebugExecutableMacosArm64
```

Controls:

- Left-drag outside the cube: orbit camera.
- Left-drag on a visible face: turn that face.
- `S`: scramble.
- `C`: reset.
- `U/D/L/R/F/B`: turn faces.
- Hold `Shift`: reverse a keyboard face turn.

## Dev

### Project structure

```shell
kengine/
├── kengine/                       // desktop SDL engine and portable game adapter
├── kengine-core/                  // portable game, input, render, audio and storage contracts
├── kengine-n64/                   // libdragon host and ROM tooling
├── kengine-nintendo-switch/       // libnx host and NRO tooling
├── kengine-math/                  // shared math primitives and grid containers
├── kengine-reactive/              // hooks system (useState, useEffect, useContext, useMemo, useReducer)
├── kengine-test/                  // fluent assertion testing framework
├── kengine-network/               // networking via SDL3_net (TCP/UDP)
├── kengine-sound/                 // audio synthesis/playback, procedural SFX, SDL3_mixer
├── kengine-physics/               // 2D physics via Chipmunk bindings
├── kengine-3d/                    // experimental 3D via SDL3 GPU
├── packaging/                     // icons and packaging resources
├── sdl3/                          // SDL3 submodules and build script
├── buildSrc/                      // Gradle plugins (PlatformConfig, assets, SDL dylibs, packaging)
└── games/
    ├── antfarm/                   // ant colony simulation
    ├── boxxle-core/               // portable Boxxle gameplay and assets
    ├── boxxle-desktop/            // Boxxle SDL desktop launcher
    ├── boxxle-n64/                // Boxxle Nintendo 64 ROM wrapper
    ├── helloworld/                // a simple example, a good starting point
    ├── hextris/                   // hexagonal tetris variant
    ├── image-shuffle/             // image tile shuffle game
    ├── osc3x-synth/              // audio synthesizer with visual effects
    ├── osc3x-synth-v2/           // enhanced synthesizer
    ├── physics-demo/              // demonstration of physics engine (chipmunk)
    └── rubiks-cube-3d/            // experimental 3D Rubik's cube demo
```

## Project structure for a Kengine game

```shell
<game_name>/
├── build.gradle.kts               
├── gradle.properties    
├── assets/                        // game assets (shared across platforms)
│   ├── sprites/                   // images and sprite sheets
│   └── sounds/                    // sound files     
└── src/
    ├── nativeMain/
    │   └── kotlin/                // game-specific code
    └── nativeTest/                // unit and integration tests
        └── kotlin/                // game-specific test code
```

## Installation

Install OpenJDK 17.0+

Install dependencies via Homebrew (macOS):
```shell
brew install chipmunk sdl3 sdl3_image sdl3_ttf sdl3_mixer sdl3_net cmake pkg-config
```

Build source-managed SDL3 dependencies for Linux/Windows, or as a macOS fallback:
```shell
git submodule update --init --recursive
bash sdl3/build_sdl.sh
```

See [SDL3 Installation Guide](sdl3/README.md) for more details.

Build the project:

```shell
./gradlew clean build
```

Nintendo Switch tasks and the Playdate module are disabled by default. Enable them explicitly only when working on those backends.

Platform planning docs:

- [`docs/NINTENDO_SWITCH.md`](docs/NINTENDO_SWITCH.md) covers the current opt-in Switch homebrew backend.
- [`docs/NINTENDO_64.md`](docs/NINTENDO_64.md) covers the N64-inspired 3D stack and the planned Kotlin/Native N64 target feasibility work.

Build without tests:

```shell
./gradlew clean build -x allTests -x macosArm64Test -x jvmTest -x jsTest
```

Build the current game-facing Nintendo Switch NROs:

```shell
./gradlew -Pkengine.enableNintendoSwitch=true :kengine-nintendo-switch:buildSwitchGameNros
```

Build the Nintendo Switch 2D diagnostics NRO:

```shell
./gradlew -Pkengine.enableNintendoSwitch=true :games:nintendo-switch-2d-diagnostics:buildSwitchNro
```

Hextris and Boxxle show the intended portable game shape:

- `:games:hextris-core` owns shared Kotlin gameplay, render/audio commands, storage keys, and portable asset declarations.
- `:games:hextris-desktop` owns only the SDL desktop launcher and desktop packaging.
- `:games:hextris-switch` owns only Switch artifact metadata and imports source/assets from core.
- `:games:boxxle-core` owns shared Kotlin gameplay, 2D sprite-sheet rendering commands, music/SFX declarations, and storage keys.
- `:games:boxxle-desktop` owns only the SDL desktop launcher and desktop packaging.
- `:games:boxxle-n64` owns only N64 artifact metadata and imports source/assets from core.

Switch configuration is intentionally small:

```kotlin
plugins {
    id("kengine.nintendo-switch-game")
}

group = "kengine.hextris-switch"
version = "1.0.0"

kengineNintendoSwitch {
    artifactBaseName.set("hextris-switch")
    displayName.set("Hextris Switch")
    iconSource.set(layout.projectDirectory.file("assets/icon.jpg"))
    mainClass.set("hextris.HextrisGame")
    gameSourceProject(project(":games:hextris-core"))
    assetsFrom(project(":games:hextris-core"))
}
```

The desktop launcher is similarly direct:

```kotlin
import com.kengine.PortableGameRunner
import com.kengine.createGameContext
import com.kengine.log.Logger
import hextris.HextrisGame

fun main() {
    createGameContext(
        title = "Kengine - Hextris Desktop",
        width = 1280,
        height = 720,
        logLevel = Logger.Level.INFO
    ) {
        PortableGameRunner(
            frameRate = 60,
            commandCapacity = 1024
        ) {
            HextrisGame()
        }
    }
}
```

Build with the experimental Playdate backend enabled:

```shell
./gradlew -Pkengine.enablePlaydate=true :kengine-playdate:build
```

Run specific tests:
```shell
./gradlew macosArm64Test --tests "com.kengine.ui.DrawerIT.drawer component test"
```

Native SDL integration tests named `*IT.kt` are excluded from the default `build` path because they open real game contexts and can run timed visual loops. Opt into them explicitly:

```shell
./gradlew -Pkengine.integrationTests=true :kengine:macosArm64Test --tests "*IT"
```

Replace `MacosArm64` / `macosArm64` with your host target, for example `LinuxX64` / `linuxX64` or `MingwX64` / `mingwX64`.

## Using GitHub Packages

For a game using the current source tree, see the [local composite example](docs/examples/first-frame/README.md). The [release audit](docs/FRAMEWORK_REVIEW.md#confirmed-release-blockers) describes missing publication dependencies at the reviewed revision.

Released Kengine modules are published to GitHub Packages under:

```text
io.github.kennycason.kengine
```

GitHub Packages requires authentication for Maven reads. Add a GitHub token with `read:packages` access to `~/.gradle/gradle.properties`:

```properties
gpr.user=YOUR_GITHUB_USERNAME
gpr.key=YOUR_GITHUB_TOKEN
```

Then add the package repository in the consuming project's `build.gradle.kts`:

```kotlin
repositories {
    mavenCentral()
    maven {
        url = uri("https://maven.pkg.github.com/kennycason/kengine")
        credentials {
            username = findProperty("gpr.user") as String? ?: System.getenv("GITHUB_ACTOR")
            password = findProperty("gpr.key") as String? ?: System.getenv("GITHUB_TOKEN")
        }
    }
}
```

Use the modules you need from your native source set:

```kotlin
kotlin {
    macosArm64()

    sourceSets {
        val nativeMain by getting {
            dependencies {
                implementation("io.github.kennycason.kengine:kengine:0.1.0")
                implementation("io.github.kennycason.kengine:kengine-sound:0.1.0")
            }
        }
    }
}
```

Published modules:

```text
kengine
kengine-reactive
kengine-test
kengine-network
kengine-physics
kengine-sound
```

The current release workflow publishes `macosArm64`, `linuxX64`, and `mingwX64` native artifacts. To publish a release, push a version tag:

```shell
git tag v0.1.0
git push origin v0.1.0
```

## Packaging & Distribution

Kengine includes a packaging plugin that creates platform-native distributable bundles for any game.
Each game applies the `kengine.packaging` Gradle plugin and gets platform-specific tasks automatically.

### macOS (.app bundle)

Creates a self-contained `.app` with bundled dylibs, assets, icon, and `Info.plist`.
The app can be double-clicked from Finder or distributed as-is.

```shell
./gradlew :games:helloworld:packageMac
# Output: games/helloworld/build/dist/Helloworld.app
```

The `.app` bundle structure:
```
Helloworld.app/
  Contents/
    MacOS/helloworld          # executable
    Resources/
      assets/                 # sprites, fonts, sounds, maps
      kengine.icns            # app icon
    Frameworks/
      libSDL3.0.dylib         # bundled SDL3 libraries
      libSDL3_image.0.dylib
      libSDL3_mixer.0.dylib
      libSDL3_ttf.0.dylib
      libSDL3_net.0.dylib
    Info.plist                # app metadata
```

### Linux (tarball)

Creates a self-contained directory with a launch script that sets `LD_LIBRARY_PATH`, plus a `.desktop` entry.

```shell
./gradlew :games:helloworld:packageLinuxTarball
# Output: games/helloworld/build/dist/helloworld-linux.tar.gz
```

### Windows (directory)

Creates a distributable directory with the executable, assets, and DLLs side-by-side.

```shell
./gradlew :games:helloworld:packageWindows
# Output: games/helloworld/build/dist/helloworld-windows/
```

### Custom icon

Replace `packaging/kengine.icns` (macOS) and `packaging/kengine.png` (Linux/Windows) with your own artwork.
To regenerate the `.icns` from a set of PNGs, use `iconutil`:
```shell
iconutil -c icns packaging/icon.iconset -o packaging/kengine.icns
```

## Roadmap
- Entity system improvements (component-based composition, entity registry)
- Physics-based particle system (connect particles to kengine-physics)
- Asset embedding (compile assets into binary for single-file distribution)
- WASM target (would require SDL3 replacement with WebGL/Canvas)
- Logger file support
- Menu system
- Redesign font handling + caching/config
