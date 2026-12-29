package com.kengine

import com.kengine.audio.AudioContext
import com.kengine.input.InputState
import com.kengine.render.RenderContext

/**
 * A diagnostic entry point with game-specific controls and checkpoints.
 * Implement [update] to drive [game] and call [fail] on a missed checkpoint.
 * A failure stays visible across subsequent ticks and replay laps.
 */
abstract class PortableReplay<T : PortableGame>(val game: T) : PortableGame by game {
    var failed: Boolean = false
        private set

    protected fun fail() { failed = true }

    abstract override fun update(input: InputState)

    final override fun audio(audio: AudioContext) {
        game.audio(audio)
        if (audio.droppedCommandCount != 0) fail()
    }

    final override fun draw(render: RenderContext) {
        game.draw(render)
        if (render.droppedCommandCount != 0) fail()
        drawStatus(render)
        // The status itself uses slots in the same buffer.
        if (render.droppedCommandCount != 0) fail()
    }

    protected open fun drawStatus(render: RenderContext) {}
}
