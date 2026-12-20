package firstframe

import com.kengine.n64.N64World
import com.kengine.n64.N64World.Point
import java.io.File

// Runs on the JVM at build time. Bake room data for DragonFS and small resident meshes for the GL cache.
fun main(args: Array<String>) {
    val world = N64World()
    world.room(Room.TIDE) { courtyard(false) }
    world.room(Room.EMBER) { courtyard(true) }
    world.mesh(Room.TIDE_COLUMN) { column(false) }
    world.mesh(Room.EMBER_COLUMN) { column(true) }
    world.mesh(Room.SOUTH_POST) {
        box(-12, 0, -10, 12, Room.POST_HEIGHT, 10, dark(true))
        box(-8, 0, 10, 8, Room.POST_HEIGHT, 12, 0xffcf57)
    }
    // Local Y = 0 is the contact plane. Only the instance moves at runtime.
    val w = Room.LIFT_HALF_WIDTH
    val d = Room.LIFT_HALF_DEPTH
    world.mesh(Room.LIFT_RIM) {
        val gold = 0xffcf57
        box(-w, -6, -d, w, 0, -d + 5, gold)
        box(-w, -6, d - 5, w, 0, d, gold)
        box(-w, -6, -d + 5, -w + 5, 0, d - 5, gold)
        box(w - 5, -6, -d + 5, w, 0, d - 5, gold)
    }
    world.mesh(Room.LIFT) {
        // Join the arrows to the deck at shared edges. Overlaid triangles
        // flicker as the depth buffer loses precision at a distance.
        val red = 0xd55455
        fun p(x: Int, z: Int) = Point(x, 0, z)
        val edge = w - 5
        val end = d - 5
        // Match both arrow endpoints so projection leaves no cracks at T-junctions.
        val rows = listOf(-end, -16, 16, end)
        for (i in 0 until rows.lastIndex) {
            val a = rows[i]
            val b = rows[i + 1]
            quad(red, p(-14, a), p(-14, b), p(14, b), p(14, a))
        }
        for (side in listOf(-1, 1)) {
            val x = side * 14
            val outer = side * edge
            val tip = p(side * 36, 0)
            triangle(0xffef98, p(x, -16), p(x, 16), tip)
            triangle(red, p(outer, -end), tip, p(outer, end))
            for (z in listOf(-1, 1)) {
                quad(red, p(x, z * 16), p(x, z * end), p(outer, z * end), tip)
            }
        }
    }
    // Seven poses share one draw command. Bake all geometry on the JVM.
    for (pose in listOf(Room.PLAYER, Room.STEP_LEFT, Room.STEP_RIGHT,
        Room.JUMP, Room.FALL, Room.LAND, Room.BLINK)) {
        world.mesh(pose) { robot(pose) }
    }
    world.mesh(Room.CRYSTAL) {
        val ring = listOf(Point(20, 0, 0), Point(0, 0, 20), Point(-20, 0, 0), Point(0, 0, -20))
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % 4]
            triangle(if (i % 2 == 0) 0xffec86 else 0xffbc30, a, b, Point(0, 30, 0))
            triangle(if (i % 2 == 0) 0xff8c45 else 0xe65736, b, a, Point(0, -30, 0))
        }
    }
    val output = File(args[0])
    output.parentFile.mkdirs()
    output.writeText(world.header())
    File(args[1]).writeBytes(world.roomPack())
}

private fun N64World.Mesh.robot(pose: Int) {
    val stride = when (pose) {
        Room.STEP_LEFT -> -1
        Room.STEP_RIGHT -> 1
        else -> 0
    }
    val base = when (pose) {
        Room.LAND -> 4
        Room.JUMP -> 12
        else -> if (stride == 0) 8 else 10
    }
    val top = if (pose == Room.LAND) 33 else base + 32
    box(-16, base, -14, 16, top, 14, 0x81ffcd)
    box(-12, top - 22, 14, 12, top - 6, 18, 0x152548)
    box(-4, top, -3, 4, top + 8, 3, 0xffca50)
    // Battery and status light are visible from the chase camera.
    box(-9, base + 4, -19, 9, base + 16, -14, 0x345683)
    box(-9, base + 16, -19, 9, base + 21, -14, 0xffcf57)
    for (side in listOf(-1, 1)) {
        val eye = side * 6
        val eyeHeight = if (pose == Room.BLINK) 1 else 4
        box(eye - 2, top - 14 - eyeHeight, 18, eye + 2, top - 14 + eyeHeight, 21, 0xffffff)
        val step = side * stride
        val footX = side * 9
        val footZ = if (pose == Room.JUMP) side * 6 else step * 8
        val footY = if (step < 0 || pose == Room.JUMP && side > 0) 5 else 0
        box(footX - 6, footY, footZ - 9, footX + 6, base + 2, footZ + 10, 0x45609e)
        val handX = side * if (pose == Room.FALL) 24 else 20
        val handY = when (pose) {
            Room.JUMP -> top - 4
            Room.FALL -> top - 16
            else -> base + 3
        }
        box(handX - 5, handY, -6 - step * 9, handX + 5, handY + 10, 6 - step * 9, 0xffca50)
    }
}

