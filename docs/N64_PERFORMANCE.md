# N64 performance study

2026-12-19 · Kengine `b1c5723` · compiler fork `07273e530ab7` · Kotlin 2.5.0 ·
libdragon preview [69d4326](https://github.com/DragonMinded/libdragon/tree/69d432683cfed9f572fda927fb93053c0f6d8945) · GCC 14.4.0

**First recover memory, then measure a moving scene.** Two isolated builds
reduced the 3D sample's linked size by **245,628 bytes (18.2%)** together.
Boxxle links **1,332,000 bytes** of PCM. Those are the most concrete places to
start. For frame rate, measure the cost of the diagnostic overlay and a simpler
actor before committing to a new renderer or uniform world subdivision.

The original comparison builds used copies under the ignored build directory.
The size and geometry measurements below cover compilation, JVM simulation
and offline geometry. A [later emulator check](#4-frame-time-and-memory-on-target)
uses the generated room to measure heap growth. Hardware results remain open.

## 1. Baseline and what fits in memory

The [game task](../buildSrc/src/main/kotlin/KengineN64GamePlugin.kt) builds a
Docker staging tree in `kengine-n64/build/n64/games/<artifact>/docker-build`.
The final ROM is copied to `games/<module>/build/n64/`. Inspect the matching
uncompressed ELF before drawing conclusions from a compressed, aligned ROM.

| Current game | ROM bytes | Linked bytes¹ | Static span² | 4 MiB minus span and surfaces³ |
|---|---:|---:|---:|---:|
| Boxxle | 1,785,856 | 2,348,768 | 2,349,432 | 1,384,072 |
| 3D platformer (`mario-n64`) | 720,896 | 1,348,440 | 1,349,112 | 2,230,792 |
| N64 model demo | 671,744 | 1,042,092 | 1,042,760 | 2,690,744 |
| Snake | 425,984 | 738,180 | 738,840 | 2,994,664 |

1. GNU `size` sums text, data and BSS. Debug information on disk is excluded.
2. Highest `PT_LOAD` virtual end including `p_memsz`, minus `0x80000000`.
   This includes alignment gaps.
3. The host requests three 320×240×16-bit color buffers (460,800 bytes) and
   the GL scene uses one 153,600-byte depth surface. This is an **upper bound**
   before stacks, heaps, SDK reservations, compiled lists, texture copies,
   audio buffers and allocations. It does not establish 4 MiB compatibility.
   Record `get_memory_size()`, actual heap and a high-water mark separately on
   4 MiB and 8 MiB systems. See [libdragon system](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/n64sys.h)
   and [display](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/display.h).

### Reproduce the baseline

Use the [unified compiler setup](../kengine-kotlin/README.md). With the default
local Docker image and SDK volume, the inspection step is read-only.

```sh
./gradlew -Pkengine.enableNintendo64=true \
  :games:boxxle-n64:buildN64Z64 :games:mario-n64:buildN64Z64 \
  :games:n64-demo:buildN64Z64 :games:snake-n64:buildN64Z64
docker run --rm --pull=never --platform linux/amd64 \
  -v kengine-n64-toolchain:/sdk:ro \
  -v "$PWD/kengine-n64/build/n64/games:/games:ro" \
  --entrypoint sh ghcr.io/dragonminded/libdragon:latest -ec '
    cat /sdk/mips64-elf/include/libdragon.version
    for f in /games/*/docker-build/build/*.elf; do
      /sdk/bin/mips64-elf-size "$f"
      /sdk/bin/mips64-elf-readelf -l "$f" | grep LOAD
      /sdk/bin/mips64-elf-nm -S --size-sort "$f" | tail -12
      wc -c "$(dirname "$f")/../$(basename "$f" .elf).z64"
    done'
```

The loop also lists any extra games staged by local experiments.
Record the image ID and SDK revision each time. The [bootstrap task](../kengine-n64/build.gradle.kts)
accepts a cached SDK by file checks. Fresh setup uses a moving image tag,
attempts an `unstable` checkout and ignores some installation exit codes.
The measured cache reports `preview`. Pin a working revision, verify the final
headers, tools and libraries, and test from an empty volume before calling the
toolchain reproducible.

## 2. Two isolated size experiments

| Platformer variant | GNU size total | Reduction from control | ROM bytes |
|---|---:|---:|---:|
| Recompiled control | 1,348,440 | — | 720,896 |
| Unsigned 16-bit render triangle records | 1,284,328 | 64,112 | 704,512 |
| Literal collision tables | 1,166,924 | 181,516 | 655,360 |
| Both | 1,102,812 | 245,628 | 655,360 |

The combined static span fell to 1,103,480 bytes. The two last ROMs occupy the
same number of bytes after compression and padding. Their loaded sizes differ.

**Collision tables.** Three named collision initializer functions alone occupy
237,164 bytes of linked code. [The generator](../games/mario-n64/build.gradle.kts)
emits a separate store for every element in four arrays. They hold 1,932 vertex
values, 8,528 triangle values, 257 cell offsets and 4,172 cell references,
or 59,556 bytes of 32-bit payload.

For the experiment, preserve the four private functions and replace each
sequence of chunk calls and assignments with a single `intArrayOf(...)` literal
in the same order. Check continuity of indices before conversion. The control
and literal variants used the same `n64_mips32` compiler, math/core/storage
KLIBs, `gc=noop`, O32 stubs, symbol remapping and Docker link. All 19 existing
JVM gameplay tests passed on the literal variant. The 177 sampled frames below
matched byte for byte in the recorded JVM state and commands.

For a production change, edit `appendChunkedIntArrayBuilder`, regenerate, verify
every element and run JVM, JS, host Native and a target boot test. Check the
JVM method-size limit on larger inputs and provide a bounded fallback, such as
room-sized tables. Avoid creating multiple temporary arrays at startup.
Collision plane offsets reach −4,217,214 and +4,194,304. **Keep collision math
and offsets 32-bit.**

**Render triangles.** Eight meshes hold 8,011 records of four integers each
(three indices and a material). All values were between 0 and 1,622. Changing
just those arrays, the [mesh contract](../kengine-n64/src/main/c/kengine_n64_world_mesh_types.h)
and both `tris` readers in [main.c](../kengine-n64/src/main/c/main.c) to
`uint16_t` saves 64,088 payload bytes. The measured net change includes code
and alignment. GL already submits `GL_UNSIGNED_SHORT`. Leave colors and signed
position/UV data alone. Make the generator reject out-of-range indices and
materials before narrowing. Check both GL and fallback builds, sky, masked
surfaces, decals, every pose and any visual seams on target.

**Decision.** Try the render records first for a small, reviewable change.
Land the larger table change independently after boot and heap checks. Neither
experiment proves an FPS improvement. Regenerate the tracked output from the
source asset and generator.

## 3. What culling actually buys

The [game](../games/mario-n64/src/commonMain/kotlin/mario64/Mario64Game.kt)
normally submits three commands, a clear, one world and one transformed mesh.
The hardware path already uses packed fixed-point vertices, indexed batches,
shared pose textures and cached GL display lists. The material pass scan runs
when compiling a list or when list creation fails. Changing that loop alone
has limited value for a warm scene.

The world has 1,100 triangles. A single active pose adds 985–989, about 47% of
the total. The full world is replayed even when most of it is behind the camera.
The following numbers are **offline estimates of world triangles submitted**,
excluding the actor. They measure neither occlusion nor RDP pixel cost.

| Grouping | Orbit mean | Forward run mean | Mean visible material/group pairs, orbit / run |
|---|---:|---:|---:|
| Whole world | 1,100 | 1,100 | 18 / 18 |
| 4×4 XZ grid | 585.4 | 1,099.3 | 53.6 / 102.9 |
| 8×8 XZ grid | 451.9 | 973.6 | 81.6 / 164.1 |
| 16×16 XZ grid | 389.9 | 882.0 | 129.6 / 286.6 |
| Split within each material, ≤32 triangles | 567.8 | 1,045.0 | 25.0 / 45.6 |

**Why the route matters.** An 8×8 grid rejects 59% on an orbit and 11% on
the run. In the initial view it keeps 1,096 of 1,100 triangles. More groups
may cause more list calls and material setup. The last column counts distinct
material/group pairs as a proxy for submission cost. Measure actual list calls
and texture changes on target.
A simple 25% reduction of the active actor's triangle count would remove
about 247 submissions in every frame it is visible. Compare a lower-detail
actor first. Use explicit room adjacency and doorway visibility in indoor
spaces. Keep collision geometry independent of render LOD.

### Replay recipe

1. Start a fresh game for each trace. Record spawn before the first update.
   Orbit for 56 updates holding C-right. In a second trace run forward with
   D-pad up and B for 119 updates, pressing A only on updates 24 and 74.
   Begin each draw at 320×240 with capacity 512.
2. Record body XYZ, vertical velocity, support and wall triangle, plus all
   eight fields of each render command. Assert three commands and zero drops.
   Initial world camera is `(-3438, 764, -3438)`, yaw 128, pitch −48,
   projection 300. The forward run finishes at `(-1215, 387, -1215)`.
3. Use `w3d_gl_begin_scene` and `w3d_gl_setup_projection` conventions. One turn
   is 1,024 units. Vertical half-angle tangent is `200 / projectionDistance`,
   aspect 4/3, near/far in game units 20 and 20,000. Assign each triangle once
   by centroid over XZ [−4096, 4096], then bound **all** its vertices. Reject a
   group only if all eight AABB corners lie outside the same frustum plane.
4. For the material variant, split by material, then bisect at the median on
   the largest XYZ centroid span until each group fits. Preserve the host's
   opaque → masked → translucent-decal order. Across the traces no rejected
   group contained a triangle passing the individual six-plane test. New
   scenes still need edge and near-plane visual tests.

## 4. Frame time and memory on target

### Room replay and command transfer

With Kotlin 2.5.0 and `gc=noop`, writing each command field to
`CPointer<IntVar>[index]` created temporary objects. The linked MIPS code
had two direct `AllocInstance` calls in each copy loop. In ares v148 a
scripted 401-frame route alternated D-pad and stick input and reset after
every return through the doorway. The original host reported 3,152 KiB in
use at frame 401 and 7,248 of 7,312 KiB at frame 6,924.

The [runtime](../kengine-n64/src/main/kotlin/KengineN64Runtime.kt) now pins two
integer arrays at startup and fills them with the existing bounded copies.
The [C host](../kengine-n64/src/main/c/main.c) borrows their addresses until
cleanup. These arrays replace the C transfer buffers. Neither copy loop
contains a direct allocation call in the rebuilt ROM. In the instrumented
room the heap was 2,896 KiB at frame 11,235 with zero bytes of growth between
the first and 28th lap checkpoints. This covers the tested scene and input
route. Games that construct strings or objects each frame can still grow.

To test the current route, run `./kengine-setup/verify.sh --replay` on Apple
Silicon. Open `kengine-setup/build/replay/sun-court.z64` in ares. This
[fixture](../kengine-setup/verify/RoomReplay.kt) injects input inside Kotlin,
adds a status label and follows the original route with a lift ride. The
original measurement injected input at the joypad decoder in an isolated
host copy. Compare the heap across laps within a build because the test
harness affects the baseline.

The timing overlay now measures short intervals with libdragon's
`TICKS_READ` and `TICKS_DISTANCE`. Keeping a 64-bit start time live across
the O32 Kotlin call could add a counter period (about 91,626 ms) to `K`.

### Astralia frame and audio timing

An instrumented Bell Warden fight in headless ares v148 with 8 MiB exposed
stack tracing in the aggressive Kotlin/Native scheduler even with `gc=noop`.
Using the manual scheduler cut the mean Kotlin work per rendered frame
from 50.4 ms to 4.6 ms over eight 120-frame windows in combat. These are
emulated CPU times including catch-up updates. The slower build usually
needed four updates per frame. The faster build averaged about 1.25.
Both runs used the same scripted controls and original RSP audio path.

With the faster build, the audio queue could still run dry while generating
a world. The optional CPU mixer fills three libdragon buffers and services
missed refills in an AI handler. On libdragon preview 69d4326 the newest AI
handler runs first, before the SDK releases the completed buffer. Recheck
that order on SDK upgrades. In a separate test with the new score, the
fallback ran while generating the world and stayed idle in combat. One
late vertical blank interrupt was logged during loading. The test checked
buffer contents and framebuffer changes with host audio and video output
disabled. Hardware and host playback need separate checks.

### Seed state and allocator pages

Check startup heap use as well as growth over time. In an instrumented
Astralia replay in headless ares with 8 MiB, adding fields to the atlas
companion increased its size in the linked Kotlin type metadata from
64 to 76 bytes. The allocator needed a separate page for that size class.
At frame zero, heap use grew from 4,290 to 4,418 KiB. The first visible
failure came after 6,000 simulation ticks when libdragon tried to record
a mesh display list.

Moving two constants to file scope and reading the mask from the seed
code restored the 64-byte companion and the 4,290 KiB startup reading.
The generator still owns a reusable stream. When a small data change
causes a large step in the heap counter, compare object sizes and the
first frame before investigating the later allocation that failed.

### Resident mesh display lists

In libdragon preview 69d4326, [RSPQ block recording](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/src/rspq/rspq.c)
leaves newly allocated chunks uncleared. The [GL vertex loader](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/src/GL/rsp_pipeline.c)
emits a variable number of instructions. The [RSP pipeline](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/src/GL/rsp_gl_pipeline.S)
loads a fixed-size program and executes the unused slots too. For a
three-component position array, six of eleven slots are written. The
remaining five must be NOPs.

The Docker GL build [clears uncached allocations](../kengine-n64/src/main/c/kengine_n64_gl_list.h)
from just before `glNewList` through `glEndList`, including the first
chunk and any extensions. The cost falls on the first use of each mesh.
When updating the SDK, check whether the loader now pads its program
before removing the linker wrapper. The [host test](../kengine-n64/src/test/c/gl_list_test.c)
checks dirty allocations and bounds. Test new meshes after a cold boot
on hardware to exercise the RSP itself.

For small untextured meshes with six or more palette entries the host
records a single indexed draw with vertex colors. Repeated material changes
can otherwise grow the static RDPQ buffers by 16 KiB on a mesh with only
14 triangles. The packing step reuses indices within a material run and
duplicates shared corners when the color changes. All lists share 12 KiB
of scratch space at recording time. Meshes above 256 triangles or 768
source vertices and textured meshes keep the material passes.

In an instrumented Astralia run on ares v148 with 8 MiB, starting all
eight mixer channels and drawing all 57 resident meshes left about 16 KB
free with the original lists and 390 KB with the packed lists using the
same game code. Each mesh was drawn separately at the same camera pose.
All 57 framebuffer checksums matched. This measures emulator heap usage
and one view per mesh. Repeat on hardware when changing the GL loader.

### Streamed room test

The [room starter](../kengine-setup/templates/room/BakeRoom.kt) stores Tide
and Ember as 3,056 and 2,656 bytes in DragonFS. The animated scene uses 13
resident mesh IDs for seven robot poses and six props. The geometry
buffer is 3,056 bytes for both the playable game and the 20-ID replay. Each
additional room needs a 12-byte directory entry in the executable. The
pack is uncompressed and uses 16-byte alignment.

Two experimental builds timed out in libdragon's RSP queue in ares v148.
One deleted and recreated the room display list. Another recycled a command
block. An extra queue wait after list deletion did not resolve the timeout.
The current path reserves GL display lists for resident meshes. The JVM
baker groups unsigned 16-bit indices into runs by color for direct drawing.
This reduced the two-room pack from 10,880 to 5,712 bytes (47.5%) compared
with the first version's four 32-bit words per triangle. Direct submission
costs CPU time each frame. Test larger scenes before setting room budgets.

The replay bakes ten copies of each layout and selects a different pair per
lap. The load count `L` should advance on each gate crossing and at the start
of each new lap. Compare `H` in the same room after warm-up. Compare `R` on
entry and steady frames because synchronous DFS reads happen during
rendering. A missing world or mesh should raise the command drop count.
The [host test](../kengine-n64/src/test/c/rooms_test.c) checks cache hits,
short reads, invalid indices and bad batch lengths with a DFS stub.

The compact replay ran through all 20 IDs in ares v148. At frames 198,
2,717, 4,772 and 5,149 the overlay showed 2,506 KiB used out of 7,314 KiB
and zero drops. The load counts were 2, 21, 36 and 39. The final checkpoint
showed **Home with crystal** on the D-pad route. These are snapshots with
KiB resolution. The run does not establish hardware frame rate or exclude
growth below the counter's resolution.

### Moving platform and camera

The extended replay takes 607 ticks per lap. It checks the jump through
the deck, both reversals, camera limits, a second jump and the walk off
the edge. The two new meshes stay resident. The 5,712-byte room pack and
3,056-byte streaming buffer are unchanged.

The first motor build had an `AllocInstance` call for `kotlin.ArrayIterator`
in `CharacterMotor3D.step`. Indexed platform checks removed that call. In
the rebuilt replay, MIPS disassembly showed no direct `AllocInstance` or
`AllocArrayInstance` calls in the motor step, camera updates or the
generated game's update and draw functions. Check the linked ELF when
changing loops. The heap overlay can stay flat while an allocator consumes
space inside an existing page.

In ares v148 the extended replay completed ten laps across all 20 IDs.
At frames 129, 1,666, 2,820, 3,940 and 6,577 the overlay showed 2,640 KiB
used out of 7,293 KiB and zero drops. The respective load counts were 2, 9,
15, 21 and 33. The last sample showed the rider turning on the lift in lap
11 with no failed checkpoint. These readings cover the scripted emulator
route at KiB resolution. Physical hardware remains untested.

### Baked character animation

The playable Sky Gate ROM grew from 480 to 496 KiB with seven robot poses.
The two-room pack stayed at 5,712 bytes. Each pose has 132 triangles.
The game draws one pose at a time. This build used 13 of the original 16 slots.

The automated pose checks passed ten laps on JVM and Apple Silicon. In a
separate ares v148 run, the animated replay showed 2,761 KiB used at frame
217. After the first blink, frames 559, 790, 1,709 and 1,856 each showed
2,785 KiB out of 7,266 KiB, with zero drops. The last sample was on the
fourth lap with ten room reads. These samples cover the replay build.

### North Gate II

The [playable example](../games/north-gate-n64/README.md) builds a 496 KiB
ROM. Before adding Sunwing, the JVM baker reported 25,126 bytes of resident
vertex, triangle and color arrays. The GL resource table used 2,880 bytes for 20 slots,
before display-list allocations. The two rooms contain 402 triangles each.
Their 9,008-byte DragonFS pack shares a 4,528-byte buffer. An earlier version
used 14,496 bytes. Coarser cells on planar terrain and fewer faces on the
boundary towers reduced the pack while keeping both ramp breaks.

The 900-tick [replay](../games/north-gate-n64/src/commonMain/kotlin/northgate/GateReplay.kt)
alternates simulated D-pad and stick input. It visits both bridge levels,
tests both ceilings, rides the lift, collects four crystals and returns
home. The JVM and Apple Silicon tests check every resident ID across two laps.
In ares v148 the replay showed 3,096 KiB of heap used at frame 71 and
3,108 of 7,276 KiB at frames 371, 1,056 and 1,852. The last sample was in
lap three after five room loads. All four samples showed zero drops and
24–26 FPS. The playable ROM opened at 30 FPS at frame 100. These are
emulator spot checks. Test on physical hardware before assuming a memory
or frame budget.

#### Sunwing GLB animation

The [GLB baker](NINTENDO_64.md#importing-textured-glb-models-and-animations)
adds 4,076 bytes of raw payload to North Gate II. The eight distinct poses
each cost 220 bytes for 22 position/UV rows. All eight share one 2,048-byte
texture, 256 bytes of triangle records and 12 bytes of colors. The linked
playable ELF contains one 32-byte texture descriptor and a 4,032-byte GL
resource table for 28 slots. The total resident payload is 29,202 bytes.
The room pack stayed byte-identical and the playable ROM still occupies
496 KiB.

In ares v148 the replay showed 3,115 KiB used at frame 73 and 3,128 of
7,268 KiB at frames 614 and 1,837. The latter sample was in the third lap
after five room loads. Each sample showed zero drops. The separate playable
ROM showed 3,122 KiB at frames 62, 193 and 315 with the butterfly visible.
These measurements cover the emulator only.

### Profiling the platformer

The [historical log](MARIO_N64_PHYSICS.md#performance-baseline-and-overlay)
recorded about 33 FPS and 30 ms rendering at startup with indexed geometry.
Use that as history. Retest the current compiler, route and SDK.

1. **Establish a fair baseline.** Record device, region, RAM, build flags, SDK,
   resolution, buffer count and overlay mode. Measure cold first use separately,
   warm all poses, then compare the same 1,800 ticks at least three times. At
   30 FPS the budget is 33.33 ms. Report median, p95, worst frame, missed
   presentations, input latency, render/audio drops and heap growth. Repeat a
   doorway or reset for ten minutes. Keep emulator and console runs separate.
2. **Separate stages.** The current timer starts after `display_get()`. `K`
   includes Kotlin and command copies. `R` includes the synchronous GL wait.
   Total omits overlay, presentation and subsequent audio dispatch. Record
   time waiting for a surface, simulation, submission, completion, HUD and
   full frame intervals in a fixed-size ring. Sample [RSPQ profiling](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/rspq_profile.h)
   separately for overlay slots and RDP busy ticks. Avoid per-frame log strings.
3. **Test presentation before replacing GL.** Compare the existing CPU overlay,
   no overlay with the same wait, then no CPU framebuffer writes with
   [`rdpq_detach_show()`](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/rdpq_attach.h).
   Keep the wait for CPU text, sprites or readback. An asynchronous path must
   own presentation exactly once and skip the later `display_show`. Guard
   queued data lifetimes and measure the next surface wait too.
4. **Budget the actor and cache.** Compare fixed camera, world only, actor only,
   both, then the replay routes. Count first-use list compilation separately.
   The baker sizes the resident table from the mesh count, up to 64.
   Older headers default to 16. Exhaustion counts as a drop. Opaque streamed rooms have
   a dedicated slot. Textured cells still need explicit shared texture
   ownership and safe retirement after outstanding work.
   Keep two-sided material exceptions if experimenting with back-face culling.
5. **Do a competing-backend trial only if needed.** [Tiny3D](https://github.com/HailToDodongo/tiny3d)
   offers BVH culling, animation streaming and a glTF pipeline. Its current
   README targets RDK preview. Verify SDK compatibility in isolation. Compare
   the same original fixture, material passes, audio load, memory and image
   quality before changing Kengine's host or compiler.

## 5. The 2D and audio path

[Boxxle](../games/boxxle-n64/build.gradle.kts) explicitly adds the main track.
The portable import automatically includes the finish effect. The current
pipeline converts both to 22,050 Hz mono, big-endian signed PCM and links them
as data. I converted the source WAVs with this SDK's `audioconv64` using
`--wav-mono --wav-resample 22050 --wav-compress 1`, adding `--wav-loop true`
only for the music.

| Asset | Current resident payload | VADPCM WAV64 file |
|---|---:|---:|
| Main loop | 1,049,600 B | 257,347 B |
| Finish effect | 282,400 B | 70,588 B |
| Total | 1,332,000 B | 327,935 B |

The converted files are 75.4% smaller than the PCM payload. This is a file
comparison. Actual ROM size, RAM savings, sound quality and decoding costs
require integration. Try DragonFS with [WAV64 full streaming](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/wav64.h)
for music first. Keep a short effect resident if latency benefits. Verify loop
seams, three simultaneous effects, underruns and RSP contention during 3D.
The resident [PCM reader](../kengine-n64/src/main/c/kengine_n64_pcm.h)
copies contiguous spans up to the wrap boundary and pads one-shots with
silence. Compare the compressed decoder against this baseline.

For sprites, `draw_sprite` currently scales RGBA8888 on the CPU per pixel and
drops alpha below 128. Boxxle's sheet occupies 65,536 bytes. An RGBA16 version
would take 32,768 before metadata. Compare preconverted tiles and [RDPQ
subtexture uploads](https://github.com/DragonMinded/libdragon/blob/69d432683cfed9f572fda927fb93053c0f6d8945/include/rdpq_tex.h)
against CPU drawing with the same scaling, clipping, alpha and layer order.
A 32×32 RGBA16 tile is 2 KiB. A 64×64 one needs 8 KiB and cannot fit in
4 KiB of texture memory in a single upload. A dimension-only preflight misses
this. Include format, padding, palettes and tile splitting in the report.

## 6. Reliability before a second game

- **Heap growth.** The [N64 build](../kengine-n64/build.gradle.kts) selects
  `gc=noop`. Reuse primitive storage. Audit dynamic score and diagnostic
  strings in Snake and the model demo, save/load arrays, input handlers and
  room resets. A stable title screen cannot prove a complete play session.
- **Saving.** [N64PortableStorage](../kengine-n64/src/main/kotlin/KengineN64Storage.kt)
  allocates a 64 KiB destination even for a missing record. The C host has 16
  RAM slots of 512 bytes, a 32-byte key buffer including terminator, and clears
  them on startup. Long names can be truncated on save and fail lookup.
  Validate the combined namespace and key, use a reusable 512-byte scratch
  buffer, and report storage capability. For persistent progress choose a
  supported medium, version records, keep the last valid copy and test a
  power cycle, corruption and interrupted writes.
- **Asset ownership.** `:games:n64-demo:preflightN64DemoAssets` already inspects
  a local Samus OBJ as a benchmark only. It reports 345 source positions,
  482 triangles, 27 materials and 18 textures, largest 96×68. OBJ positions
  can split at UV seams. The demo's 96-triangle limit belongs to its software
  projection path. Profile the GL renderer separately. Keep game-specific
  content outside engine templates and use redistributable test fixtures.
- **Reusable systems.** Start with a small room manifest, spawn/exit triggers,
  conservative bounds, deterministic input traces and save IDs. Keep the
  game-specific controller separate from the query layer. The historical
  `KinematicGroundBody3D` construction and wide-arithmetic issues need isolated
  MIPS smoke tests before promoting that wrapper. Kotlin 2.5's printf bridge
  fixed a different failure. Preserve the O32/O64 boundary and rerun
  `sh kengine-n64/test-runtime-stubs.sh` when touching it.
