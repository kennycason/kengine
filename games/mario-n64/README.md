# Mario N64

This is a test course for Kengine's portable 3D commands, integer triangle
collision and the libdragon GL renderer. See [N64 setup](../../docs/NINTENDO_64.md)
for the compiler fork, Docker toolchain and emulator requirements. The actor
baker also needs Python 3 on the path as `python3`. It uses the standard library.

```sh
./gradlew :games:mario-n64:jvmTest
./gradlew -Pkengine.enableNintendo64=true :games:mario-n64:buildN64Z64
./gradlew -Pkengine.enableNintendo64=true -Pmario.replay=true :games:mario-n64:buildN64Z64
```

Open `build/n64/mario-n64.z64` or `build/n64/mario-replay.z64` inside this
module. Files beside this README are outside the build output.

## Controls

| Input | Action |
| --- | --- |
| Stick or D-pad | Move relative to the camera |
| B | Hold to run |
| C buttons | Orbit and change pitch |
| A | Jump. Hold through a stomp to bounce higher |
| Z on the ground | Crouch or move slowly |
| Z + A while moving | Long jump in the takeoff direction |
| Z + A at rest | Backflip away from the direction you're facing |
| Press Z in the air | Tuck, flip forward and ground pound. Release Z first after a crouch jump |
| Start | Reset the player, camera and encounters |
| L + Start | Reset at the summit facing Bowser |

Run straight ahead from spawn to meet the first patrol. Jump onto enemies
from above. Side hits cost one energy point, or two against Bowser. The
yellow meter shows energy after damage. Losing all five points returns
you to the start. Bowser winds up before charging. His red meter has three
points. A stomp takes one and a ground pound takes two.
The flip holds position for eight simulation ticks. Extra presses during
the flip or descent cannot restart it. The drop starts at full fall speed.

## Testing the renderer

The 400-tick replay loops a run, a high stomp rebound, a camera orbit,
walking, long jump, backflip, ground pound and summit fight. A missed
checkpoint or rejected portable command changes REPLAY to FAIL until the
ROM restarts. Check the host's drop counter separately. Compare heap after
the first lap with later laps to distinguish first-use GL lists from ongoing
growth. The JVM tests run three laps and exercise camera clearance with
wall, hillside and bridge fixtures.

The orbit camera accepts an arm length and target height. It checks the
current sight line and looks four ticks ahead when moving or turning.
It can shorten the arm, raise the view or slide sideways near a corner.
The camera keeps the requested orbit and returns toward it as space opens.
Tight decks can still force a quick correction to keep the view clear.
A settled camera skips repeat casts until the target, grid or input changes.

The 17 round shadows use the host's depth-tested translucent pass. The
baker raises only their render vertices by eight world units to keep the
shadows clear of the grass. To check them on target, look down while
circling the shadow near X −3066, Z −3253. Its edge should stay round,
and solid objects should still hide it.

## Player collision

The player uses a 50-unit radius and moves in horizontal substeps. Each
wall query cuts nearby triangles at body height and resolves the deepest
contact first, including contacts with the ends of walls. A substep can
make up to four corrections. The previous position determines which side
of a wall to keep when dropping past a ledge.

The feet follow upward-facing triangles. When the center loses support,
four points around the feet check for a nearby rim or seam. Jumps check
for rising slopes and downward-facing ceilings. The common tests include
the pointed gray post at X −1152, Z 512 and the tan and red wall junction
at X −768, Z 768, plus slope, tunnel and ledge crossings.

## Assets and cost

[The actor baker](bake_actors.py) uses the three existing
[desktop GLBs](../mario-3d/README.md). It samples the rig offline, keeps
one scale and horizontal origin across clips, removes the alternate hair
mesh and pulls the upper hair inside the cap before skinning. It also
clusters Goomba vertices and merges identical materials. The original GLBs
and the [pose attribution](assets/models/mario-animated-poses/ATTRIBUTION.md)
stay with their respective projects.

[The Gradle generator](build.gradle.kts) combines the actor data with the
COLLADA battlefield. Regenerate the tracked Kotlin metadata, collision data
and C header with `:games:mario-n64:generateMario64ModelAssets`. Walk and
run advance over 300 units of actual travel per loop. The 25 player poses
share one index buffer and five textures. Each adds 6,490 bytes of vertex
data and uses a display list on first draw. The world, player and two
enemy types occupy 28 of 64 resident slots. The 195-triangle Goomba fits
the host's single color batch. Multiple patrols share the same mesh.
These counts describe offline data. Measure frame time and heap on the
target before increasing the actor or pose count.
