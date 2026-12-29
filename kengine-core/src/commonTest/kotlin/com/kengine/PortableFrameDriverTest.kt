package com.kengine

import com.kengine.audio.AudioContext
import com.kengine.audio.AudioCommandBuffer
import com.kengine.audio.PortableAudioSink
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.input.InputTrace
import com.kengine.render.RenderContext
import com.kengine.storage.PortableStorage
import kotlin.test.*

class PortableFrameDriverTest {
    @Test fun replayKeepsButtonEdgesAndAudioAtDifferentFrameRates() {
        val trace = InputTrace(60)
        val sample = InputState()
        repeat(60) { tick ->
            sample.set(InputButton.A, tick in 1..5 || tick == 22)
            sample.setLeftStick(tick, -tick)
            trace.record(sample)
        }
        class Probe : PortableGame, PortableAudioSink {
            var previous = false
            var tick = 0
            var x = 0
            var draws = 0
            var play = false
            val sounds = mutableListOf<Int>()
            override fun update(input: InputState) {
                val held = input.isPressed(InputButton.A)
                play = held && !previous
                previous = held
                tick++
                x += input.leftStickX
            }
            override fun audio(audio: AudioContext) { if (play) audio.playSound(tick) }
            override fun render(audio: AudioContext) {
                if (audio.commandCount > 0) sounds.add(audio.commandField(0, AudioCommandBuffer.FIELD_ASSET_ID))
            }
            override fun draw(render: RenderContext) {
                draws++
                render.drawText("X $x", x, 2, -1)
            }
            override fun cleanup() {}
        }
        fun runAt(times: List<Long>) {
            val game = Probe()
            val driver = PortableFrameDriver(game, sink = game)
            val clock = FixedStepClock(60)
            var last = 0L
            for (time in times) {
                driver.advance(clock, time - last) { trace.read(game.tick, it) }
                last = time
            }
            assertEquals(0L, clock.droppedTicks)
            assertEquals(60, game.tick)
            assertEquals(times.size, game.draws)
            assertEquals(listOf(2, 23), game.sounds)
            assertEquals("X 1770", driver.render.commandText(0))
        }
        for (fps in listOf(30, 60, 120)) runAt((1..fps).map { it * 1_000_000_000L / fps })
        runAt((1..40).map { it * 25_000_000L - (it % 2) * 23_000_000L })
    }

    @Test fun catchUpDropsWholeTicksAndKeepsTheRemainder() {
        val clock = FixedStepClock(60, maxTicksPerFrame = 3)
        assertEquals(3, clock.advance(1_010_000_000L))
        assertEquals(57L, clock.droppedTicks)
        assertEquals(0, clock.advance(0))
        assertEquals(1, clock.advance(7_000_000L))
        assertFailsWith<IllegalArgumentException> { clock.advance(-1) }
        assertFailsWith<IllegalArgumentException> { FixedStepClock(0) }
    }

    @Test fun boundedTraceCopiesButtonsAxesAndDisconnect() {
        val input = InputState()
        val trace = InputTrace(2)
        input.set(InputButton.DPAD_RIGHT)
        input.setLeftStick(500, -1000)
        assertTrue(trace.record(input))
        input.reset()
        assertTrue(trace.record(input))
        assertFalse(trace.record(input))
        trace.read(0, input)
        assertTrue(input.isPressed(InputButton.RIGHT))
        assertEquals(500, input.leftStickX)
        assertEquals(-1000, input.leftStickY)
        trace.read(1, input)
        assertEquals(0, input.mask)
        assertEquals(0, input.leftStickX)
        assertEquals(0, input.leftStickY)
        trace.clear()
        assertFailsWith<IllegalArgumentException> { trace.read(0, input) }
    }

    @Test fun reportsUnsupportedAndOverflowSeparatelyThenResets() {
        val render = RenderContext(1)
        render.beginFrame(320, 240, supportsWorld3D = false)
        render.drawWorld3D(1, 2, 3, 4, 5, 6)
        render.drawMesh3D(7, 8, 9, 10)
        render.clear(-1)
        render.clear(-1)
        assertEquals(1, render.commandCount)
        assertEquals(3, render.droppedCommandCount)
        assertEquals(2, render.unsupportedCommandCount)
        assertEquals(1, render.budget.peak)
        assertEquals(0, render.budget.remaining)
        assertEquals(3, render.budget.totalDropped)
        render.beginFrame(320, 240, supportsWorld3D = true)
        assertEquals(1, render.budget.remaining)
        render.drawWorld3D(1, 2, 3, 4, 5, 6)
        assertEquals(1, render.commandCount)
        assertEquals(0, render.unsupportedCommandCount)
        assertEquals(0, render.droppedCommandCount)
        assertEquals(3, render.budget.totalDropped)
    }

