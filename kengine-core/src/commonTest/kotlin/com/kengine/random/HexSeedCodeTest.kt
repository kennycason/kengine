package com.kengine.random

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HexSeedCodeTest {
    private val codes = HexSeedCode(6)

    @Test fun exportAndEntryPreserveLeadingZeroesAndTheSignBit() {
        assertEquals("000000", codes.format(0))
        assertEquals("000ABC", codes.format(codes.parse("aBc")))
        assertEquals(0x1af142, codes.parse("1AF142"))
        assertEquals("FFFFFF", codes.format(-1))
        val full = HexSeedCode(8)
        assertEquals(Int.MIN_VALUE, full.parse("80000000"))
        assertEquals("FFFFFFFF", full.format(-1))
        for (width in 1..8) {
            val code = HexSeedCode(width)
            for (value in intArrayOf(0, 42, Int.MAX_VALUE, Int.MIN_VALUE, -1)) {
                val text = code.format(value)
                assertEquals(width, text.length)
                assertEquals(value and code.mask, code.parse(text))
            }
        }
    }

    @Test fun changingOneDigitNeverCarriesIntoItsNeighbors() {
        assertEquals(0x001234, codes.stepDigit(0xf01234, 0, 1))
        assertEquals(0xff1234, codes.stepDigit(0xf01234, 1, -1))
        assertEquals(0x123450, codes.stepDigit(0x12345f, 5, 1))
        assertEquals(0x12345f, codes.stepDigit(0x12345f, 5, -16))
        assertEquals(Int.MIN_VALUE, HexSeedCode(8).stepDigit(0, 0, 8))
    }

    @Test fun wholeCodeWrapsInEitherDirection() {
        assertEquals(0, codes.step(0xffffff, 1))
        assertEquals(0xffffff, codes.step(0, -1))
        assertEquals(98, codes.step(0xfffffe, 100))
        assertEquals(0xfffffe, codes.step(98, -100))
        assertEquals(0, HexSeedCode(8).step(-1, 1))
    }

    @Test fun aRepeatWrapsWithoutDrawingAgain() {
        val rolls = object : Random() {
            var draws = 0
            override fun nextBits(bitCount: Int): Int {
                draws++
                return -1 ushr (32 - bitCount)
            }
        }
        assertEquals(0, codes.suggest(rolls, 0xffffff))
        assertEquals(1, rolls.draws)
        assertEquals(0xffffff, codes.suggest(rolls, 0))
        assertEquals(-1, HexSeedCode(8).suggest(rolls, 0))
        assertEquals(3, rolls.draws)
    }

    @Test fun rejectsBadWidthsCodesAndDigitPositions() {
        assertFailsWith<IllegalArgumentException> { HexSeedCode(0) }
        assertFailsWith<IllegalArgumentException> { HexSeedCode(9) }
        for (text in listOf("", "-1", "+1", "0x12", "1G", "0000000", " 1")) {
            assertFailsWith<IllegalArgumentException> { codes.parse(text) }
        }
        assertFailsWith<IllegalArgumentException> { codes.stepDigit(1, -1, 1) }
        assertFailsWith<IllegalArgumentException> { codes.stepDigit(1, 6, 1) }
    }
}
