package firstframe

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.math.IntRect
import com.kengine.render.RenderContext
import com.kengine.three.CharacterAnimation3D
import com.kengine.three.CharacterAnimation3D.Motion
import com.kengine.three.CharacterMotor3D
import com.kengine.three.HeightField3D
import com.kengine.three.MovingPlatform3D
import com.kengine.three.PortableThirdPersonCamera
import kotlin.math.abs

// Shared by the JVM mesh baker, Mac map and N64 simulation. Positive Z is south.
object Room : HeightField3D {
    const val TIDE = 1
    const val EMBER = 2
    const val PLAYER = 3
    const val CRYSTAL = 4
    const val TIDE_COLUMN = 5
    const val EMBER_COLUMN = 6
    const val SOUTH_POST = 7
    const val LIFT = 8
    const val LIFT_RIM = 9
    const val STEP_LEFT = 10
    const val STEP_RIGHT = 11
    const val JUMP = 12
    const val FALL = 13
    const val LAND = 14
    const val BLINK = 15
    const val LIFT_HALF_WIDTH = 52
    const val LIFT_HALF_DEPTH = 42
    const val LIFT_X = 150
    const val TRAVEL = 50
    const val COLUMN_HEIGHT = 124
    const val POST_HEIGHT = 110
    const val HALF = 300
    const val DOOR = 68
    const val RADIUS = 16
    const val SPAWN_Z = 180
    const val CRYSTAL_Z = -140
    const val RAMP = 100
    const val COLUMN_X = 170
    const val COLUMN_RADIUS = 30
    const val COLUMN_Z = -170

    fun floor(z: Int): Int = (RAMP - z).coerceIn(0, RAMP * 2) / 4

    override fun heightAt(x: Int, z: Int) = floor(z)

    fun column(side: Int) = IntRect(
        side * COLUMN_X - COLUMN_RADIUS, COLUMN_Z - COLUMN_RADIUS,
        COLUMN_RADIUS * 2, COLUMN_RADIUS * 2
    )
}

class FirstFrame : PortableGame {
    private val body = CharacterMotor3D(
        radius = Room.RADIUS, jumpSpeed = 12,
        bounds = IntRect(-Room.HALF, -Room.HALF, Room.HALF * 2, Room.HALF * 2),
        walls = arrayOf(Room.column(-1), Room.column(1)), ground = Room
    )
    private val animation = CharacterAnimation3D(runSpeed = 4, stepLength = 40)
    private val camera = PortableThirdPersonCamera(distance = 335, height = 260, pitch = -78)
    private val lift = MovingPlatform3D(Room.LIFT_HALF_WIDTH, Room.LIFT_HALF_DEPTH)
    private val platforms = arrayOf(lift)
    private var phase = 0
    val x get() = body.x
    val y get() = body.y
    val z get() = body.z
    val riding get() = body.support === lift
    val yaw get() = camera.yaw
    val playerMesh get() = when (animation.motion) {
        Motion.IDLE -> if (animation.ticks % 128 >= 122) Room.BLINK else Room.PLAYER
        Motion.WALK, Motion.RUN -> when (animation.stride) {
            -1 -> Room.STEP_LEFT
            1 -> Room.STEP_RIGHT
            else -> Room.PLAYER
        }
        Motion.RISE -> Room.JUMP
        Motion.FALL -> Room.FALL
        Motion.LAND -> Room.LAND
    }

    var room = Room.TIDE
        private set
    var collected = false
        private set
    private var previous = 0
    private var spin = 0

    init {
        enter(Room.TIDE, Room.SPAWN_Z)
    }

