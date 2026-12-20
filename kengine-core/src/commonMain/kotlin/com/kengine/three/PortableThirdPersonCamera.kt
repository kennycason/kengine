package com.kengine.three

import kotlin.math.abs

/**
 * Fixed-tick follow camera for drawWorld3D. One turn is 1024 units, yaw
 * 512 looks north (-Z), 256 looks east (+X). Supply the ground height
 * as the target Y to keep the horizon steady during a jump.
 *
 * Coordinates and distances are in signed 16-bit world units. The camera
 * reuses its clipping state, so use it on the simulation thread.
 */
class PortableThirdPersonCamera(
    private val distance: Int,
    private val height: Int,
    val pitch: Int,
    private val smoothing: Int = 4
) {
    private var focusX = 0
    private var focusY = 0
    private var focusZ = 0
    private var forwardX = 0
    private var forwardZ = -SCALE

    var yaw = 512
        set(value) {
            if (field == (value and 1023)) return
            field = value and 1023
            forwardX = sine(field)
            forwardZ = sine(field + 256)
        }

    val x get() = focusX - worldX(0, distance)
    val y get() = focusY + height
    val z get() = focusZ - worldZ(0, distance)

    init {
        require(distance > 0 && smoothing > 0 && pitch in -255..255)
    }

    fun snap(x: Int, y: Int, z: Int) {
        focusX = x
        focusY = y
        focusZ = z
    }

    fun follow(x: Int, y: Int, z: Int) {
        focusX = approach(focusX, x)
        focusY = approach(focusY, y)
        focusZ = approach(focusZ, z)
    }

    private fun approach(from: Int, to: Int): Int {
        val delta = to - from
        return from + if (abs(delta) < smoothing) delta.compareTo(0) else delta / smoothing
    }

    /** Rotate screen-right and forward displacement into the ground plane. */
    fun worldX(right: Int, forward: Int): Int = rounded(forward * forwardX - right * forwardZ)
    fun worldZ(right: Int, forward: Int): Int = rounded(forward * forwardZ + right * forwardX)

    private fun rounded(value: Int): Int =
        (value + if (value < 0) -SCALE / 2 else SCALE / 2) / SCALE

    // Bhaskara I over a half-turn, as in the N64 fixed-point demos.
    private fun sine(angle: Int): Int {
        val t = angle and 511
        val product = t * (512 - t)
        val denominator = 81920 - product / 4
        val magnitude = (product * SCALE + denominator / 2) / denominator
        return if (angle and 512 == 0) magnitude else -magnitude
    }

    private var near = 0
    private var far = 0

    /** Test the whole vertical subject, from [targetY] to [targetY] + [targetHeight]. */
    fun obstructed(
        targetX: Int, targetY: Int, targetZ: Int, box: SolidBox3D, targetHeight: Int = 0
    ): Boolean = obstructed(
        targetX, targetY, targetZ, box.minX, box.minY, box.minZ,
        box.maxX, box.maxY, box.maxZ, targetHeight
    )

    /** Zero height checks a single segment from the subject to the eye. */
    fun obstructed(
        targetX: Int, targetY: Int, targetZ: Int,
        minX: Int, minY: Int, minZ: Int,
        maxX: Int, maxY: Int, maxZ: Int,
        targetHeight: Int = 0
    ): Boolean {
        near = 0
        far = SCALE
        if (!clip(targetX, x, minX, maxX) || !clip(targetZ, z, minZ, maxZ)) return false
        if (targetHeight == 0) return clip(targetY, y, minY, maxY)
        // The eye and the upright target form a triangle. Across the clipped
        // X/Z interval its bottom and top each reach an extreme at an end.
        val head = targetY + targetHeight
        val lowest = (y - targetY) * if (y >= targetY) near else far
        val highest = (y - head) * if (y >= head) far else near
        return lowest <= (maxY - targetY) * SCALE && highest >= (minY - head) * SCALE
    }

    private fun clip(start: Int, end: Int, low: Int, high: Int): Boolean {
        if (maxOf(start, end) < low || minOf(start, end) > high) return false
        if (start == end) return true
        val a = (low - start) * SCALE / (end - start)
        val b = (high - start) * SCALE / (end - start)
        near = maxOf(near, minOf(a, b))
        far = minOf(far, maxOf(a, b))
        return near <= far
    }

    private companion object {
        const val SCALE = 4096
    }
}
