package mario64

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputEdges
import com.kengine.input.InputState
import com.kengine.render.RenderAssetId
import com.kengine.render.RenderContext
import kotlin.math.abs

internal enum class AirMove { NORMAL, LONG_JUMP, BACKFLIP, POUND_FLIP, POUND }

class Mario64Game : PortableGame {
    override val storageNamespace: String = "mario64"

    private val edges = InputEdges()
    private val collision = Mario64CollisionAssets.battlefield
    private val camera = OrbitCamera(CAMERA_DISTANCE, CAMERA_TARGET_HEIGHT)
    private val boss = BattlefieldEnemy(1450, -2350, boss = true)
    private val enemies = arrayOf(
        BattlefieldEnemy(-2580, -2450),
        BattlefieldEnemy(-2400, -600),
        BattlefieldEnemy(-2550, 1100),
        BattlefieldEnemy(450, 900),
        boss
    )
    var energy = MAX_ENERGY
        private set
    val bossHealth get() = boss.health
    private var recovery = 0
    private var playerX = PLAYER_START_X
    private var playerY = 0
    private var playerZ = PLAYER_START_Z
    private var playerVerticalVelocity = 0
    private var playerGrounded = false
    private var playerSupportTriangle = StaticTriangleGrid3D.NO_TRIANGLE
    private var playerWallTriangle = StaticTriangleGrid3D.NO_TRIANGLE
    private var playerWallCollisionCount = 0
    private var playerYaw = INITIAL_YAW
    private var stride = 0
    private var pose = MARIO_IDLE_MESH_ID
    private var landingFramesRemaining = 0
    internal var airMove = AirMove.NORMAL
        private set
    private var airTicks = 0

    init {
        restart()
    }

    val bodyX get() = playerX
    val bodyY get() = playerY
    val bodyZ get() = playerZ
    val verticalVelocity get() = playerVerticalVelocity
    val isGrounded get() = playerGrounded
    val supportTriangle get() = playerSupportTriangle
    val wallTriangle get() = playerWallTriangle
    val wallCollisionCount get() = playerWallCollisionCount

    private fun restart(summit: Boolean = false) {
        resetPlayer(summit)
        camera.reset()
        camera.follow(collision, playerX, playerY, playerZ)
        for (enemy in enemies) enemy.reset(collision)
    }

    override fun update(input: InputState) {
        edges.update(input)
        if (edges.justPressed(InputButton.START)) {
            restart(input.isPressed(InputButton.L))
            return
        }
        if (recovery > 0) recovery--
        if (landingFramesRemaining > 0) landingFramesRemaining--
        val forward = if (input.leftStickY != 0) input.leftStickY
            else input.axis(InputButton.DPAD_DOWN, InputButton.DPAD_UP) * InputState.ANALOG_AXIS_MAX
        val strafe = if (input.leftStickX != 0) input.leftStickX
            else input.axis(InputButton.DPAD_LEFT, InputButton.DPAD_RIGHT) * InputState.ANALOG_AXIS_MAX
        val running = input.isPressed(InputButton.B)
        val crouch = input.isPressed(InputButton.Z)
        val speed = when {
            crouch && playerGrounded -> 7
            running -> RUN_SPEED
            else -> WALK_SPEED
        }
        val cos = cosAngle(camera.viewYaw)
        val sin = sinAngle(camera.viewYaw)
        var dx = (trigMul(-strafe * speed, cos) + trigMul(forward * speed, sin)) / InputState.ANALOG_AXIS_MAX
        var dz = (trigMul(strafe * speed, sin) + trigMul(forward * speed, cos)) / InputState.ANALOG_AXIS_MAX
        val moving = dx != 0 || dz != 0
        if (moving && airMove == AirMove.NORMAL) playerYaw = yawForDirection(dx, dz)
        camera.orbit(input.axis(InputButton.C_LEFT, InputButton.C_RIGHT),
            input.axis(InputButton.C_DOWN, InputButton.C_UP))

        val wasGrounded = playerGrounded
        val previousX = playerX
        val previousY = playerY
        val previousZ = playerZ
        if (playerGrounded && edges.justPressed(InputButton.A)) {
            when {
                !crouch -> launch(AirMove.NORMAL, JUMP_VELOCITY)
                moving -> launch(AirMove.LONG_JUMP, 40)
                else -> launch(AirMove.BACKFLIP, 64)
            }
        } else if (airMove == AirMove.POUND_FLIP) {
            if (airTicks >= POUND_FLIP_TICKS) launch(AirMove.POUND, TERMINAL_FALL_VELOCITY)
        } else if (!playerGrounded && airMove != AirMove.POUND && edges.justPressed(InputButton.Z)) {
            launch(AirMove.POUND_FLIP, 0)
        }

        if (airMove != AirMove.NORMAL) {
            val impulse = when (airMove) {
                AirMove.LONG_JUMP -> 40
                AirMove.BACKFLIP -> -11
                else -> 0
            }
            dx = trigMul(impulse, sinAngle(playerYaw))
            dz = trigMul(impulse, cosAngle(playerYaw))
        }
        if (!playerGrounded) airTicks++
        if (airMove != AirMove.POUND_FLIP) stepPlayer(dx, dz)
        if (playerY < collision.minY - FALL_RESET_DISTANCE ||
            !updateEnemies(previousY, input.isPressed(InputButton.A))
        ) {
            resetPlayer()
        } else {
            if (playerGrounded) {
                if (!wasGrounded) landingFramesRemaining = LAND_ANIMATION_FRAMES
                airMove = AirMove.NORMAL
            }
            updatePose(abs(playerX - previousX), abs(playerZ - previousZ), running, crouch)
        }
        camera.follow(collision, playerX, playerY, playerZ)
    }

