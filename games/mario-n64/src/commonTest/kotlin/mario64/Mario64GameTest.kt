package mario64

import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderCommandBuffer
import com.kengine.render.RenderCommandType
import com.kengine.render.RenderContext
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Mario64GameTest {
    @Test
    fun worldModelHasRenderableGeometry() {
        assertTrue(Mario64ModelAssets.BATTLEFIELD_NAME.isNotEmpty())
        assertTrue(Mario64ModelAssets.BATTLEFIELD_VERTEX_COUNT > 0, "world should have vertices")
        assertTrue(Mario64ModelAssets.BATTLEFIELD_TRIANGLE_COUNT > 0, "world should have triangles")
        assertTrue(Mario64ModelAssets.BATTLEFIELD_MATERIAL_COUNT > 0, "world should have material colors")
        assertTrue(Mario64ModelAssets.BATTLEFIELD_TEXTURE_COUNT > 0, "world should have textures")
        assertEquals(649, Mario64ModelAssets.MARIO_VERTEX_COUNT, "animated Mario vertices should be compacted")
        assertEquals(948, Mario64ModelAssets.MARIO_TRIANGLE_COUNT)
        assertEquals(5, Mario64ModelAssets.MARIO_MATERIAL_COUNT)
        assertEquals(5, Mario64ModelAssets.MARIO_TEXTURE_COUNT, "equivalent texture materials should merge")
        assertEquals(25, Mario64ModelAssets.MARIO_POSE_COUNT)
        assertEquals(12, Mario64ModelAssets.RUN.distinct().size)
        assertEquals(8, Mario64ModelAssets.WALK.distinct().size)
        assertEquals(4, Mario64ModelAssets.MARIO_STATIC_CLAMPED_TEXTURE_COUNT)
    }

    @Test
    fun worldModelVertexCountMatchesDaeSource() {
        assertEquals(1623, Mario64ModelAssets.BATTLEFIELD_VERTEX_COUNT, "identical DAE vertices should be reused")
        assertEquals(1100, Mario64ModelAssets.BATTLEFIELD_TRIANGLE_COUNT, "duplicates and quantized degenerates should be removed")
    }

    @Test
    fun worldMaterialsPreserveN64RenderLayers() {
        assertEquals(18, Mario64ModelAssets.BATTLEFIELD_MATERIAL_COUNT)
        assertEquals(15, Mario64ModelAssets.BATTLEFIELD_OPAQUE_MATERIAL_COUNT)
        assertEquals(2, Mario64ModelAssets.BATTLEFIELD_MASKED_MATERIAL_COUNT)
        assertEquals(1, Mario64ModelAssets.BATTLEFIELD_TRANSLUCENT_DECAL_MATERIAL_COUNT)
        assertEquals(1, Mario64ModelAssets.BATTLEFIELD_RAISED_DECAL_MATERIAL_COUNT)
    }

    @Test
    fun collisionGridHasValidCompactData() {
        val collision = Mario64CollisionAssets.battlefield
        assertEquals(0, collision.vertices.size % StaticTriangleGrid3D.VERTEX_STRIDE)
        assertEquals(0, collision.triangles.size % StaticTriangleGrid3D.TRIANGLE_STRIDE)
        assertEquals(16, collision.gridWidth)
        assertEquals(16, collision.gridDepth)
        assertEquals(512, collision.cellSize)
        assertEquals(257, collision.cellOffsets.size)
        assertEquals(0, collision.cellOffsets.first())
        assertEquals(collision.cellTriangleIndices.size, collision.cellOffsets.last())
        assertTrue(collision.cellTriangleIndices.all { it in 0 until collision.triangleCount })

        var triangle = 0
        while (triangle < collision.triangleCount) {
            val base = triangle * StaticTriangleGrid3D.TRIANGLE_STRIDE
            val normalX = collision.triangles[base + StaticTriangleGrid3D.TRIANGLE_NORMAL_X]
            val normalY = collision.triangles[base + StaticTriangleGrid3D.TRIANGLE_NORMAL_Y]
            val normalZ = collision.triangles[base + StaticTriangleGrid3D.TRIANGLE_NORMAL_Z]
            assertTrue(abs(normalX) <= StaticTriangleGrid3D.NORMAL_SCALE)
            assertTrue(abs(normalY) <= StaticTriangleGrid3D.NORMAL_SCALE)
            assertTrue(abs(normalZ) <= StaticTriangleGrid3D.NORMAL_SCALE)
            if ((collision.triangles[base + StaticTriangleGrid3D.TRIANGLE_FLAGS] and
                    StaticTriangleGrid3D.FLAG_FLOOR) == 0
            ) {
                assertTrue(normalX != 0 || normalZ != 0, "wall must have a horizontal normal")
            }
            triangle += 1
        }
    }

    @Test
    fun groundQueryFindsExpectedSpawnSurface() {
        val collision = Mario64CollisionAssets.battlefield
        val groundY = collision.groundHeightAt(-3000, -3000)

        assertEquals(485, groundY)
        assertTrue(collision.lastCandidateCount in 1..66)
        assertTrue(collision.lastSupportTriangle >= 0)
        assertEquals(
            StaticTriangleGrid3D.NO_GROUND,
            collision.groundHeightAt(collision.maxX + 1, collision.maxZ + 1)
        )
    }

    @Test
    fun groundQueryScalesLargeSlopedTriangleWithoutOverflow() {
        val collision = StaticTriangleGrid3D(
            vertices = intArrayOf(
                -4096, -192, -4096,
                4096, 2147, -4096,
                -4096, 2147, 4096
            ),
            triangles = intArrayOf(
                0, 1, 2, StaticTriangleGrid3D.FLAG_FLOOR,
                0, -StaticTriangleGrid3D.NORMAL_SCALE, 0, 0
            ),
            cellOffsets = intArrayOf(0, 1),
            cellTriangleIndices = intArrayOf(0),
            metadata = intArrayOf(-4096, -192, -4096, 4096, 2147, 4096, 1, 1, 8192)
        )

        assertEquals(978, collision.groundHeightAt(-2048, -2048))
        assertEquals(0, collision.lastSupportTriangle)
    }

    @Test
    fun smallFloorProbeBridgesAQuantizedSeam() {
        val collision = createFloorAndWallGrid()

        assertEquals(
            StaticTriangleGrid3D.NO_GROUND,
            collision.groundHeightAt(-260, 0)
        )
        assertEquals(
            0,
            collision.groundHeightNear(-260, 0, probeDistance = 8)
        )
        assertTrue(collision.lastSupportTriangle >= 0)
    }

    @Test
    fun wallCirclePushesOutAndPreservesTangentMovement() {
        val collision = createFloorAndWallGrid()

        assertTrue(collision.resolveWalls(x = 40, sampleY = 60, z = 0, radius = 50))
        assertEquals(50, collision.lastResolvedX)
        assertEquals(0, collision.lastResolvedZ)
        assertTrue(collision.lastWallTriangle >= 0)

        val body = KinematicGroundBody3D(collision, spawnX = 80, spawnZ = -100)
        body.step(moveX = -60, moveZ = 80, jumpPressed = false)

        assertTrue(body.grounded)
        assertTrue(body.x >= 50, "body radius should remain outside the x=0 wall")
        assertEquals(-20, body.z, "movement tangent to the wall should be preserved")
        assertTrue(body.wallCollisionCount > 0)
    }

    @Test
    fun pointedPostBlocksItsTipAndLetsThePlayerBackAway() {
        val grid = Mario64CollisionAssets.battlefield
        val tip = KinematicGroundBody3D(grid, -960, 512)
        repeat(12) { tip.step(-22, 0, false) }
        assertEquals(-1088 + 50, tip.x)
        assertEquals(512, tip.z)

        val side = KinematicGroundBody3D(grid, -940, 780)
        repeat(16) {
            side.step(-22, -22, false)
            // Diamond with half-width 64, plus a radius of 50 along its diagonal.
            assertTrue(abs(side.x + 1152) + abs(side.z - 512) >= 134)
            assertTrue(side.grounded)
        }
        val x = side.x
        val z = side.z
        side.step(22, 22, false)
        assertEquals(x + 22, side.x)
        assertEquals(z + 22, side.z)
    }

    @Test
    fun holdingAgainstTheTanAndRedWallJoinStaysStill() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, -840, 760)
        repeat(4) { body.step(2, 2, false) }
        val x = body.x
        val z = body.z
        repeat(20) {
            body.step(2, 2, false)
            assertTrue(body.wallCollisionCount > 0)
            assertEquals(x, body.x)
            assertEquals(z, body.z)
            assertEquals(0, body.y)
        }
    }

    @Test
    fun runningAcrossTheWallJoinSlidesWithoutLosingTheFloor() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, -740, 540)
        repeat(21) {
            body.step(-2, 22, false)
            assertTrue(body.grounded)
            assertEquals(0, body.y)
        }
        assertTrue(body.x < -880 && body.z > 800)
    }

    @Test
    fun descendingPastALedgeKeepsTheApproachSideOfTheWall() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, -2953, 1669)
        repeat(50) { tick -> body.step(-14, -9, tick == 25) }
        assertTrue(body.grounded)
        assertEquals(384, body.y)
        assertTrue(body.x >= -3584 + 50)
    }

    @Test
    fun jumpCanLandOnAnUphillSlopeButNotAnOverheadDeck() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, -1380, 360)
        repeat(37) { tick -> body.step(22, 4, tick == 15) }
        assertEquals(44, body.y)
        assertTrue(body.verticalVelocity < 0)
        body.step(22, 4, false)
        assertTrue(body.grounded)
        assertEquals(49, body.y)
        assertEquals(
            StaticTriangleGrid3D.NO_GROUND,
            createFloorAndWallGrid().landingHeight(100, -1, 0, 120, -12, 0, 50)
        )
    }

    @Test
    fun crossingFromASteepSlopeOntoAShallowerOneStillLands() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, -2146, 3124)
        repeat(25) { tick -> body.step(2, 22, tick == 5) }
        assertEquals(120, body.y)
        assertTrue(body.verticalVelocity < 0)
        body.step(2, 22, false)
        assertTrue(body.grounded)
        assertEquals(140, body.y)
    }

    @Test
    fun aLowerFloorDoesNotMaskTheRimAndARoofIsNotSupport() {
        val grid = Mario64CollisionAssets.battlefield
        assertEquals(-192, grid.groundHeightAt(-2880, 2753))
        assertEquals(64, grid.groundHeightNear(-2880, 2753, 128, probeDistance = 50, minimumSupportY = 24))
        assertEquals(704, grid.groundHeightAt(701, 27))
        assertEquals(384, grid.groundHeightNear(701, 27))
    }

    @Test
    fun tunnelRoofStopsTheJumpAndReturnsThePlayerToTheSameFloor() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, 241, -2901)
        repeat(20) { body.step(9, 9, false) }
        assertEquals(1342, body.y)
        body.step(9, 9, true)
        assertEquals(1520 - 145, body.y)
        assertEquals(0, body.verticalVelocity)
        repeat(10) { body.step(9, 9, false) }
        assertTrue(body.grounded)
        assertEquals(1342, body.y)
    }

    @Test
    fun fallingOntoASteepWallSlidesDownToTheLowerSlope() {
        val body = KinematicGroundBody3D(Mario64CollisionAssets.battlefield, 2051, 500)
        repeat(60) {
            body.step(-17, -13, false)
            assertTrue(body.y > 0)
        }
        assertTrue(body.grounded)
        assertEquals(Mario64CollisionAssets.battlefield.groundHeightAt(body.x, body.z), body.y)
    }

    @Test
    fun normalWalkIsSlowerAndBHoldsThePreviousPace() {
        val walkGame = Mario64Game()
        val walkInput = InputState()
        walkInput.set(InputButton.DPAD_UP)
        walkGame.update(walkInput)

        val runGame = Mario64Game()
        val runInput = InputState()
        runInput.set(InputButton.DPAD_UP)
        runInput.set(InputButton.B)
        runGame.update(runInput)

        val walkX = walkGame.bodyX + 3000
        val walkZ = walkGame.bodyZ + 3000
        val runX = runGame.bodyX + 3000
        val runZ = runGame.bodyZ + 3000
        val walkDistanceSquared = walkX * walkX + walkZ * walkZ
        val runDistanceSquared = runX * runX + runZ * runZ

        assertTrue(runDistanceSquared > walkDistanceSquared)
        assertTrue(maxOf(abs(runX), abs(runZ)) <= 24)
    }

    @Test
    fun analogStickMagnitudeControlsWalkingSpeed() {
        val halfGame = Mario64Game()
        val halfInput = InputState()
        halfInput.setLeftStick(0, InputState.ANALOG_AXIS_MAX / 2)
        halfGame.update(halfInput)

        val fullGame = Mario64Game()
        val fullInput = InputState()
        fullInput.setLeftStick(0, InputState.ANALOG_AXIS_MAX)
        fullGame.update(fullInput)

        val halfX = halfGame.bodyX + 3000
        val halfZ = halfGame.bodyZ + 3000
        val fullX = fullGame.bodyX + 3000
        val fullZ = fullGame.bodyZ + 3000
        val halfDistanceSquared = halfX * halfX + halfZ * halfZ
        val fullDistanceSquared = fullX * fullX + fullZ * fullZ

        assertTrue(halfDistanceSquared > 0)
        assertTrue(halfDistanceSquared < fullDistanceSquared)
    }

    @Test
    fun groundBodySpawnsJumpsAndLandsWithoutAllocationState() {
        val body = KinematicGroundBody3D(
            collision = Mario64CollisionAssets.battlefield,
            spawnX = -3000,
            spawnZ = -3000
        )

        assertEquals(485, body.y)
        assertTrue(body.grounded)
        assertTrue(body.supportTriangle >= 0)

        body.step(moveX = 0, moveZ = 0, jumpPressed = true)
        assertTrue(!body.grounded)
        assertTrue(body.y > 485)
        assertTrue(body.verticalVelocity > 0)

        var updates = 0
        while (!body.grounded && updates < 64) {
            body.step(moveX = 0, moveZ = 0, jumpPressed = false)
            updates += 1
        }
        assertTrue(body.grounded, "jump should land on the starting floor")
        assertEquals(485, body.y)
        assertEquals(0, body.verticalVelocity)
    }

    @Test
    fun leavingTheWorldFallsAndReturnsToSafeSpawn() {
        val body = KinematicGroundBody3D(
            collision = Mario64CollisionAssets.battlefield,
            spawnX = -3000,
            spawnZ = -3000
        )

        body.step(moveX = 9000, moveZ = 0, jumpPressed = false)
        assertTrue(!body.grounded)
        assertEquals(6000, body.x)

        var updates = 0
        while (!body.grounded && updates < 128) {
            body.step(moveX = 0, moveZ = 0, jumpPressed = false)
            updates += 1
        }
        assertTrue(body.grounded, "a far fall should return to the safe spawn")
        assertEquals(-3000, body.x)
        assertEquals(485, body.y)
        assertEquals(-3000, body.z)
    }

    @Test
    fun holdingJumpDoesNotStartAnotherJumpAfterLanding() {
        val game = Mario64Game()
        val input = InputState()
        input.set(InputButton.A)

        var updates = 0
        while (updates < 64) {
            game.update(input)
            updates += 1
        }

        assertTrue(game.isGrounded)
        assertEquals(485, game.bodyY)
        assertEquals(0, game.verticalVelocity)
    }

    @Test
    fun drawFrameProducesWorldAndMarioCommands() {
        val game = Mario64Game()
        val render = RenderContext(512)

        render.beginFrame(320, 240)
        game.draw(render)

        assertTrue(render.commandCount > 0, "draw should produce render commands")
        assertTrue(containsType(render, RenderCommandType.DRAW_WORLD_3D), "should emit DRAW_WORLD_3D command")
        assertTrue(containsType(render, RenderCommandType.DRAW_MESH_3D), "should emit Mario mesh command")
    }

    @Test
    fun drawWorldCommandContainsCorrectMeshId() {
        val game = Mario64Game()
        val render = RenderContext(512)

        render.beginFrame(320, 240)
        game.draw(render)

        var found = false
        var index = 0
        while (index < render.commandCount) {
            if (render.commandField(index, RenderCommandBuffer.FIELD_TYPE) == RenderCommandType.DRAW_WORLD_3D) {
                val meshId = render.commandField(index, RenderCommandBuffer.FIELD_COLOR2)
                assertEquals(Mario64Game.BATTLEFIELD_MESH_ID, meshId, "mesh ID should match")
                found = true
            }
            index += 1
        }
        assertTrue(found, "should find DRAW_WORLD_3D command")
    }

    @Test
    fun horizontalCameraButtonsOrbitInMario64Direction() {
        val leftGame = Mario64Game()
        val leftInput = InputState()
        leftInput.set(InputButton.C_LEFT)
        leftGame.update(leftInput)

        val rightGame = Mario64Game()
        val rightInput = InputState()
        rightInput.set(InputButton.C_RIGHT)
        rightGame.update(rightInput)

        assertEquals(110, drawWorldField(leftGame, RenderCommandBuffer.FIELD_HEIGHT))
        assertEquals(146, drawWorldField(rightGame, RenderCommandBuffer.FIELD_HEIGHT))
    }

    @Test
    fun drawMarioCommandUsesPlayerTransform() {
        val game = Mario64Game()
        val render = RenderContext(512)

        render.beginFrame(320, 240)
        game.draw(render)

        assertEquals(
            Mario64Game.MARIO_MESH_ID,
            commandFieldForType(render, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_COLOR)
        )
        assertEquals(
            game.bodyX,
            commandFieldForType(render, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_X)
        )
        assertEquals(
            game.bodyY,
            commandFieldForType(render, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_Y)
        )
        assertEquals(
            game.bodyZ,
            commandFieldForType(render, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_WIDTH)
        )
        assertEquals(
            1000,
            commandFieldForType(render, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_COLOR2)
        )
    }

    @Test
    fun strideUsesTheWholeClipAndDrawingDoesNotAdvanceIt() {
        for (running in listOf(false, true)) {
            val game = Mario64Game()
            val input = InputState()
            input.set(InputButton.DPAD_UP)
            input.set(InputButton.B, running)
            val clip = if (running) Mario64ModelAssets.RUN else Mario64ModelAssets.WALK
            val seen = mutableListOf<Int>()
            repeat(21) {
                game.update(input)
                val pose = drawMarioMeshId(game)
                assertEquals(pose, drawMarioMeshId(game))
                if (pose != seen.lastOrNull()) seen.add(pose)
            }
            assertEquals(clip.toList(), seen.take(clip.size))
            assertEquals(clip.first(), seen[clip.size])
        }
    }

    @Test
    fun segmentClipsBothWallFacesAndTheFloorButClearsTheTop() {
        val grid = createFloorAndWallGrid()
        for (sign in listOf(1, -1)) {
            assertEquals(256, grid.clearFraction(sign * 80, 100, 0, -sign * 240, 0, 0, 20))
            assertEquals(1024, grid.clearFraction(sign * 80, 250, 0, -sign * 240, 0, 0, 20))
        }
        assertEquals(512, grid.clearFraction(120, 120, 0, 0, -200, 0, 20))
        assertEquals(1024, grid.clearFraction(120, 120, 0, 0, 200, 0, 20))
    }

    @Test
    fun orbitKeepsTheEyeInFrontOfAWallOrAboveItAndEasesOut() {
        val grid = createFloorAndWallGrid()
        val camera = OrbitCamera()
        camera.follow(grid, 215, 0, 0)
        assertTrue(camera.x >= 28)
        assertTrue(camera.distance in 230..400)
        val close = camera.distance
        camera.orbit(-14, 0)
        camera.follow(grid, 215, 0, 0)
        assertEquals(close + 20, camera.distance)
        camera.reset()
        repeat(58) {
            camera.orbit(1, 0)
            camera.follow(grid, 50, 0, 0)
            assertTrue(camera.distance >= 220)
            assertTrue(camera.x >= 28 || camera.y > 220 || abs(camera.z) > 280)
        }
    }

    @Test
    fun cameraSlidesPastThePostAndWallJoinWithoutSnapping() {
        val grid = Mario64CollisionAssets.battlefield
        fun followPath(startX: Int, startZ: Int, stepZ: Int, turn: Int, ticks: Int) {
            val camera = OrbitCamera()
            camera.follow(grid, startX, 0, startZ)
            repeat(ticks) { tick ->
                val z = startZ + (tick + 1) * stepZ
                val oldX = camera.x
                val oldY = camera.y
                val oldZ = camera.z
                val oldPitch = camera.pitch
                val oldYaw = camera.viewYaw
                camera.orbit(turn, 0)
                camera.follow(grid, startX, 0, z)
                assertTrue(abs(camera.pitch - oldPitch) <= 32)
                assertTrue(abs(wrapAngle(camera.viewYaw - oldYaw + 512) - 512) <= 24)
                val dx = camera.x - oldX
                val dy = camera.y - oldY
                val dz = camera.z - oldZ
                assertTrue(dx * dx + dy * dy + dz * dz <= 140 * 140, "abrupt camera movement at tick $tick")
                assertTrue(camera.distance >= 190)
                assertEquals(1024, grid.clearFraction(startX, 90, z,
                    camera.x - startX, camera.y - 90, camera.z - z, 0))
            }
        }
        followPath(-1020, 800, -12, 0, 45)
        followPath(-1038, 512, 0, 1, 58)
        followPath(-836, 765, 0, 1, 58)
    }

    @Test
    fun constrainedCameraSettlesAndRecoversItsRequestedOrbit() {
        val grid = Mario64CollisionAssets.battlefield
        val camera = OrbitCamera()
        repeat(40) { camera.follow(grid, -1400, 0, 250) }
        val x = camera.x
        val y = camera.y
        val z = camera.z
        repeat(24) {
            camera.follow(grid, -1400, 0, 250)
            assertEquals(x, camera.x)
            assertEquals(y, camera.y)
            assertEquals(z, camera.z)
        }
        repeat(50) { camera.follow(grid, -2010, 498, -2010) }
        assertEquals(128, camera.viewYaw)
        assertEquals(-48, camera.pitch)
        assertEquals(Mario64Game.CAMERA_DISTANCE, camera.distance)
    }

    @Test
    fun aGrazingCameraRayCanClearTheEndOfThePost() {
        val grid = Mario64CollisionAssets.battlefield
        // The extended diagonal wall plane passes through the padded origin,
        // but the actual face ends before it reaches this vertical arm.
        assertEquals(1024, grid.clearFraction(-1112, 90, 607, -16, 649, -16, 30))
        assertTrue(grid.clearFraction(-1112, 90, 607, -40, 0, -95, 30) < 1024)
    }

    @Test
    fun crouchJumpLocksMomentumAndRequiresANewZPressToPound() {
        val game = Mario64Game()
        val input = InputState()
        input.set(InputButton.Z)
        game.update(input)
        assertEquals(Mario64Game.MARIO_CROUCH_MESH_ID, drawMarioMeshId(game))
        input.set(InputButton.A)
        input.set(InputButton.DPAD_UP)
        game.update(input)
        val x = game.bodyX
        assertTrue(x > -2980)
        input.set(InputButton.DPAD_UP, false)
        repeat(4) { game.update(input) }
        assertEquals(AirMove.LONG_JUMP, game.airMove)
        assertTrue(game.bodyX > x + 90)
        input.reset()
        game.update(input)
        input.set(InputButton.Z)
        val before = game.bodyX
        val height = game.bodyY
        val z = game.bodyZ
        val frame = RenderContext(32)
        repeat(Mario64Game.POUND_FLIP_TICKS) { tick ->
            // Repeated presses during the flip must not extend the hang time.
            input.set(InputButton.Z, tick % 2 == 0)
            game.update(input)
            assertEquals(AirMove.POUND_FLIP, game.airMove)
            assertEquals(0, game.verticalVelocity)
            assertEquals(height, game.bodyY)
            assertEquals(before, game.bodyX)
            assertEquals(z, game.bodyZ)
            frame.beginFrame(320, 240)
            game.draw(frame)
            assertEquals(wrapAngle((tick + 1) * 1024 / Mario64Game.POUND_FLIP_TICKS),
                commandFieldForType(frame, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_PARAM))
        }
        input.set(InputButton.Z)
        game.update(input)
        assertEquals(AirMove.POUND, game.airMove)
        assertEquals(Mario64Game.MARIO_POUND_MESH_ID, drawMarioMeshId(game))
        assertEquals(before, game.bodyX)
        assertEquals(height - 80, game.bodyY)
        assertEquals(-80, game.verticalVelocity)
        repeat(8) { game.update(input) }
        assertTrue(game.isGrounded)
        assertEquals(AirMove.NORMAL, game.airMove)
    }

    @Test
    fun stationaryBackflipSpinsAndResets() {
        val game = Mario64Game()
        val input = InputState()
        input.set(InputButton.Z)
        input.set(InputButton.A)
        repeat(14) { game.update(input) }
        assertTrue(game.bodyX < -3000 && game.bodyZ < -3000)
        assertTrue(game.bodyY > 485 + 300)
        assertEquals(AirMove.BACKFLIP, game.airMove)
        val frame = RenderContext(32)
        frame.beginFrame(320, 240)
        game.draw(frame)
        assertEquals(512, commandFieldForType(frame, RenderCommandType.DRAW_MESH_3D, RenderCommandBuffer.FIELD_PARAM))
        input.set(InputButton.START)
        game.update(input)
        assertEquals(AirMove.NORMAL, game.airMove)
        assertEquals(Mario64Game.MARIO_IDLE_MESH_ID, drawMarioMeshId(game))
    }

    @Test
    fun summitGuardHasHitRecoveryAndPoundsCountTwice() {
        val grid = Mario64CollisionAssets.battlefield
        val guard = BattlefieldEnemy(1450, -2350, true)
        guard.reset(grid)
        assertEquals(2147, guard.y)
        val top = guard.y + guard.height
        assertTrue(guard.contact(grid, guard.x, top - 20, guard.z, top + 12))
        guard.stomp(false)
        assertEquals(2, guard.health)
        assertTrue(!guard.contact(grid, guard.x, top, guard.z, top))
        repeat(18) { guard.step(grid, 1550, -2350) }
        assertTrue(guard.x > 1450)
        guard.stomp(true)
        assertTrue(!guard.near(guard.x, guard.y, guard.z))
        guard.reset(grid)
        assertEquals(3, guard.health)
    }

    @Test
    fun hillsideTrianglesDoNotCatchTheCameraBeyondTheirCorners() {
        val camera = OrbitCamera()
        camera.follow(Mario64CollisionAssets.battlefield, -2010, 498, -2010)
        assertEquals(Mario64Game.CAMERA_DISTANCE, camera.distance)
        assertEquals(-48, camera.pitch)
    }

    @Test
    fun deckCrossingsKeepTheCameraOutsideTheBody() {
        val camera = OrbitCamera()
        val grid = Mario64CollisionAssets.battlefield
        camera.follow(grid, -1352, 204, -2021)
        assertTrue(camera.distance >= 120)
        camera.follow(grid, -1775, 413, -2140)
        assertTrue(camera.distance >= 120)
        camera.follow(grid, 1303, 786, -194)
        assertTrue(camera.distance >= 120)
    }

    @Test
    fun sideContactHurtsOnceAndAStompRebounds() {
        for (jump in listOf(false, true)) {
            val game = Mario64Game()
            val input = InputState()
            input.set(InputButton.DPAD_UP)
            input.set(InputButton.B)
            repeat(37) {
                input.set(InputButton.A, jump && it == 15)
                game.update(input)
            }
            assertEquals(if (jump) 5 else 4, game.energy)
            if (jump) assertEquals(36, game.verticalVelocity)
            repeat(20) { game.update(input) }
            assertEquals(if (jump) 5 else 4, game.energy)
            input.set(InputButton.START)
            game.update(input)
            assertEquals(5, game.energy)
        }
    }

    @Test
    fun replayLapsStayWithinBudgetAndReset() {
        val replay = BattlefieldReplay()
        val frame = RenderContext(32)
        val input = InputState()
        repeat(BattlefieldReplay.TICKS * 3) {
            replay.update(input)
            frame.beginFrame(320, 240)
            replay.draw(frame)
            assertTrue(!replay.failed, "Replay failed at $it")
            assertEquals(0, frame.droppedCommandCount)
        }
        assertEquals(-3000, replay.game.bodyX)
        assertEquals(5, replay.game.energy)
    }

    @Test
    fun jumpAndFallUseAirPoses() {
        val jumpGame = Mario64Game()
        val jumpInput = InputState()
        jumpInput.set(InputButton.A)
        jumpGame.update(jumpInput)
        assertEquals(Mario64Game.MARIO_JUMP_MESH_ID, drawMarioMeshId(jumpGame))
        jumpInput.reset()
        while (jumpGame.verticalVelocity > 0) {
            jumpGame.update(jumpInput)
        }
        assertEquals(Mario64Game.MARIO_FALL_MESH_ID, drawMarioMeshId(jumpGame))
    }

    @Test
    fun startButtonResetsPosition() {
        val game = Mario64Game()
        val input = InputState()

        assertEquals(-3000, game.bodyX)
        assertEquals(485, game.bodyY)
        assertEquals(-3000, game.bodyZ)
        assertTrue(game.isGrounded)

        input.set(InputButton.DPAD_UP)
        game.update(input)
        game.update(input)
        game.update(input)

        input.reset()
        input.set(InputButton.START)
        game.update(input)

        assertEquals(-3000, game.bodyX)
        assertEquals(485, game.bodyY)
        assertEquals(-3000, game.bodyZ)
        assertEquals(0, game.verticalVelocity)
        assertTrue(game.isGrounded)
        assertTrue(game.supportTriangle >= 0)

        val render = RenderContext(512)
        render.beginFrame(320, 240)
        game.draw(render)

        assertEquals(0, render.droppedCommandCount)
        assertEquals(
            485 + Mario64Game.CAMERA_TARGET_HEIGHT -
                trigMul(Mario64Game.CAMERA_DISTANCE, sinAngle(-48)),
            worldCommandField(render, RenderCommandBuffer.FIELD_Y)
        )
    }

    private fun drawWorldField(game: Mario64Game, field: Int): Int {
        val render = RenderContext(512)
        render.beginFrame(320, 240)
        game.draw(render)
        return worldCommandField(render, field)
    }

    private fun drawMarioMeshId(game: Mario64Game): Int {
        val render = RenderContext(512)
        render.beginFrame(320, 240)
        game.draw(render)
        return commandFieldForType(
            render,
            RenderCommandType.DRAW_MESH_3D,
            RenderCommandBuffer.FIELD_COLOR
        )
    }

    private fun worldCommandField(render: RenderContext, field: Int): Int {
        var index = 0
        while (index < render.commandCount) {
            if (render.commandField(index, RenderCommandBuffer.FIELD_TYPE) == RenderCommandType.DRAW_WORLD_3D) {
                return render.commandField(index, field)
            }
            index += 1
        }
        error("DRAW_WORLD_3D command not found")
    }

    private fun containsType(render: RenderContext, type: Int): Boolean {
        var index = 0
        while (index < render.commandCount) {
            if (render.commandField(index, RenderCommandBuffer.FIELD_TYPE) == type) {
                return true
            }
            index += 1
        }
        return false
    }

    private fun commandFieldForType(render: RenderContext, type: Int, field: Int): Int {
        var index = 0
        while (index < render.commandCount) {
            if (render.commandField(index, RenderCommandBuffer.FIELD_TYPE) == type) {
                return render.commandField(index, field)
            }
            index += 1
        }
        error("render command $type not found")
    }

    private fun createFloorAndWallGrid(): StaticTriangleGrid3D {
        return StaticTriangleGrid3D(
            vertices = intArrayOf(
                -256, 0, -256,
                256, 0, -256,
                -256, 0, 256,
                256, 0, 256,
                0, 200, -256,
                0, 200, 256,
                0, 0, -256,
                0, 0, 256
            ),
            triangles = intArrayOf(
                0, 1, 2, StaticTriangleGrid3D.FLAG_FLOOR,
                0, StaticTriangleGrid3D.NORMAL_SCALE, 0, 0,
                1, 3, 2, StaticTriangleGrid3D.FLAG_FLOOR,
                0, StaticTriangleGrid3D.NORMAL_SCALE, 0, 0,
                6, 4, 7, 0,
                StaticTriangleGrid3D.NORMAL_SCALE, 0, 0, 0,
                4, 5, 7, 0,
                StaticTriangleGrid3D.NORMAL_SCALE, 0, 0, 0
            ),
            cellOffsets = intArrayOf(0, 4),
            cellTriangleIndices = intArrayOf(0, 1, 2, 3),
            metadata = intArrayOf(-256, 0, -256, 256, 200, 256, 1, 1, 512)
        )
    }
}
