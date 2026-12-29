package com.kengine.audio

/** Timing for one looping pattern. Give each song its own instance, even at the same tempo. */
class StepPattern(val ticksPerStep: Int, val stepsPerBar: Int, val barCount: Int) {
    init {
        require(ticksPerStep > 0 && stepsPerBar > 0 && barCount > 0)
        require(stepsPerBar <= Int.MAX_VALUE / ticksPerStep)
    }

    val ticksPerBar = ticksPerStep * stepsPerBar
}

/** One cursor per player. Advance once per audio tick, including catch-up ticks. */
class StepSequencer {
    private var current: StepPattern? = null
    var bar = 0
        private set
    var step = 0
        private set
    var tickInBar = 0
        private set
    private var tickInStep = 0
    val onStep: Boolean get() = tickInStep == 0

    /** The first tick of a new pattern lands on bar zero, step zero. */
    fun tick(pattern: StepPattern) {
        if (current !== pattern) {
            reset()
            current = pattern
            return
        }
        tickInBar++
        if (++tickInStep == pattern.ticksPerStep) {
            tickInStep = 0
            if (++step == pattern.stepsPerBar) {
                step = 0
                tickInBar = 0
                if (++bar == pattern.barCount) bar = 0
            }
        }
    }

    fun reset() {
        current = null
        bar = 0
        step = 0
        tickInStep = 0
        tickInBar = 0
    }
}
