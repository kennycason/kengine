package com.kengine.render

import kotlin.math.abs

private const val CELL = 6
private val digits = arrayOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "A", "B", "C", "D", "E", "F")

/**
 * Advance of a single ASCII label, including the last cell's trailing pixel.
 * Spaces occupy a full cell on N64. Use spaceWidth = 4 for SDL and Switch.
 */
fun textWidth(text: String, scale: Int = 1, spaceWidth: Int = CELL): Int {
    if (scale <= 0) return 0
    var width = text.length * CELL
    if (spaceWidth != CELL) {
        for (ch in text) if (ch == ' ') width += spaceWidth - CELL
    }
    return width * scale
}

/** Center a single label on [centerX] using the advances from [textWidth]. */
fun RenderContext.drawCenteredText(
    text: String, centerX: Int, y: Int, color: Int, scale: Int = 1, spaceWidth: Int = CELL
) {
    drawText(text, centerX - textWidth(text, scale, spaceWidth) / 2, y, color, scale)
}

/** Align a single label to the exclusive [right] edge. */
fun RenderContext.drawRightAlignedText(
    text: String, right: Int, y: Int, color: Int, scale: Int = 1, spaceWidth: Int = CELL
) {
    drawText(text, right - textWidth(text, scale, spaceWidth), y, color, scale)
}

/** Draw a signed integer left to right, ending at [right] exclusive. One command per glyph. */
fun RenderContext.drawDecimalRight(value: Int, right: Int, y: Int, color: Int, scale: Int = 1) {
    val step = CELL * scale
    var x = right - step
    var divisor = 1
    var remaining = value / 10
    while (remaining != 0) {
        divisor *= 10
        x -= step
        remaining /= 10
    }
    if (value < 0) drawText("-", x - step, y, color, scale)
    while (divisor > 0) {
        // Only negate single digits so Int.MIN_VALUE is representable.
        drawText(digits[abs(value / divisor % 10)], x, y, color, scale)
        x += step
        divisor /= 10
    }
}

/** Draw the low [digitCount] hex digits, zero padded. [advance] is in unscaled pixels. */
fun RenderContext.drawHex(
    value: Int, x: Int, y: Int, color: Int, digitCount: Int = 8, scale: Int = 1, advance: Int = CELL
) {
    require(digitCount in 1..8)
    var u = x
    var shift = (digitCount - 1) * 4
    while (shift >= 0) {
        drawText(digits[(value ushr shift) and 15], u, y, color, scale)
        u += advance * scale
        shift -= 4
    }
}

private const val SEPARATOR = CELL / 2
private const val CLOCK_WIDTH = 6 * CELL + 2 * SEPARATOR

private fun hourWidth(hours: Int): Int {
    var remaining = hours
    var width = 0
    while (remaining > 0) {
        width += CELL
        remaining /= 10
    }
    return width
}

/** Pixel advance of [drawElapsedTime], including the hour field when present. */
fun elapsedTimeWidth(ticks: Int, scale: Int = 1, ticksPerSecond: Int = 60): Int {
    require(ticksPerSecond > 0)
    val hours = ticks / ticksPerSecond / 3600
    val prefix = if (hours > 0) hourWidth(hours) + SEPARATOR else 0
    return (prefix + CLOCK_WIDTH) * scale.coerceAtLeast(0)
}

private fun RenderContext.drawPair(value: Int, x: Int, y: Int, color: Int, scale: Int) {
    drawText(digits[value / 10], x, y, color, scale)
    drawText(digits[value % 10], x + CELL * scale, y, color, scale)
}

/**
 * Draw MM:SS.hh or H:MM:SS.hh, truncating elapsed ticks to hundredths.
 * Negative ticks display zero. Separators and hundredths use [accentColor].
 * Each glyph uses one text command and a shared string.
 */
fun RenderContext.drawElapsedTime(
    ticks: Int, x: Int, y: Int, color: Int, scale: Int = 1, accentColor: Int = color, ticksPerSecond: Int = 60
) {
    require(ticksPerSecond > 0)
    val elapsed = ticks.coerceAtLeast(0)
    val seconds = elapsed / ticksPerSecond
    val hours = seconds / 3600
    val remainder = elapsed % ticksPerSecond
    val hundredths = if (remainder <= Int.MAX_VALUE / 100) remainder * 100 / ticksPerSecond
        else (remainder * 100L / ticksPerSecond).toInt()
    var u = x
    // Center punctuation in a half cell by moving its glyph one pixel left.
    if (hours > 0) {
        u += hourWidth(hours) * scale
        drawDecimalRight(hours, u, y, color, scale)
        drawText(":", u - scale, y, accentColor, scale)
        u += SEPARATOR * scale
    }
    drawPair(seconds / 60 % 60, u, y, color, scale)
    u += 2 * CELL * scale
    drawText(":", u - scale, y, accentColor, scale)
    u += SEPARATOR * scale
    drawPair(seconds % 60, u, y, color, scale)
    u += 2 * CELL * scale
    drawText(".", u - scale, y, accentColor, scale)
    drawPair(hundredths, u + SEPARATOR * scale, y, accentColor, scale)
}
