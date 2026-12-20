package com.kengine.input

/** Fixed-capacity recording. The index is the simulation tick, starting at zero. */
class InputTrace(val capacity: Int) {
    init { require(capacity in 1..Int.MAX_VALUE / 3) }

    private val samples = IntArray(capacity * 3)
    var size: Int = 0
        private set

    /** Returns false at capacity. A full trace keeps its original tick numbers. */
    fun record(input: InputState): Boolean {
        if (size == capacity) return false
        val i = size * 3
        samples[i] = input.mask
        samples[i + 1] = input.leftStickX
        samples[i + 2] = input.leftStickY
        size++
        return true
    }

    fun read(tick: Int, into: InputState) {
        require(tick in 0 until size)
        val i = tick * 3
        into.setMask(samples[i])
        into.setLeftStick(samples[i + 1], samples[i + 2])
    }

    fun clear() {
        size = 0
    }
}
