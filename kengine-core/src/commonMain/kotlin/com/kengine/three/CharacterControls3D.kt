package com.kengine.three

import com.kengine.input.InputButton
import com.kengine.input.InputState
import kotlin.math.abs

/** Reusable camera-relative movement. Turn the camera first, then pass [dx] and [dz] to the motor. */
class CharacterControls3D(private val speed: Int = 5) {
    var dx = 0
        private set
    var dz = 0
        private set

    init {
        require(speed in 1..32767)
    }

    fun read(input: InputState, camera: PortableThirdPersonCamera) {
        val right = axis(input.leftStickX, input.axis(InputButton.LEFT, InputButton.RIGHT))
        val forward = axis(input.leftStickY, input.axis(InputButton.DOWN, InputButton.UP))
        val x = camera.worldX(right, forward)
        val z = camera.worldZ(right, forward)
        // Clip to the integer speed circle. Preserve symmetry on diagonals.
        val major = maxOf(abs(x), abs(z))
        var minor = minOf(speed, abs(x), abs(z))
        val limit = speed * speed
        var high = minOf(major, speed)
        if (high * high + minor * minor > limit) {
            var low = 0
            while (low + 1 < high) {
                val mid = (low + high) / 2
                val other = minOf(minor, mid)
                if (mid * mid + other * other <= limit) low = mid else high = mid
            }
            high = maxOf(1, low)
            minor = minOf(minor, low)
        }
        dx = x.compareTo(0) * if (abs(x) >= abs(z)) high else minor
        dz = z.compareTo(0) * if (abs(z) > abs(x)) high else minor
    }

    private fun axis(stick: Int, digital: Int): Int {
        val strength = (abs(stick) * speed + InputState.ANALOG_AXIS_MAX / 2) / InputState.ANALOG_AXIS_MAX
        return if (strength == 0) digital * speed else strength * stick.compareTo(0)
    }
}
