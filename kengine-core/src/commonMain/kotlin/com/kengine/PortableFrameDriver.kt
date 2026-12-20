package com.kengine

import com.kengine.audio.AudioContext
import com.kengine.audio.PortableAudioSink
import com.kengine.input.InputState
import com.kengine.input.InputTrace
import com.kengine.render.RenderContext
import com.kengine.storage.InMemoryPortableStorage
import com.kengine.storage.PortableStorage

/**
 * Headless host for deterministic tests and replays. Inspect the reused buffers
 * before the next step. The caller owns cleanup.
 */
class PortableFrameDriver(
    private val game: PortableGame,
    private val width: Int = 320,
    private val height: Int = 240,
    private val supportsWorld3D: Boolean = false,
    renderCapacity: Int = 256,
    audioCapacity: Int = 32,
    storage: PortableStorage = InMemoryPortableStorage(),
    private val sink: PortableAudioSink = PortableAudioSink.NoOp
) {
    val render = RenderContext(renderCapacity)
    val audio = AudioContext(audioCapacity)
    private val sample = InputState()

    init { game.attachStorage(storage) }

    fun step(trace: InputTrace, tick: Int) {
        trace.read(tick, sample)
        step(sample)
    }

    fun step(input: InputState) {
        update(input)
        draw()
    }

    /**
     * Read input and submit audio once per simulation tick, then draw once
     * even if no tick was due. Returns the number of samples consumed.
     * The sink sees all audio events. The audio buffer holds the last tick.
     */
    fun advance(clock: FixedStepClock, elapsedNanos: Long, readInput: (InputState) -> Unit): Int {
        val ticks = clock.advance(elapsedNanos)
        repeat(ticks) {
            sample.reset()
            readInput(sample)
            update(sample)
        }
        draw()
        return ticks
    }

    private fun update(input: InputState) {
        game.update(input)
        audio.beginFrame()
        game.audio(audio)
        sink.render(audio)
    }

    private fun draw() {
        render.beginFrame(width, height, supportsWorld3D)
        game.draw(render)
    }
}
