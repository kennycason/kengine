package firstframe

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext
import kotlin.math.abs

// Shared by the JVM mesh baker, Mac map and N64 simulation. Positive Z is south.
object Room {
    const val TIDE = 1
    const val EMBER = 2
    const val PLAYER = 3
    const val CRYSTAL = 4
    const val TIDE_COLUMN = 5
    const val EMBER_COLUMN = 6
    const val SOUTH_POST = 7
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

    fun blocked(x: Int, z: Int): Boolean {
        val reach = COLUMN_RADIUS + RADIUS
        return abs(abs(x) - COLUMN_X) < reach && abs(z - COLUMN_Z) < reach
    }
}

class FirstFrame : PortableGame {
    var room = Room.TIDE
        private set
    var x = 0
        private set
    var z = Room.SPAWN_Z
        private set
    var y = 0
        private set
    var collected = false
        private set
    private var verticalSpeed = 0
    private var previous = 0
    private var spin = 0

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
        val floor = Room.floor(z)
        var grounded = y == floor && verticalSpeed == 0
        if (grounded && pressed and InputState.bitFor(InputButton.A) != 0) {
            verticalSpeed = 12
            grounded = false
        }

        // Resolve each axis separately so walking diagonally slides along a column.
        var dx = motion(input.leftStickX, input.axis(InputButton.LEFT, InputButton.RIGHT))
        var dz = -motion(input.leftStickY, input.axis(InputButton.DOWN, InputButton.UP))
        // Keep diagonal speed within five units per tick, including D-pad input.
        if (dx * dx + dz * dz > 25) {
            val maxX = if (abs(dx) > abs(dz)) 4 else 3
            val maxZ = if (abs(dz) > abs(dx)) 4 else 3
            dx = dx.coerceIn(-maxX, maxX)
            dz = dz.coerceIn(-maxZ, maxZ)
        }
        val limit = Room.HALF - Room.RADIUS
        val nextX = (x + dx).coerceIn(-limit, limit)
        if (!Room.blocked(nextX, z)) x = nextX
        val nextZ = (z + dz).coerceIn(-limit, limit)
        if (!Room.blocked(x, nextZ)) z = nextZ
        val ground = Room.floor(z)
        if (!grounded) {
            y += verticalSpeed
            verticalSpeed--
        }
        if (grounded || y <= ground) {
            y = ground
            verticalSpeed = 0
        }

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
        x = 0
        z = arrivalZ
        y = Room.floor(z)
        verticalSpeed = 0
    }

    private val cameraX get() = x / 2
    private val cameraY get() = Room.floor(z) + 290
    private val cameraZ get() = z / 2 + 365

    // The camera is always above and south of the player. Clip the sight line
    // from the player's chest to the obstacle's depth and height, then check
    // its X span. Allow half a body width on each side of the line.
    private fun obstructs(cx: Int, cz: Int, halfWidth: Int, halfDepth: Int, top: Int): Boolean {
        val chest = y + 22
        if (top < chest || cz + halfDepth < z) return false
        val dz = cameraZ - z
        val near = maxOf(0, cz - halfDepth - z)
        val far = minOf(cz + halfDepth - z, dz * (top - chest) / (cameraY - chest))
        if (near > far) return false
        val a = (x - cx) * dz + (cameraX - x) * near
        val b = (x - cx) * dz + (cameraX - x) * far
        val limit = (halfWidth + Room.RADIUS / 2) * dz
        return minOf(a, b) <= limit && maxOf(a, b) >= -limit
    }

    private fun drawObstacles(render: RenderContext, side: Int) {
        val cx = side * Room.COLUMN_X
        val cz = Room.COLUMN_Z
        val floor = Room.floor(cz)
        if (!obstructs(cx, cz, Room.COLUMN_RADIUS, Room.COLUMN_RADIUS, floor + Room.COLUMN_HEIGHT)) {
            val column = if (room == Room.TIDE) Room.TIDE_COLUMN else Room.EMBER_COLUMN
            render.drawMesh3D(column, cx, floor, cz)
        }
        val post = side * (Room.DOOR + 12)
        if (room == Room.EMBER && !obstructs(post, Room.HALF, 12, 12, Room.POST_HEIGHT)) {
            render.drawMesh3D(Room.SOUTH_POST, post, 0, Room.HALF)
        }
    }

    override fun draw(render: RenderContext) {
        render.clear(if (room == Room.TIDE) 0xff583022.toInt() else 0xff492845.toInt())
        if (render.supportsWorld3D) {
            // 1024 units per turn. Look north from behind the player. Follow the
            // ground, so jumping never pulls the camera up.
            render.drawWorld3D(room, cameraX, cameraY, cameraZ, 512, -100, 350)
            render.drawMesh3D(Room.PLAYER, x, y, z)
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
            room == Room.TIDE && collected -> "HOME WITH CRYSTAL"
            room == Room.TIDE -> "ENTER NORTH GATE"
            collected -> "RETURN SOUTH"
            else -> "FIND THE CRYSTAL"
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
        val px = cx + x / 3
        val py = cy + z / 3
        val top = py - (y - Room.floor(z)) / 4
        render.fillRect(px - 6, py - 4, 12, 10, ink)
        render.fillRect(px - 5, top - 6, 10, 10, 0xffccff94.toInt())
        render.fillRect(px - 3, top - 3, 6, 3, ink)
    }

    override fun cleanup() {}
}
