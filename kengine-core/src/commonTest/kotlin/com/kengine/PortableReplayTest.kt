package com.kengine

import com.kengine.audio.AudioContext
import com.kengine.input.InputState
import com.kengine.render.RenderContext
import kotlin.test.*

class PortableReplayTest {
    private class Scene : PortableGame {
        var tick = 0
        var cleaned = false
        override fun update(input: InputState) { tick++ }
        override fun audio(audio: AudioContext) {
            if (tick == 1) repeat(2) { audio.playSound(1) }
        }
        override fun draw(render: RenderContext) { render.clear(0) }
        override fun cleanup() { cleaned = true }
    }

    private class Trace : PortableReplay<Scene>(Scene()) {
        override fun update(input: InputState) {
            game.update(input)
            if (game.tick == 5) fail()
        }
        override fun drawStatus(render: RenderContext) {
            render.drawText(if (failed) "FAIL" else "OK", 0, 0, -1)
        }
    }

    @Test fun reportsAudioOverflowEvenIfTheNextTickIsSilent() {
        val trace = Trace()
        val driver = PortableFrameDriver(trace, audioCapacity = 1)
        assertEquals(2, driver.advance(FixedStepClock(60), 34_000_000) {})
        assertEquals(0, driver.audio.droppedCommandCount)
        assertEquals(1, driver.audio.budget.totalDropped)
        assertEquals("FAIL", driver.render.commandText(1))
        trace.cleanup()
        assertTrue(trace.game.cleaned)
    }

    @Test fun countsTheLabelAndKeepsTheFailureOnTheNextFrame() {
        val trace = Trace()
        PortableFrameDriver(trace, renderCapacity = 1).step(InputState())
        assertTrue(trace.failed)
        val larger = RenderContext(2)
        larger.beginFrame(320, 240)
        trace.draw(larger)
        assertEquals("FAIL", larger.commandText(1))
    }

    @Test fun exactCapacitySucceedsAndMissedCheckpointsPersist() {
        val trace = Trace()
        val driver = PortableFrameDriver(trace, renderCapacity = 2, audioCapacity = 2)
        val input = InputState()
        repeat(4) { driver.step(input) }
        assertFalse(trace.failed)
        repeat(2) { driver.step(input) }
        assertEquals("FAIL", driver.render.commandText(1))
    }
}
