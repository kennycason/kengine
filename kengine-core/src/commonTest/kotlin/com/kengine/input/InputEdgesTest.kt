package com.kengine.input

import com.kengine.FixedStepClock
import com.kengine.PortableFrameDriver
import com.kengine.PortableGame
import com.kengine.render.RenderContext
import kotlin.test.*

class InputEdgesTest {
    @Test fun copiesReusedSamplesAndReportsTransitionsWithoutConsumingThem() {
        val input = InputState()
        val edges = InputEdges()
        input.set(InputButton.Z)
        input.set(InputButton.C_UP)
        edges.update(input)
        input.reset()
        assertTrue(edges.justPressed(InputButton.SELECT))
        assertTrue(edges.justPressed(InputButton.Z))
        assertTrue(edges.isHeld(InputButton.X))
        input.set(InputButton.Z)
        input.set(InputButton.R)
        edges.update(input)
        assertTrue(edges.justReleased(InputButton.C_UP))
        assertFalse(edges.justPressed(InputButton.Z))
        assertTrue(edges.isHeld(InputButton.Z))
        assertTrue(edges.justPressed(InputButton.R))
        edges.reset()
        assertFalse(edges.isHeld(InputButton.R))
        edges.update(input)
        assertTrue(edges.justPressed(InputButton.R))
    }

    @Test fun analogFlicksCrossTheirOwnThresholdWithTheDigitalDirectionAlreadyHeld() {
        val edges = InputEdges()
        val input = InputState()
        input.set(InputButton.DPAD_UP)
        for (y in intArrayOf(650, 651, 900, 650, 651)) {
            input.setLeftStick(-y, y)
            edges.update(input)
            assertEquals(y == 651, edges.justTilted(InputButton.UP, 650))
            assertEquals(y == 651, edges.justTilted(InputButton.DPAD_LEFT, 650))
            assertFalse(edges.justTilted(InputButton.RIGHT, 650))
            if (y == 651) assertFalse(edges.justPressed(InputButton.UP))
        }
        input.setLeftStick(300, -400)
        edges.update(input)
        assertTrue(edges.justTilted(InputButton.DOWN, 399))
        assertFalse(edges.justTilted(InputButton.DOWN, 400))
        assertFailsWith<IllegalArgumentException> { edges.justTilted(InputButton.B, 100) }
    }

    @Test fun directionalFallbackAndIntegerLengthPreserveShallowAngles() {
        val input = InputState()
        assertEquals(0, input.leftStickMagnitude)
        input.set(InputButton.LEFT)
        input.setLeftStick(300, -400)
        assertEquals(-1, input.horizontalDirection(300))
        assertFalse(input.isDirectionPressed(InputButton.DOWN, 400))
        assertEquals(250000, input.leftStickMagnitudeSquared)
        assertEquals(500, input.leftStickMagnitude)
        input.setLeftStick(301, -401)
        assertEquals(1, input.horizontalDirection(300))
        assertTrue(input.isDirectionPressed(InputButton.DOWN, 400))
        input.set(InputButton.RIGHT)
        input.setLeftStick(0, 0)
        assertEquals(0, input.horizontalDirection(300))
        assertTrue(input.isDirectionPressed(InputButton.LEFT, 400))
        assertTrue(input.isDirectionPressed(InputButton.RIGHT, 400))
        input.setLeftStick(-1000, 12)
        assertEquals(-1, input.horizontalDirection(300))
        assertEquals(1000, input.leftStickMagnitude)
        input.setLeftStick(-2000, 2000)
        assertEquals(1414, input.leftStickMagnitude)
    }

    @Test fun samePollAcrossCatchUpTicksTriggersOnePressAndNoDrawOnlyRepeats() {
        val edges = InputEdges()
        val repeat = InputRepeat(delayTicks = 3, intervalTicks = 2)
        val presses = mutableListOf<Int>()
        val steps = mutableListOf<Int>()
        val game = object : PortableGame {
            var tick = 0
            override fun update(input: InputState) {
                edges.update(input)
                if (edges.justPressed(InputButton.A)) presses.add(tick)
                if (repeat.update(input.axis(InputButton.LEFT, InputButton.RIGHT)) != 0) steps.add(tick)
                tick++
            }
            override fun draw(render: RenderContext) {}
            override fun cleanup() {}
        }
        val driver = PortableFrameDriver(game)
        val clock = FixedStepClock(60)
        for (elapsed in longArrayOf(70_000_000, 0, 34_000_000)) {
            driver.advance(clock, elapsed) {
                it.set(InputButton.A)
                it.set(InputButton.RIGHT)
            }
        }
        assertEquals(listOf(0), presses)
        assertEquals(listOf(0, 3, 5), steps)
    }

    @Test fun repeatRestartsForNewValuesReleaseAndFocusChanges() {
        val repeat = InputRepeat(delayTicks = 3, intervalTicks = 1)
        val values = listOf(1, 1, 100, 100, 100, 100, 100, -100, 0, -100)
        assertEquals(listOf(1, 0, 100, 0, 0, 100, 100, -100, 0, -100), values.map(repeat::update))
        repeat.reset()
        assertEquals(-100, repeat.update(-100))
        assertFailsWith<IllegalArgumentException> { InputRepeat(0, 1) }
        assertFailsWith<IllegalArgumentException> { InputRepeat(5, 0) }
    }
}
