package com.kengine.random

/**
 * Deterministic xorshift32 (13, 17, 5) for procedural generation.
 * A nonzero [state] captures the entire stream. Keep a separate instance
 * for each independent sequence and reuse it with [reset].
 */
class XorShift32(seed: Int = 1) {
    var state: Int = 1
        private set

    init {
        reset(seed)
    }

    /** Start a sequence or restore a saved state. Zero would produce only zeroes. */
    fun reset(seed: Int) {
        require(seed != 0)
        state = seed
    }

    fun nextInt(): Int {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return x
    }

    /**
     * Return a value in 0 until [bound], consuming exactly one draw, even for 1.
     * Reducing the high 31 bits by remainder preserves the sequence across
     * platforms. It can bias the distribution, especially for large bounds.
     */
    fun nextInt(bound: Int): Int {
        require(bound > 0)
        return (nextInt() ushr 1) % bound
    }
}
