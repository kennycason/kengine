package com.kengine.input

/**
 * Repeat a signed menu step in simulation ticks. Pass zero on release or
 * when the control loses focus. Each new nonzero value fires immediately.
 */
class InputRepeat(private val delayTicks: Int, private val intervalTicks: Int) {
    init {
        require(delayTicks > 0 && intervalTicks > 0)
    }

    private var held = 0
    private var remaining = 0

    fun reset() {
        held = 0
        remaining = 0
    }

    fun update(value: Int): Int {
        if (value != held) {
            held = value
            remaining = delayTicks
            return value
        }
        if (value == 0 || --remaining > 0) return 0
        remaining = intervalTicks
        return value
    }
}
