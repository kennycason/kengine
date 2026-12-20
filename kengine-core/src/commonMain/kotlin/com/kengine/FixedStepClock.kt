package com.kengine

/**
 * Converts elapsed time to simulation ticks. Fractional ticks survive each
 * frame, including frames that hit the catch-up limit. Excess whole ticks
 * are discarded so a stalled host cannot build up an unbounded backlog.
 */
class FixedStepClock(val ticksPerSecond: Int, val maxTicksPerFrame: Int = 4) {
    init {
        require(ticksPerSecond > 0 && maxTicksPerFrame > 0)
    }

    var droppedTicks = 0L
        private set
    private var fraction = 0L

    fun advance(elapsedNanos: Long): Int {
        require(elapsedNanos >= 0 && elapsedNanos <= (Long.MAX_VALUE - fraction) / ticksPerSecond)
        // Keep the fractional part in billionths of a tick. Rounding a tick
        // to a whole number of nanoseconds would drift at rates such as 60 Hz.
        val total = fraction + elapsedNanos * ticksPerSecond
        val due = total / 1_000_000_000L
        fraction = total % 1_000_000_000L
        val ticks = minOf(due, maxTicksPerFrame.toLong()).toInt()
        droppedTicks += due - ticks
        return ticks
    }
}
