package northgate

import com.kengine.n64.N64Glb
import com.kengine.n64.N64World
import com.kengine.n64.N64World.Mesh
import com.kengine.n64.N64World.Point
import com.kengine.three.SolidBox3D
import java.io.File
import kotlin.math.abs

private const val GOLD = 0xffca51
private const val IVORY = 0xfff1b0
private const val MINT = 0x75f5cf
private const val INK = 0x202048

fun main(args: Array<String>) {
    val world = N64World()
    for (room in listOf(Chamber.court, Chamber.cave)) {
        val night = room.id == Chamber.CAVE
        world.room(room.id) { landscape(room, night) }
        room.blocks.forEachIndexed { i, block ->
            world.mesh(room.meshBase + i) { masonry(block, night) }
        }
    }
    for (pose in Art.IDLE..Art.LAND) world.mesh(pose) { courier(pose) }
    world.mesh(Art.SUN) {
        val ring = listOf(Point(18, 0, 0), Point(0, 0, 18), Point(-18, 0, 0), Point(0, 0, -18))
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % 4]
            triangle(if (i % 2 == 0) IVORY else GOLD, a, b, Point(0, 25, 0))
            triangle(if (i % 2 == 0) 0xff8838 else 0xe75845, b, a, Point(0, -25, 0))
        }
    }
    world.mesh(Art.SHADOW) {
        val rim = listOf(14 to 0, 10 to 8, 0 to 10, -10 to 8, -14 to 0, -10 to -8, 0 to -10, 10 to -8)
        fun vertex(i: Int) = Point(rim[i].first, 0, rim[i].second)
        for (i in rim.indices) triangle(INK, vertex(i), vertex((i + 1) % rim.size), Point(0, 0, 0))
    }
    world.mesh(Art.LIFT) { lift() }
    val sunwing = N64Glb(File(args[2]), unitsPerMeter = 100.0)
    world.animation(Art.FLIGHT, sunwing, "Flutter")
    println("Sunwing: ${sunwing.report()}")
    println(world.report())
    val header = File(args[0])
    header.parentFile.mkdirs()
    header.writeText(world.header())
    File(args[1]).writeBytes(world.roomPack())
}

// Form the chevrons from the deck triangles. Coplanar decals flicker on the N64.
private fun Mesh.lift() {
    val r = Chamber.LIFT_HALF
    val red = 0xed6550
    fun p(x: Int, z: Int) = Point(x, 0, z)
    val edges = intArrayOf(-r, -r + 5, -28, 0, 28, r - 5, r)
    val rows = intArrayOf(-r, -r + 5, -12, 1, 14, 27, r - 5, r)
    fun vertex(x: Int, z: Int) = p(x, if (x == 0 && z in -12..27) z - 18 else z)
    for (i in 0 until edges.lastIndex) {
        val x = edges[i]
        val end = edges[i + 1]
        for (j in 0 until rows.lastIndex) {
            val z = rows[j]
            val next = rows[j + 1]
            val color = when {
                i == 0 || i == edges.size - 2 || j == 0 || j == rows.size - 2 -> GOLD
                i in 2..3 && (j == 2 || j == 4) -> IVORY
                else -> red
            }
            quad(color, vertex(x, z), vertex(x, next), vertex(end, next), vertex(end, z))
        }
    }
    for (side in listOf(-r, r)) {
        quad(GOLD, p(-r, side), p(r, side), Point(r, -8, side), Point(-r, -8, side))
        quad(GOLD, p(side, -r), p(side, r), Point(side, -8, r), Point(side, -8, -r))
    }
}

// A little courier in a coral flight helmet, with goggles, wings and a mailbag.
private fun Mesh.courier(pose: Int) {
    val stride = when (pose) {
        Art.LEFT -> -1
        Art.RIGHT -> 1
        else -> 0
    }
    val base = when (pose) {
        Art.LAND -> 3
        Art.RISE -> 12
        else -> if (stride == 0) 8 else 10
    }
    val head = base + 17
    val red = 0xff6048
    box(-12, base, -10, 12, head, 11, 0x4d80d9)
    box(-14, head - 5, -12, 14, head, 12, GOLD)
    box(-16, head, -14, 16, head + 18, 14, red)
    box(-4, head + 18, -13, 4, head + 22, 13, IVORY)
    box(-14, head + 2, 14, 14, head + 14, 17, INK)
    box(-6, head - 2, 15, 6, head + 3, 23, GOLD)
    box(-9, base + 1, -16, 9, head - 4, -10, 0xa84936)
    box(-4, base + 5, -18, 4, base + 11, -16, IVORY)
    for (side in listOf(-1, 1)) {
        val eye = side * 7
        box(eye - 3, head + 5, 17, eye + 3, head + 12, 22, MINT)
        val step = stride * side
        val foot = side * 8
        val z = if (pose == Art.RISE) side * 7 else step * 8
        val y = if (step < 0 || pose == Art.RISE && side > 0) 5 else 0
        box(foot - 5, y, z - 7, foot + 5, base + 1, z + 10, GOLD)
        val tip = when (pose) {
            Art.RISE -> head + 10
            Art.FALL -> head - 4
            else -> base + 1
        }
        val wing = if (pose == Art.FALL) 32 else 22
        val a = Point(side * 11, head - 5, -10)
        val b = Point(side * 11, head - 5, 10)
        val c = Point(side * wing, tip, -13 - step * 7)
        val d = Point(side * 14, base, 2)
        triangle(IVORY, a, b, c)
        triangle(0x4cbed4, a, c, d)
        triangle(MINT, b, d, c)
    }
}