    private fun launch(move: AirMove, velocity: Int) {
        airMove = move
        airTicks = 0
        landingFramesRemaining = 0
        playerGrounded = false
        playerSupportTriangle = StaticTriangleGrid3D.NO_TRIANGLE
        playerVerticalVelocity = velocity
    }

    private fun updateEnemies(previousY: Int, jumpHeld: Boolean): Boolean {
        for (enemy in enemies) {
            if (!enemy.near(playerX, playerY, playerZ)) continue
            enemy.step(collision, playerX, playerZ)
            if (!enemy.contact(collision, playerX, playerY, playerZ, previousY)) continue
            val top = enemy.y + enemy.height
            if (previousY >= top && playerY < previousY) {
                enemy.stomp(airMove == AirMove.POUND)
                playerY = top
                launch(AirMove.NORMAL, if (jumpHeld) 56 else 36)
            } else if (recovery == 0) {
                energy = maxOf(0, energy - if (enemy.boss) 2 else 1)
                if (energy == 0) return false
                recovery = 60
                launch(AirMove.NORMAL, 24)
                val away = yawForDirection(playerX - enemy.x, playerZ - enemy.z)
                movePlayerHorizontal(trigMul(44, sinAngle(away)), trigMul(44, cosAngle(away)))
            }
        }
        return true
    }

    private fun updatePose(dx: Int, dz: Int, running: Boolean, crouch: Boolean) {
        // Approximate distance traveled after wall resolution. Preserve phase across
        // the walk/run transition and never advance it from draw().
        val travel = maxOf(dx, dz) + minOf(dx, dz) * 3 / 8
        pose = when {
            airMove == AirMove.POUND_FLIP || airMove == AirMove.POUND -> MARIO_POUND_MESH_ID
            airMove == AirMove.LONG_JUMP || airMove == AirMove.BACKFLIP -> MARIO_JUMP_MESH_ID
            !playerGrounded -> if (playerVerticalVelocity > 0) MARIO_JUMP_MESH_ID else MARIO_FALL_MESH_ID
            crouch -> MARIO_CROUCH_MESH_ID
            landingFramesRemaining > 0 || travel == 0 -> MARIO_IDLE_MESH_ID
            else -> {
                val clip = if (running) Mario64ModelAssets.RUN else Mario64ModelAssets.WALK
                val mesh = clip[stride * clip.size / STRIDE_LENGTH]
                stride = (stride + travel) % STRIDE_LENGTH
                mesh
            }
        }
        if (!playerGrounded || crouch || landingFramesRemaining > 0 || travel == 0) stride = 0
    }

