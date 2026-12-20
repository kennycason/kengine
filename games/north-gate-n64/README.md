# North Gate II

Two small rooms show how to build a third-person N64 platformer with common
Kotlin and the libdragon host. Look left at spawn for Sunwing, a textured
butterfly with a three-joint skeleton. Start with the
[Setup room](../../kengine-setup/README.md#play-the-3d-room) for a smaller project.

## Run it

Use the [N64 toolchain](../../docs/NINTENDO_64.md#build-commands) and run from the Kengine root.

```sh
./gradlew -Pkengine.enableNintendo64=true :games:north-gate-n64:buildN64Z64
```

Open `games/north-gate-n64/build/n64/north-gate-ii.z64` in ares.
On Apple Silicon, `./gradlew :games:north-gate-n64:runDebugExecutableMacosArm64`
opens a north-up collision map. Its white line points along camera forward.
The right edge shows character and lift height.

| Action | N64 | Mac |
|---|---|---|
| Move | Stick or D-pad | WASD or arrows |
| Jump | A | Space |
| Orbit | L/R or C-Left/Right | Q/E |
| Face north | B | B |
| Restart | Start | Return |

## Find all four crystals

1. Walk north under the bridge. Jump here to test the low ceiling.
2. Come back to either green block on the south side. Jump onto it, then
   jump north onto the bridge. Walk to the middle for the second crystal.
3. Drop off the north edge and go through the gate. Walk under the cave arch.
4. Stand in the red lift's path. Ride it up and jump north to the high shelf.
5. Head south through the arch, return through the doorway and follow the
   center path home. **GATE RESTORED** marks a complete run.

## Adapt it

- [Chamber.kt](src/commonMain/kotlin/northgate/Chamber.kt) defines the X/Z
  bounds, terrain, finite solids, pickups and mesh IDs. Each room owns a
  motor. Room changes reuse both motors.
- [BakeWorld.kt](src/jvmMain/kotlin/northgate/BakeWorld.kt) bakes terrain
  from the height field, walls and spans from the collision boxes, and six
  poses for one courier. Run `./gradlew :games:north-gate-n64:bakeWorld`
  to inspect the generated header and DragonFS pack without Docker.
- [NorthGate.kt](src/commonMain/kotlin/northgate/NorthGate.kt) separates
  input, movement, visibility and rendering. A span blocking the courier
  disappears until the sight line clears. Its collision stays active.
  The four pickup bits survive a room change and reset on Start.

## Reuse the animated model

The [GLB walkthrough](../../docs/NINTENDO_64.md#importing-textured-glb-models-and-animations)
shows how to add [Sunwing](assets/sunwing.glb) to a generated project.
`Art.FLIGHT` reserves eight IDs. The JVM samples the named `Flutter` animation
and shares a single 32×32 masked texture across the poses. The game changes
pose every two ticks and positions the butterfly above each south path.

The checked-in GLB is all the build needs. To change the original pixel art,
joint pivots or keyframes, edit [sunwing.py](tools/sunwing.py) and run
`python3 games/north-gate-n64/tools/sunwing.py` from the repository root.
The generator uses only the Python standard library.

## Repeat the route

```sh
./gradlew :games:north-gate-n64:jvmTest :games:north-gate-n64:macosArm64Test
./gradlew -Pkengine.enableNintendo64=true -PnorthGate.replay=true \
  :games:north-gate-n64:buildN64Z64
```

The [replay](src/commonMain/kotlin/northgate/GateReplay.kt) uses a separate
`north-gate-replay.z64`. Each 900-tick lap alternates PAD and STICK.
FAIL stays visible if any checkpoint fails. In ares watch for a zero
after the command count's plus sign, two more room loads each lap and
stable heap use after warm-up. The host tests also check that the route
draws all 28 resident meshes and that both views agree on player position.
