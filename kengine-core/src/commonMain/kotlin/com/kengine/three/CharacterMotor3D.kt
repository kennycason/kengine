package com.kengine.three

import com.kengine.math.IntRect

fun interface HeightField3D {
    fun heightAt(x: Int, z: Int): Int
}

/** A one-way rectangular surface. Move once before stepping all riders, even when stationary. */
class MovingPlatform3D(val halfWidth: Int, val halfDepth: Int) {
    var x = 0
        private set
    var y = 0
        private set
    var z = 0
        private set
    internal var dx = 0
        private set
    internal var dy = 0
        private set
    internal var dz = 0
        private set

    init {
        require(halfWidth > 0 && halfDepth > 0)
    }

    fun moveTo(x: Int, y: Int, z: Int) {
        dx = x - this.x
        dy = y - this.y
        dz = z - this.z
        this.x = x
        this.y = y
        this.z = z
    }

    internal fun covers(px: Int, pz: Int): Boolean =
        px >= x - halfWidth && px <= x + halfWidth && pz >= z - halfDepth && pz <= z + halfDepth
}

/**
 * Fixed-tick movement for small integer worlds. X/Z use the two axes of [IntRect].
 * [walls] extend forever. [solids] block the square footprint on all six faces.
 * Terrain and one-way platforms sample the foot center. [stepHeight] lets a
 * grounded body step onto low boxes. [maxGroundChange] limits how far feet
 * follow terrain up or down per tick, with continuous terrain by default.
 * Use boxes for thin features since terrain is sampled at axis endpoints.
 */