    @Test fun budgetsRetainAnEarlierOverflowAcrossCatchUpAndIdleFrames() {
        val game = object : PortableGame {
            var tick = 0
            override fun update(input: InputState) { tick++ }
            override fun audio(audio: AudioContext) {
                repeat(if (tick == 2) 5 else 1) { audio.playSound(1) }
            }
            override fun draw(render: RenderContext) {
                if (tick == 4) repeat(3) { render.clear(0) }
            }
            override fun cleanup() {}
        }
        val host = PortableFrameDriver(game, renderCapacity = 2, audioCapacity = 3)
        val clock = FixedStepClock(60)
        val sound = host.audio.budget
        val picture = host.render.budget
        assertEquals(4, host.advance(clock, 70_000_000L) {})
        assertEquals(1, sound.count)
        assertEquals(2, sound.remaining)
        assertEquals(0, sound.dropped)
        assertEquals(3, sound.peak)
        assertEquals(2, sound.totalDropped)
        assertEquals(2, picture.peak)
        assertEquals(1, picture.totalDropped)
        // Drawing again without a tick must not count the audio twice.
        assertEquals(0, host.advance(clock, 0) {})
        assertEquals(2, sound.totalDropped)
        assertEquals(2, picture.totalDropped)
        host.step(InputState())
        assertEquals(0, picture.count)
        assertEquals(2, picture.peak)
        assertEquals(2, picture.totalDropped)
        assertEquals(3, sound.peak)
    }

    @Test fun budgetsReflectActualBufferSizesAndIgnoreEmptyCommands() {
        val audio = AudioContext(0)
        val render = RenderContext(-1)
        audio.playSound(0)
        render.drawText("", 0, 0, -1)
        assertEquals(1, audio.budget.capacity)
        assertEquals(1, render.budget.capacity)
        assertEquals(1, audio.budget.remaining)
        assertEquals(0, render.budget.peak)
        audio.loopMusic(2)
        audio.stopMusic()
        assertEquals(1, audio.droppedCommandCount)
        audio.beginFrame()
        assertEquals(1, audio.budget.totalDropped)
        assertEquals(0, audio.droppedCommandCount)
        assertEquals(1, audio.budget.remaining)
    }

    @Test fun replayMatchesAllFieldsTextAudioAndStorage() {
        class Probe : PortableGame {
            lateinit var store: PortableStorage
            var x = 0
            override fun attachStorage(storage: PortableStorage) { store = storage }
            override fun update(input: InputState) {
                x += input.leftStickX
                if (input.isPressed(InputButton.A)) store.saveString("state", x.toString())
            }
            override fun audio(audio: AudioContext) {
                audio.playSound(1, x)
                audio.playSound(2)
            }
            override fun draw(render: RenderContext) {
                render.drawText("X $x", x, 7, -1, 3)
                render.drawSprite(8, x, 10, 11, 12, frame = x)
            }
            override fun cleanup() {}
        }
        val a = Probe()
        val b = Probe()
        val live = PortableFrameDriver(a, audioCapacity = 1)
        val replay = PortableFrameDriver(b, audioCapacity = 1)
        val trace = InputTrace(5)
        val input = InputState()
        for (tick in 0..4) {
            input.setLeftStick(tick * 10, 0)
            input.set(InputButton.A, tick == 2)
            trace.record(input)
            live.step(input)
            replay.step(trace, tick)
            assertEquals(a.x, b.x)
            assertEquals(2, replay.render.commandCount)
            assertEquals(1, replay.audio.commandCount)
            assertEquals(1, replay.audio.droppedCommandCount)
            for (i in 0..1) {
                assertEquals(live.render.commandText(i), replay.render.commandText(i))
                for (f in 0 until RenderContext.FIELD_COUNT)
                    assertEquals(live.render.commandField(i, f), replay.render.commandField(i, f))
            }
            for (f in 0 until AudioContext.FIELD_COUNT)
                assertEquals(live.audio.commandField(0, f), replay.audio.commandField(0, f))
        }
        assertEquals("30", b.store.loadString("state"))
    }
}
