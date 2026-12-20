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
 * The body has a square footprint against full-height walls and a single foot
 * point on slopes and platforms. Grounded feet follow a continuous height field.
 * Start inside [bounds], clear of [walls]. Keep the rectangles and arrays for reuse.
 */
class CharacterMotor3D(
    private val radius: Int,
    private val jumpSpeed: Int,
    private val bounds: IntRect,
    private val walls: Array<IntRect>,
    private val ground: HeightField3D,
    private val gravity: Int = 1
) {
    var x = 0
        private set
    var y = 0
        private set
    var z = 0
        private set
    var grounded = true
        private set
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
        require(radius > 0 && jumpSpeed > 0 && gravity > 0)
        require(bounds.w >= radius * 2 && bounds.h >= radius * 2)
    }

    fun reset(x: Int, z: Int) {
        this.x = x
        this.z = z
        y = ground.heightAt(x, z)
        travelX = 0
        travelZ = 0
        land(null)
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
        move(moveX + dx, moveZ + dz)
        // A wall clipping the carry must not count as a step in reverse.
        travelX = (x - startX).coerceIn(minOf(0, moveX), maxOf(0, moveX))
        travelZ = (z - startZ).coerceIn(minOf(0, moveZ), maxOf(0, moveZ))
        val floor = ground.heightAt(x, z)
        if (grounded && !jumping) {
            if (riding == null) {
                y = floor
                return
            }
            if (carried && riding.covers(x, z) && riding.y >= floor) {
                y = riding.y
                return
            }
            speedY = -gravity
        }
        if (jumping) speedY = jumpSpeed

        // Cross the top in relative motion. A descending lift can move away
        // faster than the feet fall. Walking or jumping underneath stays free.
        val nextY = y + speedY
        var landing: MovingPlatform3D? = null
        if (platforms != null && speedY <= 0) {
            for (index in platforms.indices) {
                val deck = platforms[index]
                if (deck.y >= floor && (landing == null || deck.y > landing.y) &&
                    y >= deck.y - deck.dy && nextY <= deck.y && deck.covers(x, z)
                ) landing = deck
            }
        }
        if (landing != null || nextY <= floor) {
            y = landing?.y ?: floor
            land(landing)
        } else {
            y = nextY
            speedY -= gravity
            grounded = false
            support = null
        }
    }

    // Generic array iteration can allocate an ArrayIterator on Kotlin/Native.
    private fun isActive(deck: MovingPlatform3D, platforms: Array<MovingPlatform3D>): Boolean {
        for (index in platforms.indices) if (platforms[index] === deck) return true
        return false
    }

    private fun land(deck: MovingPlatform3D?) {
        speedY = 0
        grounded = true
        support = deck
    }

    // Sweep each axis to its first face. Exact contact on the other axis
    // permits sliding, even for steps longer than the wall is thick.
    private fun move(dx: Int, dz: Int) {
        var toX = (x + dx).coerceIn(bounds.x + radius, bounds.x + bounds.w - radius)
        for (wall in walls) {
            if (z + radius <= wall.y || z - radius >= wall.y + wall.h) continue
            if (x + radius <= wall.x) toX = minOf(toX, wall.x - radius)
            if (x - radius >= wall.x + wall.w) toX = maxOf(toX, wall.x + wall.w + radius)
        }
        x = toX
        var toZ = (z + dz).coerceIn(bounds.y + radius, bounds.y + bounds.h - radius)
        for (wall in walls) {
            if (x + radius <= wall.x || x - radius >= wall.x + wall.w) continue
            if (z + radius <= wall.y) toZ = minOf(toZ, wall.y - radius)
            if (z - radius >= wall.y + wall.h) toZ = maxOf(toZ, wall.y + wall.h + radius)
        }
        z = toZ
    }
}