    override fun update(input: InputState) {
        val pressed = input.mask and previous.inv()
        previous = input.mask
        if (pressed and InputState.bitFor(InputButton.START) != 0) {
            collected = false
            enter(Room.TIDE, Room.SPAWN_Z)
            spin = 0
            return
        }
        spin = (spin + 5) and 1023
        if (room == Room.TIDE) {
            phase = (phase + 1) % (Room.TRAVEL * 4)
            positionLift()
        }
        val turn = input.axis(InputButton.L, InputButton.R) + input.axis(InputButton.C_LEFT, InputButton.C_RIGHT)
        camera.yaw = if (input.isPressed(InputButton.B)) 512
            else (yaw - turn.coerceIn(-1, 1) * 4).coerceIn(384, 640)

        val right = motion(input.leftStickX, input.axis(InputButton.LEFT, InputButton.RIGHT))
        val forward = motion(input.leftStickY, input.axis(InputButton.DOWN, InputButton.UP))
        var dx = camera.worldX(right, forward)
        var dz = camera.worldZ(right, forward)
        // Keep diagonal speed within five units per tick after rotation.
        if (dx * dx + dz * dz > 25) {
            val maxX = if (dz == 0) 5 else if (abs(dx) > abs(dz)) 4 else 3
            val maxZ = if (dx == 0) 5 else if (abs(dz) > abs(dx)) 4 else 3
            dx = dx.coerceIn(-maxX, maxX)
            dz = dz.coerceIn(-maxZ, maxZ)
        }
        val jump = pressed and InputState.bitFor(InputButton.A) != 0
        body.step(dx, dz, jump, if (room == Room.TIDE) platforms else null)
        animation.update(body)
        val ground = Room.floor(z)
        camera.follow(x, ground, z)
        val limit = Room.HALF - Room.RADIUS
        if (room == Room.EMBER && abs(x) <= 36 && abs(z - Room.CRYSTAL_Z) <= 36 && y - ground < 56) {
            collected = true
        }
        if (abs(x) <= Room.DOOR - Room.RADIUS && y == ground) {
            if (room == Room.TIDE && z == -limit && dz < 0) enter(Room.EMBER, limit - 40)
            else if (room == Room.EMBER && z == limit && dz > 0) enter(Room.TIDE, -limit + 40)
        }
    }

    private fun motion(stick: Int, digital: Int): Int {
        val strength = (abs(stick) * 5 + InputState.ANALOG_AXIS_MAX / 2) / InputState.ANALOG_AXIS_MAX
        return if (strength == 0) digital * 5 else strength * stick.compareTo(0)
    }

    private fun enter(id: Int, arrivalZ: Int) {
        room = id
        body.reset(0, arrivalZ)
        animation.reset()
        camera.yaw = 512
        camera.snap(x, y, z)
        phase = Room.TRAVEL
        positionLift()
    }

    private fun positionLift() {
        // A triangle wave with one world unit of horizontal travel per tick.
        val offset = abs(phase - Room.TRAVEL * 2) - Room.TRAVEL
        lift.moveTo(Room.LIFT_X + offset, 58 + offset / 8, Room.SPAWN_Z)
    }

    private fun obstructs(cx: Int, cz: Int, radius: Int, top: Int): Boolean {
        val r = radius + Room.RADIUS / 2
        return camera.obstructed(x, y + 22, z, cx - r, 0, cz - r, cx + r, top, cz + r)
    }

    private fun drawObstacles(render: RenderContext, side: Int) {
        val cx = side * Room.COLUMN_X
        val cz = Room.COLUMN_Z
        val floor = Room.floor(cz)
        if (!obstructs(cx, cz, Room.COLUMN_RADIUS, floor + Room.COLUMN_HEIGHT)) {
            val column = if (room == Room.TIDE) Room.TIDE_COLUMN else Room.EMBER_COLUMN
            render.drawMesh3D(column, cx, floor, cz)
        }
        val post = side * (Room.DOOR + 12)
        if (room == Room.EMBER && !obstructs(post, Room.HALF, 12, Room.POST_HEIGHT)) {
            render.drawMesh3D(Room.SOUTH_POST, post, 0, Room.HALF)
        }
    }

