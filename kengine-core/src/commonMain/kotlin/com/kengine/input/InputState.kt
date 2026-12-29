package com.kengine.input

class InputState(initialMask: Int = 0) {
    var mask: Int = initialMask
        private set

    /** Normalized horizontal position of the primary stick in [-1000, 1000]. */
    var leftStickX: Int = 0
        private set

    /** Normalized vertical position in [-1000, 1000]. Positive means up / forward. */
    var leftStickY: Int = 0
        private set

    fun reset() {
        mask = 0
        leftStickX = 0
        leftStickY = 0
    }

    fun set(button: InputButton, pressed: Boolean = true) {
        val bit = bitFor(button)
        mask = if (pressed) {
            mask or bit
        } else {
            mask and bit.inv()
        }
    }

    fun setMask(mask: Int) {
        this.mask = mask
    }

    fun setLeftStick(x: Int, y: Int) {
        leftStickX = x.coerceIn(-ANALOG_AXIS_MAX, ANALOG_AXIS_MAX)
        leftStickY = y.coerceIn(-ANALOG_AXIS_MAX, ANALOG_AXIS_MAX)
    }

    fun copyFrom(other: InputState) {
        mask = other.mask
        leftStickX = other.leftStickX
        leftStickY = other.leftStickY
    }

    fun isPressed(button: InputButton): Boolean {
        return (mask and bitFor(button)) != 0
    }

    fun axis(negative: InputButton, positive: InputButton): Int {
        var value = 0
        if (isPressed(negative)) value -= 1
        if (isPressed(positive)) value += 1
        return value
    }

    /** Prefer a deliberate stick movement. At or below the threshold use the digital axis. */
    fun horizontalDirection(stickThreshold: Int): Int {
        require(stickThreshold in 0..ANALOG_AXIS_MAX)
        return when {
            leftStickX > stickThreshold -> 1
            leftStickX < -stickThreshold -> -1
            else -> axis(InputButton.LEFT, InputButton.RIGHT)
        }
    }

    /** Test a single direction. Opposite digital directions can both be held. */
    fun isDirectionPressed(direction: InputButton, stickThreshold: Int): Boolean =
        stickBeyond(direction, stickThreshold) || isPressed(direction)

    internal fun stickBeyond(direction: InputButton, threshold: Int): Boolean {
        require(threshold in 0..ANALOG_AXIS_MAX)
        return when (direction) {
            InputButton.LEFT, InputButton.DPAD_LEFT -> leftStickX < -threshold
            InputButton.RIGHT, InputButton.DPAD_RIGHT -> leftStickX > threshold
            InputButton.UP, InputButton.DPAD_UP -> leftStickY > threshold
            InputButton.DOWN, InputButton.DPAD_DOWN -> leftStickY < -threshold
            else -> throw IllegalArgumentException("Expected a directional button")
        }
    }

    /** Compare with a squared radius before computing a unit direction. */
    val leftStickMagnitudeSquared: Int get() = leftStickX * leftStickX + leftStickY * leftStickY

    /** Integer length, rounded down. A diagonal can exceed [ANALOG_AXIS_MAX]. */
    val leftStickMagnitude: Int
        get() {
            val square = leftStickMagnitudeSquared
            var low = 0
            var high = 2 * ANALOG_AXIS_MAX
            while (high - low > 1) {
                val mid = (low + high) / 2
                if (mid * mid <= square) low = mid else high = mid
            }
            return low
        }

    companion object {
        const val ANALOG_AXIS_MAX = 1000

        fun bitFor(button: InputButton): Int {
            return when (button) {
                InputButton.LEFT,
                InputButton.DPAD_LEFT -> 1
                InputButton.RIGHT,
                InputButton.DPAD_RIGHT -> 1 shl 1
                InputButton.UP,
                InputButton.DPAD_UP -> 1 shl 2
                InputButton.DOWN,
                InputButton.DPAD_DOWN -> 1 shl 3
                InputButton.A -> 1 shl 4
                InputButton.B -> 1 shl 5
                InputButton.START -> 1 shl 6
                InputButton.X,
                InputButton.C_UP -> 1 shl 7
                InputButton.Y,
                InputButton.C_DOWN -> 1 shl 8
                InputButton.L -> 1 shl 9
                InputButton.R -> 1 shl 10
                InputButton.SELECT,
                InputButton.Z -> 1 shl 11
                InputButton.C_LEFT -> 1 shl 12
                InputButton.C_RIGHT -> 1 shl 13
            }
        }
    }
}
