package dev.example.court

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.input.InputTrace
import com.kengine.render.RenderContext

internal var replayOffset = 0

/** Test-only entry point for the generated Sun Court ROM. */
class RoomReplay : PortableGame {
    private val game = MainGame()
    private val sample = InputState()
    private val pad = route(false)
    private val stick = route(true)
    private var analog = false
    private var tick = 0
    private var failed = false

    private fun route(analog: Boolean): InputTrace {
        val trace = InputTrace(401)
        for (i in 0 until 400) {
            sample.reset()
            if (analog) sample.setLeftStick(0, if (i < 185) 1000 else -1000)
            else sample.set(if (i < 185) InputButton.UP else InputButton.DOWN)
            sample.set(InputButton.A, i in 12..54)
            trace.record(sample)
        }
        sample.reset()
        sample.set(InputButton.START)
        trace.record(sample)
        return trace
    }

    override fun update(input: InputState) {
        if (tick == pad.size) {
            tick = 0
            analog = !analog
            replayOffset = (replayOffset + 20) % 200
        }
        val trace = if (analog) stick else pad
        trace.read(tick, sample)
        game.update(sample)
        val expected = if (tick in 92..283) Room.EMBER else Room.TIDE
        if (game.room != expected || game.collected != (tick in 162..399)) failed = true
        if (tick == 14 && game.y != 33) failed = true
        if (tick == 45 && game.y != Room.floor(game.z)) failed = true
        if (tick == 399 && game.z != Room.HALF - Room.RADIUS) failed = true
        if (tick == 400 && game.z != Room.SPAWN_Z) failed = true
        tick++
    }

    override fun draw(render: RenderContext) {
        game.draw(render)
        if (!render.supportsWorld3D || render.droppedCommandCount != 0) failed = true
        val label = when {
            failed -> "FAILED"
            analog -> "STICK"
            else -> "D-PAD"
        }
        render.drawText(label, 260, 222, if (failed) 0xff6058ff.toInt() else -1, 1)
    }

    override fun cleanup() = game.cleanup()
}