    override fun draw(render: RenderContext) {
        render.clear(if (room == Room.TIDE) 0xff583022.toInt() else 0xff492845.toInt())
        if (render.supportsWorld3D) {
            render.drawWorld3D(room, camera.x, camera.y, camera.z, yaw, camera.pitch, 350)
            render.drawMesh3D(playerMesh, x, y, z, animation.yaw)
            if (room == Room.TIDE) {
                // Keep the rim visible while walking underneath the deck.
                val obscured = camera.obstructed(
                    x, y + 30, z,
                    lift.x - lift.halfWidth, lift.y - 6, lift.z - lift.halfDepth,
                    lift.x + lift.halfWidth, lift.y, lift.z + lift.halfDepth
                )
                if (!obscured) render.drawMesh3D(Room.LIFT, lift.x, lift.y, lift.z)
                render.drawMesh3D(Room.LIFT_RIM, lift.x, lift.y, lift.z)
            }
            if (room == Room.EMBER && !collected) {
                render.drawMesh3D(Room.CRYSTAL, 0, Room.floor(Room.CRYSTAL_Z) + 38, Room.CRYSTAL_Z, spin)
            }
            drawObstacles(render, -1)
            drawObstacles(render, 1)
        } else {
            drawMap(render)
        }
        render.fillRect(0, 208, 320, 32, 0xff28190f.toInt())
        val caption = when {
            riding -> "RIDING THE LIFT"
            room == Room.TIDE && collected -> "HOME WITH CRYSTAL"
            room == Room.TIDE -> "ENTER NORTH GATE"
            collected -> "RETURN SOUTH"
            else -> "FIND THE CRYSTAL"
        }
        if (render.supportsWorld3D) {
            // Point to north in the rotated view.
            val nx = 236 - camera.worldX(0, 10)
            val ny = 228 + camera.worldZ(0, 10)
            render.drawLine(236, 228, nx, ny, -1)
            render.drawText("N", nx - 2, ny - 8, 0xff62dcff.toInt(), 1)
        }
        render.drawText(caption, 12, 217, 0xffccff94.toInt(), 2)
    }

    // A collision map for desktop iteration. Shadow and marker separate in the air.
    private fun drawMap(render: RenderContext) {
        val cx = 160
        val cy = 105
        val half = Room.HALF / 3
        val floor = if (room == Room.TIDE) 0xff916435.toInt() else 0xff7952ae.toInt()
        val ink = 0xff271a15.toInt()
        val gold = 0xff62dcff.toInt()
        render.fillRect(cx - half, cy - half, half * 2, half * 2, floor)
        for (i in -2..2) {
            render.drawLine(cx + i * 33, cy - half, cx + i * 33, cy + half, ink)
            render.drawLine(cx - half, cy + i * 33, cx + half, cy + i * 33, ink)
        }
        for (i in -2..2) {
            val row = cy + i * 12
            render.drawLine(cx - 5, row + 4, cx, row, -1)
            render.drawLine(cx + 5, row + 4, cx, row, -1)
        }
        val gateY = if (room == Room.TIDE) cy - half else cy + half - 4
        render.fillRect(cx - Room.DOOR / 3, gateY, Room.DOOR * 2 / 3, 4, gold)
        for (side in -1..1 step 2) {
            val radius = Room.COLUMN_RADIUS / 3
            render.fillRect(cx + side * Room.COLUMN_X / 3 - radius, cy + Room.COLUMN_Z / 3 - radius,
                radius * 2, radius * 2, ink)
        }
        if (room == Room.EMBER && !collected) render.fillRect(cx - 5, cy + Room.CRYSTAL_Z / 3 - 5, 10, 10, gold)
        if (room == Room.TIDE) {
            val lx = cx + lift.x / 3
            val ly = cy + lift.z / 3
            val w = lift.halfWidth / 3
            val d = lift.halfDepth / 3
            render.fillRect(lx - w, ly - d, w * 2, d * 2, ink)
            render.fillRect(lx - w + 1, ly - d + 1, w * 2 - 2, d * 2 - 2, gold)
            render.fillRect(lx - w + 3, ly - d + 3, w * 2 - 6, d * 2 - 6, 0xff5554d5.toInt())
        }
        val px = cx + x / 3
        val py = cy + z / 3
        val top = py - (y - Room.floor(z)) / 4
        render.drawLine(px, top, px + camera.worldX(0, 14), top + camera.worldZ(0, 14), -1)
        render.fillRect(px - 6, py - 4, 12, 10, ink)
        val pose = playerMesh
        val crouch = if (pose == Room.LAND) 3 else 0
        val arm = when (pose) {
            Room.JUMP -> -8
            Room.FALL -> -4
            else -> 0
        }
        val mint = 0xffccff94.toInt()
        for (side in -1..1 step 2) {
            val step = side * animation.stride
            render.fillRect(px + side * 3 - 1, top + 3 + step, 3, 3, 0xffb89177.toInt())
            render.fillRect(px + side * 6 - 1, top + arm - step, 2, 3, gold)
        }
        render.fillRect(px - 5, top - 6 + crouch, 10, 10 - crouch, mint)
        render.fillRect(px - 3, top - 3 + crouch, 6, if (pose == Room.BLINK) 1 else 3, ink)
    }

    override fun cleanup() {}
}
