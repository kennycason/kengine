package com.kengine

/**
 * Live usage of one fixed-size command buffer. Render samples cover a draw,
 * audio samples cover one simulation tick, including each catch-up tick.
 * Peak usage and total drops span the lifetime of the buffer.
 */
class CommandBudget internal constructor(requestedCapacity: Int) {
    val capacity = requestedCapacity.coerceAtLeast(1)
    var count = 0
        private set
    var dropped = 0
        private set
    val remaining: Int get() = capacity - count

    private var previousPeak = 0
    /** Most slots used in a single sample, including the current one. */
    val peak: Int get() = maxOf(previousPeak, count)

    /** Includes unsupported draw commands. Saturates on very long runs. */
    var totalDropped = 0
        private set

    internal fun beginSample() {
        previousPeak = peak
        count = 0
        dropped = 0
    }

    internal fun reserve(): Int {
        if (count < capacity) return count++
        reject()
        return -1
    }

    internal fun reject() {
        dropped++
        if (totalDropped < Int.MAX_VALUE) totalDropped++
    }
}
