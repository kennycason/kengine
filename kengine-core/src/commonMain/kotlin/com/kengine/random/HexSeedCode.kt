package com.kengine.random

import kotlin.random.Random

/**
 * Fixed-width hexadecimal codes for sharing a game seed. Use one instance
 * per width. Eight digits use all bits of an Int, including its sign bit.
 */
class HexSeedCode(val digits: Int) {
    init {
        require(digits in 1..8)
    }

    val mask: Int = -1 ushr ((8 - digits) * 4)

    /** Add to the whole code, wrapping at either end. */
    fun step(value: Int, delta: Int): Int = (value + delta) and mask

    /** Change one digit with no carry. Index zero is the leftmost displayed digit. */
    fun stepDigit(value: Int, index: Int, delta: Int): Int {
        require(index in 0 until digits)
        val shift = (digits - 1 - index) * 4
        val digit = ((value ushr shift) + delta) and 15
        return (value and mask and (15 shl shift).inv()) or (digit shl shift)
    }

    /** Use one session roll. If it repeats the previous code, advance by one. */
    fun suggest(random: Random, previous: Int): Int {
        val roll = if (digits == 8) random.nextInt() else random.nextInt(mask + 1)
        return if (roll == previous) step(roll, 1) else roll
    }

    /** Accept one to [digits] hex digits, without a sign or prefix. */
    fun parse(text: String): Int {
        require(text.length in 1..digits)
        var value = 0
        for (ch in text) value = (value shl 4) or ch.digitToInt(16)
        return value
    }

    /** For tools and text export. Use RenderContext.drawHex in the frame loop. */
    fun format(value: Int): String = (value and mask).toUInt().toString(16).uppercase().padStart(digits, '0')
}
