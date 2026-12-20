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
        val trace = InputTrace(607)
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
        // From spawn, jump east. Ride both reversals, orbit with each
        // button pair, jump in place and walk north off the deck.
        for (i in 1..205) {
            sample.reset()
            if (analog) sample.setLeftStick(if (i <= 20) 1000 else 0, if (i >= 187) 1000 else 0)
            else {
                sample.set(InputButton.RIGHT, i <= 20)
                sample.set(InputButton.UP, i >= 187)
            }
            sample.set(InputButton.A, i <= 25 || i == 160)
            sample.set(if (analog) InputButton.C_RIGHT else InputButton.R, i in 30..80)
            sample.set(if (analog) InputButton.C_LEFT else InputButton.L, i in 100..145)
            sample.set(InputButton.B, i == 90 || i == 155)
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
        when (tick) {
            3 -> if (game.playerMesh != Room.STEP_LEFT) failed = true
            11 -> if (game.playerMesh != Room.STEP_RIGHT) failed = true
            14 -> if (game.y != 33 || game.playerMesh != Room.JUMP) failed = true
            28, 595 -> if (game.playerMesh != Room.FALL) failed = true
            45 -> if (game.y != Room.floor(game.z)) failed = true
            399 -> if (game.z != Room.HALF - Room.RADIUS) failed = true
            400, 606 -> if (game.z != Room.SPAWN_Z || game.riding || game.yaw != 512) failed = true
            420 -> if (game.playerMesh != Room.LAND) failed = true
            423 -> if (game.playerMesh != Room.PLAYER) failed = true
            450 -> if (!game.riding || game.x != 70 || game.y != 52) failed = true
            480 -> if (game.yaw != 384) failed = true
            490, 555 -> if (game.yaw != 512) failed = true
            545 -> if (game.yaw != 640 || game.playerMesh != Room.BLINK) failed = true
            550 -> if (!game.riding || game.x != 170 || game.y != 64) failed = true
            560 -> if (game.riding || game.x != 161 || game.y != 75 || game.playerMesh != Room.JUMP) failed = true
            586 -> if (!game.riding) failed = true
            605 -> if (game.riding || game.y != Room.floor(game.z)) failed = true
        }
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