    override fun draw(render: RenderContext) {
        render.clear(rgba(92, 148, 252))
        render.drawWorld3D(BATTLEFIELD_MESH_ID, camera.x, camera.y, camera.z,
            camera.viewYaw, camera.pitch, PROJECTION_DISTANCE)
        // Rotate around the torso instead of swinging the feet around the origin.
        val pitch = when (airMove) {
            AirMove.BACKFLIP -> -minOf(1024, airTicks * 1024 / 28)
            AirMove.POUND_FLIP -> airTicks * 1024 / POUND_FLIP_TICKS
            AirMove.LONG_JUMP -> 36
            else -> 0
        }
        val offset = trigMul(CAMERA_TARGET_HEIGHT, sinAngle(pitch))
        if (recovery % 6 < 4) {
            render.drawMesh3D(pose,
                playerX - trigMul(offset, sinAngle(playerYaw)),
                playerY + CAMERA_TARGET_HEIGHT - trigMul(CAMERA_TARGET_HEIGHT, cosAngle(pitch)),
                playerZ - trigMul(offset, cosAngle(playerYaw)), playerYaw, wrapAngle(pitch),
                if (landingFramesRemaining > 0) LAND_SCALE else 1000)
        }
        for (enemy in enemies) {
            if (!enemy.near(playerX, playerY, playerZ)) continue
            val depth = trigMul(enemy.x - camera.x, sinAngle(camera.viewYaw)) +
                trigMul(enemy.z - camera.z, cosAngle(camera.viewYaw))
            if (depth >= -200 || camera.pitch < -150) enemy.draw(render)
        }
        if (energy < MAX_ENERGY || recovery > 0) {
            drawMeter(render, 12, energy, MAX_ENERGY, rgba(255, 204, 38))
        }
        if (boss.near(playerX, playerY, playerZ)) {
            drawMeter(render, 264, boss.health, 3, rgba(255, 72, 36))
        } else if (boss.health == 0) {
            render.drawText("SUMMIT CLEAR", 232, 218, rgba(255, 230, 100), 1)
        }
    }

    private fun drawMeter(render: RenderContext, x: Int, value: Int, max: Int, color: Int) {
        render.fillRect(x, 216, max * 12 + 2, 10, rgba(35, 22, 42))
        var i = 0
        while (i < value) {
            render.fillRect(x + 2 + i * 12, 218, 10, 6, color)
            i++
        }
    }

    /**
     * The N64 backend currently miscompiles construction of the equivalent
     * [KinematicGroundBody3D] wrapper. Keep this state primitive and game-local
     * until that ABI issue is fixed; the generic class remains the reference
     * implementation exercised by the JVM tests.
     */
    private fun resetPlayer(summit: Boolean = false) {
        playerX = if (summit) 1100 else PLAYER_START_X
        playerZ = if (summit) -2700 else PLAYER_START_Z
        val spawnGround = collision.groundHeightNear(playerX, playerZ)
        if (spawnGround == StaticTriangleGrid3D.NO_GROUND) {
            playerY = collision.maxY + MAXIMUM_STEP_UP
            playerGrounded = false
            playerSupportTriangle = StaticTriangleGrid3D.NO_TRIANGLE
        } else {
            playerY = spawnGround
            playerGrounded = true
            playerSupportTriangle = collision.lastSupportTriangle
        }
        playerVerticalVelocity = 0
        playerWallTriangle = StaticTriangleGrid3D.NO_TRIANGLE
        playerWallCollisionCount = 0
        playerYaw = INITIAL_YAW
        energy = MAX_ENERGY
        recovery = 0
        airMove = AirMove.NORMAL
        airTicks = 0
        pose = MARIO_IDLE_MESH_ID
        stride = 0
        landingFramesRemaining = 0
    }

    private fun stepPlayer(moveX: Int, moveZ: Int) {
        playerWallTriangle = StaticTriangleGrid3D.NO_TRIANGLE
        playerWallCollisionCount = 0
        val previousX = playerX
        val previousZ = playerZ
        movePlayerHorizontal(moveX, moveZ)

        if (!playerGrounded) {
            playerVerticalVelocity = maxOf(
                TERMINAL_FALL_VELOCITY,
                playerVerticalVelocity - GRAVITY
            )
            val previousY = playerY
            val nextY = playerY + playerVerticalVelocity
            val ground = collision.landingHeight(previousX, previousY, previousZ, playerX, nextY, playerZ, BODY_RADIUS)
            if (ground != StaticTriangleGrid3D.NO_GROUND) {
                playerY = ground
                playerVerticalVelocity = 0
                playerGrounded = true
                playerSupportTriangle = collision.lastSupportTriangle
                return
            }
            if (playerVerticalVelocity > 0) {
                playerY = collision.limitAscent(playerX, playerY, playerZ, nextY, WALL_UPPER_HEIGHT)
                if (playerY < nextY) playerVerticalVelocity = 0
            } else {
                playerY = nextY
            }
        }
    }