private fun dark(ember: Boolean) = if (ember) 0x602f60 else 0x283969
private fun light(ember: Boolean) = if (ember) 0xff8752 else 0x64f1ce

private fun N64World.Mesh.column(ember: Boolean) {
    val r = Room.COLUMN_RADIUS
    box(-r, 8, -r, r, 92, r, dark(ember))
    box(-r, 92, -r, r, 100, r, light(ember))
    box(-16, 100, -16, 16, Room.COLUMN_HEIGHT, 16, 0xffcf57)
}

private fun N64World.Mesh.courtyard(ember: Boolean) {
    val half = Room.HALF
    val top = Room.floor(-half)
    val dark = dark(ember)
    val light = light(ember)
    val tiles = if (ember) listOf(0xce615b, 0xdb7360) else listOf(0x387daa, 0x4292af)
    val gold = 0xffcf57
    fun floor(x: Int, z: Int) = Point(x, Room.floor(z), z)

    // Place a vertex row at each end of the slope to match collision heights.
    val rows = listOf(-half, -200, -Room.RAMP, 0, Room.RAMP, 200, half)
    for (row in 0 until rows.lastIndex) {
        val z0 = rows[row]
        val z1 = rows[row + 1]
        for (i in -3 until 3) {
            val x = i * 100
            val color = tiles[(i + row) and 1]
            quad(color, floor(x, z0), floor(x, z1), floor(x + 100, z1), floor(x + 100, z0))
        }
        for (s in listOf(-1, 1)) {
            val x = s * half
            val a = floor(x, z0)
            val b = floor(x, z1)
            quad(dark, a, b, b.copy(y = b.y + 32), a.copy(y = a.y + 32))
            val edge = x - s * 8
            quad(light, a.copy(y = a.y + 32), b.copy(y = b.y + 32),
                b.copy(x = edge, y = b.y + 32), a.copy(x = edge, y = a.y + 32))
        }
    }
    for (s in listOf(-1, 1)) {
        val x = s * Room.COLUMN_X
        val z = Room.COLUMN_Z
        val r = Room.COLUMN_RADIUS
        // Keep the footprint visible and solid when the camera hides an obstacle.
        box(x-r, top, z-r, x+r, top+8, z+r, dark)
        val post = s * (Room.DOOR + 12)
        if (ember) {
            box(post-12, 0, half-10, post+12, 6, half+10, gold)
        } else {
            box(post-12, top, -half-10, post+12, top+Room.POST_HEIGHT, -half+10, dark)
            box(post-8, top, -half+10, post+8, top+Room.POST_HEIGHT, -half+12, gold)
        }
        val a = if (s < 0) -half else Room.DOOR
        val b = if (s < 0) -Room.DOOR else half
        box(a, top, -half-18, b, top+60, -half, dark)
        box(a, top+60, -half-18, b, top+66, -half, light)
    }
    if (ember) {
        box(-Room.DOOR, top, -half-18, Room.DOOR, top+60, -half, dark)
    } else {
        box(-98, top+110, -half-14, 98, top+132, -half+14, gold)
        box(-84, top+132, -half-10, 84, top+138, -half+10, light)
    }
    // Distant silhouettes sit beyond the walkable boundary.
    for (i in -4..4) {
        val x = i * 220
        val h = 180 + (i * i * 71) % 180
        triangle(dark, Point(x-190, 0, -690), Point(x, h, -730), Point(x+190, 0, -690))
        triangle(light, Point(x-28, h-40, -710), Point(x, h, -730), Point(x+28, h-40, -710))
    }
}
