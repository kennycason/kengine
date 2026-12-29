package com.kengine.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HudTest {
    private val render = RenderContext()

    private fun checkText(text: String, x: Int, y: Int, scale: Int, step: Int = 6) {
        assertEquals(text.length, render.commandCount)
        for (i in text.indices) {
            assertEquals(text[i].toString(), render.commandText(i))
            assertEquals(RenderCommandType.DRAW_TEXT, render.commandField(i, RenderCommandBuffer.FIELD_TYPE))
            assertEquals(x + i * step * scale, render.commandField(i, RenderCommandBuffer.FIELD_X))
            assertEquals(y, render.commandField(i, RenderCommandBuffer.FIELD_Y))
            assertEquals(scale, render.commandField(i, RenderCommandBuffer.FIELD_WIDTH))
        }
    }

    @Test
    fun labelPositionsUseTheRequestedAnchorAndSpaceAdvance() {
        render.beginFrame(640, 480)
        assertEquals(36, textWidth("A B", 2))
        assertEquals(32, textWidth("A B", 2, spaceWidth = 4))
        render.drawCenteredText("A B", 100, 13, 7, 2)
        render.drawRightAlignedText("A B", 100, 13, 7, 2, spaceWidth = 4)
        render.drawCenteredText("", 80, 13, 7)
        render.drawCenteredText("A", 80, 13, 7, 0)
        assertEquals(2, render.commandCount)
        assertEquals(82, render.commandField(0, RenderCommandBuffer.FIELD_X))
        assertEquals(68, render.commandField(1, RenderCommandBuffer.FIELD_X))
        assertEquals("A B", render.commandText(1))
    }

    @Test
    fun decimalUsesTheExclusiveEdgeAndHandlesTheFullSignedRange() {
        for (value in listOf(0, 9, 10, 99, 100, 9999, -1, Int.MIN_VALUE, Int.MAX_VALUE)) {
            render.beginFrame(320, 240)
            render.drawDecimalRight(value, 261, 119, 7, 2)
            val text = value.toString()
            checkText(text, 261 - text.length * 12, 119, 2)
        }
    }

    @Test
    fun hexKeepsLowDigitsAndLeadingZeroes() {
        render.drawHex(0x7f000abc, 7, 8, 5, digitCount = 6, scale = 2, advance = 7)
        checkText("000ABC", 7, 8, 2, 7)
        render.beginFrame(320, 240)
        render.drawHex(-2, 16, 25, 5)
        checkText("FFFFFFFE", 16, 25, 1)
        assertFailsWith<IllegalArgumentException> { render.drawHex(0, 0, 0, 0, digitCount = 9) }
        assertFailsWith<IllegalArgumentException> { render.drawHex(0, 0, 0, 0, digitCount = 0) }
    }

    @Test
    fun clockUsesHalfCellsAndAccentsAtBothScales() {
        val ticks = (10 * 3600 + 63) * 60 + 26
        val positions = listOf(0, 6, 11, 15, 21, 26, 30, 36, 41, 45, 51)
        for (scale in 1..2) {
            render.beginFrame(320, 240)
            render.drawElapsedTime(ticks, 54, 119, 7, scale, accentColor = 3)
            assertEquals("10:01:03.43", (0 until render.commandCount).joinToString("") { render.commandText(it) })
            assertEquals(57 * scale, elapsedTimeWidth(ticks, scale))
            for (i in positions.indices) {
                assertEquals(54 + scale * positions[i], render.commandField(i, RenderCommandBuffer.FIELD_X))
                assertEquals(119, render.commandField(i, RenderCommandBuffer.FIELD_Y))
                val accent = i == 2 || i == 5 || i >= 8
                assertEquals(if (accent) 3 else 7, render.commandField(i, RenderCommandBuffer.FIELD_COLOR))
            }
        }
    }

    @Test
    fun clockTruncatesAtTickBoundariesAndAddsHoursOnlyWhenNeeded() {
        fun check(ticks: Int, expected: String, width: Int, rate: Int = 60) {
            render.beginFrame(320, 240)
            render.drawElapsedTime(ticks, 0, 0, 5, ticksPerSecond = rate)
            assertEquals(expected, (0 until render.commandCount).joinToString("") { render.commandText(it) })
            assertEquals(width, elapsedTimeWidth(ticks, ticksPerSecond = rate))
            assertEquals(width, render.commandField(render.commandCount - 1, RenderCommandBuffer.FIELD_X) + 6)
        }
        check(-1, "00:00.00", 42)
        check(1, "00:00.01", 42)
        check(3599, "00:59.98", 42)
        check(3600, "01:00.00", 42)
        check(215999, "59:59.98", 42)
        check(216000, "1:00:00.00", 51)
        check(3600 * 50 + 1, "1:00:00.02", 51, 50)
        check(Int.MAX_VALUE, "9942:03:14.11", 69)
        check(Int.MAX_VALUE - 1, "00:00.99", 42, Int.MAX_VALUE)
        assertFailsWith<IllegalArgumentException> { elapsedTimeWidth(0, ticksPerSecond = 0) }
        assertFailsWith<IllegalArgumentException> { render.drawElapsedTime(0, 0, 0, 5, ticksPerSecond = -1) }
    }

    @Test
    fun eachGlyphUsesAnOrdinaryCommandSlot() {
        val small = RenderContext(3)
        small.drawElapsedTime(0, 0, 0, 5)
        assertEquals(3, small.commandCount)
        assertEquals(":", small.commandText(2))
        assertEquals(5, small.droppedCommandCount)
    }

    @Test
    fun starsAndSparksKeepTheirLayerOrderAndPixelExtents() {
        render.drawStar(10, 20, 4, 7)
        render.drawSpark(10, 20, 4, 8)
        fun check(index: Int, vararg fields: Int) {
            assertEquals(fields.toList(), (0 until RenderContext.FIELD_COUNT).map { render.commandField(index, it) })
        }
        assertEquals(5, render.commandCount)
        check(0, RenderCommandType.DRAW_TRIANGLE, 10, 16, 8, 20, 7, 12, 20)
        check(1, RenderCommandType.DRAW_TRIANGLE, 8, 20, 12, 20, 7, 10, 24)
        check(2, RenderCommandType.FILL_RECT, 6, 20, 9, 1, 7, 0, 0)
        check(3, RenderCommandType.FILL_RECT, 6, 20, 9, 1, 8, 0, 0)
        check(4, RenderCommandType.FILL_RECT, 10, 15, 1, 11, 8, 0, 0)
    }
}