private fun Mesh.masonry(b: SolidBox3D, night: Boolean) {
    val top = b.maxY
    val band = if (night) MINT else GOLD
    val pier = top == 104 || top == 72
    val color = when {
        pier -> if (night) 0x6357a4 else 0x447099
        night -> 0x8271cb
        top == 124 -> 0xff9960
        else -> 0x75d9ad
    }
    box(b, color)
    // Inlaid front trim sits just outside the body. Collision stays on the flat face.
    val z = b.maxZ + 5
    fun stripe(low: Int, high: Int, rgb: Int) {
        quad(rgb, Point(b.minX, low, z), Point(b.maxX, low, z),
            Point(b.maxX, high, z), Point(b.minX, high, z))
    }
    stripe(top - 9, top - 3, band)
    if (top - b.minY < 40) return
    stripe(b.minY + 16, b.minY + 22, INK)
    val x = (b.minX + b.maxX) / 2
    val y = (b.minY + top) / 2 + 5
    quad(band, Point(x, y + 13, z), Point(x + 10, y, z), Point(x, y - 13, z), Point(x - 10, y, z))
}

private fun Mesh.landscape(room: Chamber, night: Boolean) {
    val dark = if (night) 0x322452 else 0x334674
    val light = if (night) MINT else GOLD
    val path = if (night) listOf(0x524c8e, 0x60609c) else listOf(0x56b7af, 0x61c2b3)
    val edge = if (night) listOf(0x484077, 0x423867) else listOf(0x368da4, 0x3b99a9)
    fun p(x: Int, z: Int) = Point(x, room.heightAt(x, z), z)
    val h = Chamber.HALF
    // Tile boundaries include both ends of the ramp.
    val grid = intArrayOf(-h, -240, -120, -60, 0, 60, 120, 240, h)
    terrain(room, grid, grid) { col, row ->
        val tiles = if (col in 3..4) path else edge
        tiles[(row + col) and 1]
    }
    for (row in 0 until grid.lastIndex) {
        val z = grid[row]
        for (side in listOf(-1, 1)) {
            val a = p(side * h, z)
            val b = p(side * h, grid[row + 1])
            val c = b.copy(y = b.y + 24)
            val d = a.copy(y = a.y + 24)
            quad(dark, a, b, c, d)
            quad(light, d, c, c.copy(x = c.x - side * 8), d.copy(x = d.x - side * 8))
        }
    }
    val floor = room.heightAt(0, -h)
    for (side in listOf(-1, 1)) {
        val post = side * (Chamber.GATE + 15)
        val z = if (night) h else -h
        val base = if (night) 0 else floor
        val height = if (night) 8 else 126
        box(post - 15, base, z - 14, post + 15, base + height, z + 14, dark)
        box(post - 18, base + height, z - 18, post + 18, base + height + 7, z + 18, light)
        for (i in 0..4) {
            val x = side * (152 + i * 50)
            val peak = 70 + (i * 79) % 128
            // The boundary towers are only visible from inside the courtyard.
            val a = Point(x - 25, peak, -h)
            val b = Point(x + 25, peak, -h)
            quad(dark, a, b, b.copy(y = floor), a.copy(y = floor))
            quad(light, a, b, b.copy(y = peak + 7), a.copy(y = peak + 7))
            quad(light, a.copy(y = peak + 7), b.copy(y = peak + 7),
                b.copy(y = peak + 7, z = -h - 28), a.copy(y = peak + 7, z = -h - 28))
        }
    }
    if (night) {
        box(-130, 0, -h - 26, 130, 200, -h, dark)
        box(-130, 200, -h - 26, 130, 206, -h, MINT)
    } else {
        box(-121, floor + 133, -h - 17, 121, floor + 154, -h + 17, 0xd84c48)
        box(-135, floor + 154, -h - 22, 135, floor + 162, -h + 22, GOLD)
    }
    // Faceted peaks beyond the enclosure. Their tops catch the last light.
    for (i in -6..6) {
        val x = i * 180
        val y = 180 + abs(i * 83) % 250
        val tip = Point(x, y, -800)
        val ridge = Point(x + 5, y - 55, -790)
        val center = Point(x + 36, -250, -750)
        val left = Point(x - 26, ridge.y, -804)
        val right = Point(x + 26, ridge.y, -804)
        quad(if (night) 0x47367b else 0x81589b, Point(x - 200, -250, -820), left, ridge, center)
        quad(dark, center, ridge, right, Point(x + 200, -250, -820))
        triangle(if (night) MINT else 0xffac92, left, tip, ridge)
        triangle(if (night) 0x52aebc else 0xd97882, ridge, tip, right)
    }
}
