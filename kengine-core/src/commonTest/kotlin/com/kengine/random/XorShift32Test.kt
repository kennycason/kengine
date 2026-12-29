package com.kengine.random

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class XorShift32Test {
    @Test fun rawSequenceUsesAllBitsAndLogicalRightShift() {
        val rng = XorShift32(1)
        val expected = intArrayOf(270369, 67634689, -1647531835, 307599695, -1896278063, 745495504)
        for (value in expected) {
            assertEquals(value, rng.nextInt())
            assertEquals(value, rng.state)
        }
        rng.reset(Int.MIN_VALUE)
        assertEquals(-2146942976, rng.nextInt())
    }

    @Test fun boundedSequenceConsumesOneDrawEvenForASingleChoice() {
        val rng = XorShift32(0x41c64e6d)
        val bounds = intArrayOf(12, 1, 2, 3, 7, 16, 1665, Int.MAX_VALUE)
        val expected = intArrayOf(8, 0, 0, 1, 4, 6, 331, 1143190872)
        for (i in bounds.indices) assertEquals(expected[i], rng.nextInt(bounds[i]))
        assertEquals(-2008585552, rng.state)
    }

    @Test fun restoringStateReplaysChoicesIndependentlyOfOtherStreams() {
        val world = XorShift32(-1)
        val effects = XorShift32(-1)
        world.nextInt()
        val checkpoint = world.state
        val choices = IntArray(128) { world.nextInt(37) }
        world.reset(checkpoint)
        for (choice in choices) {
            effects.nextInt()
            assertEquals(choice, world.nextInt(37))
        }
    }

    @Test fun invalidSeedsAndBoundsDoNotAdvanceTheStream() {
        assertFailsWith<IllegalArgumentException> { XorShift32(0) }
        val rng = XorShift32(42)
        assertFailsWith<IllegalArgumentException> { rng.reset(0) }
        assertFailsWith<IllegalArgumentException> { rng.nextInt(0) }
        assertFailsWith<IllegalArgumentException> { rng.nextInt(-1) }
        assertEquals(42, rng.state)
    }
}