    private fun movePlayerHorizontal(moveX: Int, moveZ: Int) {
        val greatestMovement = maxOf(abs(moveX), abs(moveZ))
        val substepCount = minOf(
            MAXIMUM_HORIZONTAL_SUBSTEPS,
            maxOf(1, (greatestMovement + MAXIMUM_HORIZONTAL_SUBSTEP - 1) / MAXIMUM_HORIZONTAL_SUBSTEP)
        )
        var appliedX = 0
        var appliedZ = 0
        var substep = 1
        while (substep <= substepCount) {
            val targetAppliedX = moveX * substep / substepCount
            val targetAppliedZ = moveZ * substep / substepCount
            val nextX = playerX + targetAppliedX - appliedX
            val nextZ = playerZ + targetAppliedZ - appliedZ
            val sampleY = playerY + if (playerGrounded) WALL_SAMPLE_HEIGHT else 1
            collision.resolveWalls(
                x = nextX,
                sampleY = sampleY,
                z = nextZ,
                radius = BODY_RADIUS,
                upperY = playerY + WALL_UPPER_HEIGHT,
                fromX = playerX,
                fromY = if (substep == 1) sampleY - minOf(0, playerVerticalVelocity) else sampleY,
                fromZ = playerZ
            )
            val resolvedX = collision.lastResolvedX
            val resolvedZ = collision.lastResolvedZ
            playerWallCollisionCount += collision.lastWallCollisionCount
            if (collision.lastWallTriangle != StaticTriangleGrid3D.NO_TRIANGLE) {
                playerWallTriangle = collision.lastWallTriangle
            }

            if (playerGrounded) {
                val ground = collision.groundHeightNear(
                    resolvedX,
                    resolvedZ,
                    playerY + MAXIMUM_STEP_UP,
                    probeDistance = BODY_RADIUS,
                    minimumSupportY = playerY - GROUND_SNAP_DISTANCE
                )
                if (ground != StaticTriangleGrid3D.NO_GROUND && ground >= playerY - GROUND_SNAP_DISTANCE) {
                    playerX = resolvedX
                    playerY = ground
                    playerZ = resolvedZ
                    playerVerticalVelocity = 0
                    playerSupportTriangle = collision.lastSupportTriangle
                } else {
                    playerX = resolvedX
                    playerZ = resolvedZ
                    playerGrounded = false
                    playerSupportTriangle = StaticTriangleGrid3D.NO_TRIANGLE
                }
            } else {
                playerX = resolvedX
                playerZ = resolvedZ
            }

            appliedX = targetAppliedX
            appliedZ = targetAppliedZ
            substep += 1
        }
    }

    override fun cleanup() {}

    companion object {
        val BATTLEFIELD_MESH_ID = RenderAssetId.mesh("battlefield")
        val MARIO_IDLE_MESH_ID = RenderAssetId.mesh("mario-idle")
        val MARIO_CROUCH_MESH_ID = RenderAssetId.mesh("mario-crouch")
        val MARIO_POUND_MESH_ID = RenderAssetId.mesh("mario-pound")
        val MARIO_JUMP_MESH_ID = RenderAssetId.mesh("mario-jump")
        val MARIO_FALL_MESH_ID = RenderAssetId.mesh("mario-fall")
        val MARIO_MESH_ID = MARIO_IDLE_MESH_ID
        private const val WALK_SPEED = 17
        private const val RUN_SPEED = 22
        private const val INITIAL_YAW = 128
        private const val STRIDE_LENGTH = 300
        private const val MAX_ENERGY = 5
        private const val PLAYER_START_X = -3000
        private const val PLAYER_START_Z = -3000
        private const val MAXIMUM_STEP_UP = 64
        private const val GROUND_SNAP_DISTANCE = StaticTriangleGrid3D.GROUND_SNAP_DISTANCE
        private const val GRAVITY = 4
        private const val JUMP_VELOCITY = 48
        private const val TERMINAL_FALL_VELOCITY = -80
        internal const val POUND_FLIP_TICKS = 8
        private const val FALL_RESET_DISTANCE = 2048
        private const val BODY_RADIUS = 50
        private const val WALL_SAMPLE_HEIGHT = 60
        private const val WALL_UPPER_HEIGHT = 145
        private const val MAXIMUM_HORIZONTAL_SUBSTEP = 12
        private const val MAXIMUM_HORIZONTAL_SUBSTEPS = 4
        private const val LAND_ANIMATION_FRAMES = 4
        private const val LAND_SCALE = 880
        const val CAMERA_DISTANCE = 650
        const val CAMERA_TARGET_HEIGHT = 90
        private const val PROJECTION_DISTANCE = 300
    }
}