class CharacterMotor3D(
    private val radius: Int,
    private val jumpSpeed: Int,
    private val bounds: IntRect,
    private val walls: Array<IntRect>,
    private val ground: HeightField3D,
    private val gravity: Int = 1,
    private val height: Int = radius * 2,
    private val solids: Array<SolidBox3D> = emptyArray(),
    private val stepHeight: Int = 0,
    private val maxGroundChange: Int = Int.MAX_VALUE
) {
    var x = 0
        private set
    var y = 0
        private set
    var z = 0
        private set
    var grounded = true
        private set
    /** Highest static support under the feet, including while airborne. */
    var floorY = 0
        private set
    private var ceilingY = Int.MAX_VALUE
    var support: MovingPlatform3D? = null
        private set
    /** Last step's actual travel from movement input, excluding platform carry. */
    var travelX = 0
        private set
    var travelZ = 0
        private set
    private var speedY = 0
    val rising get() = !grounded && speedY > 0

    init {
        require(radius > 0 && height > 0 && jumpSpeed > 0 && gravity > 0)
        require(bounds.w >= radius * 2 && bounds.h >= radius * 2)
        require(stepHeight >= 0 && maxGroundChange >= 0)
    }

    fun reset(x: Int, z: Int) = reset(x, ground.heightAt(x, z), z)

    /** Spawn clear of walls at the given foot height, e.g. on an upper floor. */
    fun reset(x: Int, y: Int, z: Int) {
        this.x = x
        this.y = y
        this.z = z
        findSurfaces()
        require(y in floorY..ceilingY) { "Spawn intersects terrain or a solid" }
        travelX = 0
        travelZ = 0
        speedY = 0
        support = null
        grounded = y == floorY
    }

    /** Pass a jump edge, and the same active platforms to every rider this tick. */
    fun step(moveX: Int, moveZ: Int, jump: Boolean, platforms: Array<MovingPlatform3D>? = null) {
        val riding = support
        val jumping = grounded && jump
        val carried = !jumping && riding != null && platforms != null && isActive(riding, platforms)
        val dx = if (carried) riding.dx else 0
        val dz = if (carried) riding.dz else 0
        val startX = x + dx
        val startZ = z + dz
        val walking = grounded && !jumping && riding == null
        val onTerrain = walking && (solids.isEmpty() || y == ground.heightAt(x, z))
        val startY = y
        val stepTop = if (walking) y + stepHeight else y
        moveAxis(moveX + dx, true, stepTop, startY)
        moveAxis(moveZ + dz, false, stepTop, startY)
        // A wall clipping the carry must not count as a step in reverse.
        travelX = (x - startX).coerceIn(minOf(0, moveX), maxOf(0, moveX))
        travelZ = (z - startZ).coerceIn(minOf(0, moveZ), maxOf(0, moveZ))
        findSurfaces()

        if (carried && riding.covers(x, z)) {
            when {
                // The one-way deck can continue through the floor or roof, leaving its rider behind.
                riding.y > ceilingY -> hitCeiling()
                riding.y < floorY -> {
                    y = floorY
                    support = null
                }
                else -> y = riding.y
            }
            return
        }

        if (jumping) speedY = jumpSpeed
        else if (grounded) {
            val limit = if (onTerrain && y == startY) maxGroundChange else stepHeight
            speedY = if (y - floorY <= limit) floorY - y else -gravity
        }
        val nextY = y + speedY
        if (speedY > 0 && nextY >= ceilingY) {
            hitCeiling()
            return
        }

        // Cross the top in relative motion. A descending lift can move away
        // faster than the feet fall. Walking or jumping underneath stays free.
        var landing: MovingPlatform3D? = null
        if (platforms != null && speedY <= 0) {
            for (index in platforms.indices) {
                val deck = platforms[index]
                if (deck.y in floorY..ceilingY && (landing == null || deck.y > landing.y) &&
                    y >= deck.y - deck.dy && nextY <= deck.y && deck.covers(x, z)
                ) landing = deck
            }
        }
        if (landing != null || nextY <= floorY) {
            y = landing?.y ?: floorY
            speedY = 0
            grounded = true
            support = landing
        } else {
            y = nextY
            speedY -= gravity
            grounded = false
            support = null
        }
    }

    private fun hitCeiling() {
        y = ceilingY
        grounded = y == floorY
        support = null
        speedY = if (grounded) 0 else -gravity
    }

    // Generic array iteration can allocate an ArrayIterator on Kotlin/Native.
    private fun isActive(deck: MovingPlatform3D, platforms: Array<MovingPlatform3D>): Boolean {
        for (index in platforms.indices) if (platforms[index] === deck) return true
        return false
    }

    private fun findSurfaces() {
        floorY = ground.heightAt(x, z)
        ceilingY = Int.MAX_VALUE
        for (i in solids.indices) {
            val box = solids[i]
            if (!box.overlaps(x, z, radius)) continue
            if (box.maxY <= y) floorY = maxOf(floorY, box.maxY)
            else ceilingY = minOf(ceilingY, box.minY - height)
        }
    }

    // Sweep each axis to the first blocking face, even for thin walls.
    private fun moveAxis(delta: Int, alongX: Boolean, stepTop: Int, startY: Int) {
        if (delta == 0) return
        val from = if (alongX) x else z
        val side = if (alongX) z else x
        val low = if (alongX) bounds.x else bounds.y
        val size = if (alongX) bounds.w else bounds.h
        var to = (from + delta).coerceIn(low + radius, low + size - radius)
        for (i in walls.indices) {
            val wall = walls[i]
            val near = if (alongX) wall.y else wall.x
            val far = near + if (alongX) wall.h else wall.w
            if (side + radius <= near || side - radius >= far) continue
            val a = if (alongX) wall.x else wall.y
            val b = a + if (alongX) wall.w else wall.h
            if (from + radius <= a) to = minOf(to, a - radius)
            if (from - radius >= b) to = maxOf(to, b + radius)
        }
        val sweepEnd = to
        for (i in solids.indices) {
            val box = solids[i]
            if (box.maxY <= y || box.minY >= y + height) continue
            val near = if (alongX) box.minZ else box.minX
            val far = if (alongX) box.maxZ else box.maxX
            if (side + radius <= near || side - radius >= far) continue
            val a = if (alongX) box.minX else box.minZ
            val b = if (alongX) box.maxX else box.maxZ
            val stop = if (delta > 0) a - radius else b + radius
            if (delta > 0 && (stop < from || stop >= to)) continue
            if (delta < 0 && (stop > from || stop <= to)) continue
            if (box.maxY <= stepTop && hasHeadroom(alongX, sweepEnd, box.maxY)) continue
            to = stop
        }
        if (to == from) return
        val tx = if (alongX) to else x
        val tz = if (alongX) z else to
        // Terrain affects the final vertical sweep. Raising the feet here
        // would boost uphill jumps and make diagonal travel depend on the
        // terrain at the intermediate corner.
        if (solids.isNotEmpty() || maxGroundChange != Int.MAX_VALUE) {
            val terrain = ground.heightAt(tx, tz)
            if (terrain - startY > maxGroundChange) return
            if (terrain > y && !hasHeadroom(alongX, to, terrain)) return
        }
        if (stepTop > y) {
            var step = y
            for (i in solids.indices) {
                val box = solids[i]
                if (box.maxY <= stepTop && box.minY < y + height && box.overlaps(tx, tz, radius)) {
                    step = maxOf(step, box.maxY)
                }
            }
            y = step
        }
        x = tx
        z = tz
    }

    private fun hasHeadroom(alongX: Boolean, to: Int, feet: Int): Boolean {
        val tx = if (alongX) to else x
        val tz = if (alongX) z else to
        for (i in solids.indices) {
            val box = solids[i]
            if (box.minY < y + height || box.minY >= feet + height) continue
            if (maxOf(x, tx) + radius > box.minX && minOf(x, tx) - radius < box.maxX &&
                maxOf(z, tz) + radius > box.minZ && minOf(z, tz) - radius < box.maxZ
            ) return false
        }
        return true
    }
}
