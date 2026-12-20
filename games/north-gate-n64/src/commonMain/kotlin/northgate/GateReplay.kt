package northgate

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext

/** The optional replay ROM and host tests drive the same unmodified game. */
class GateReplay : PortableGame {
    internal val game = NorthGate()
    private val sample = InputState()
    private var tick = 0
    internal var failed = false
        private set
    private var analog = false

    override fun update(input: InputState) {
        sample.reset()
        val forward = when (tick) {
            in 0..47, in 131..152, in 192..334, in 616..650 -> 1
            in 64..91, in 651..873 -> -1
            else -> 0
        }
        val right = when (tick) {
            in 92..130 -> 1
            in 153..191 -> -1
            else -> 0
        }
        if (analog) {
            sample.setLeftStick(right * 1000, forward * 1000)
        } else {
            sample.set(InputButton.UP, forward > 0)
            sample.set(InputButton.DOWN, forward < 0)
            sample.set(InputButton.RIGHT, right > 0)
            sample.set(InputButton.LEFT, right < 0)
        }
        sample.set(InputButton.A, tick == 48 || tick == 104 || tick == 131 || tick == 302 || tick == 616)
        sample.set(InputButton.L, tick in 375..409)
        sample.set(InputButton.R, tick in 440..509)
        sample.set(InputButton.B, tick == 537)
        sample.set(InputButton.START, tick == TICKS - 1)
        game.update(sample)
        val body = game.body
        val ok = when (tick) {
            47 -> game.found == 1 && body.y == 24
            50 -> !body.rising && body.y == 52
            130 -> body.grounded && body.y == 78
            191 -> game.found == 3 && body.y == 124
            214 -> !body.grounded && body.y < 124
            266 -> game.room.id == Chamber.CAVE && body.z == 270
            303 -> game.found == 7 && body.y == 20
            500 -> body.support != null && body.y == 0
            615 -> body.support != null && body.y == Chamber.SUMMIT
            650 -> game.found == 15 && body.y == Chamber.SUMMIT
            769 -> game.room.id == Chamber.COURT && body.z == -280
            873 -> game.home
            TICKS - 1 -> !game.home && game.found == 0 && body.z == 240
            else -> true
        }
        if (!ok) failed = true
        tick++
        if (tick == TICKS) {
            tick = 0
            analog = !analog
        }
    }

    override fun draw(render: RenderContext) {
        game.draw(render)
        if (render.droppedCommandCount != 0) failed = true
        val label = if (failed) "FAIL" else if (analog) "STICK" else "PAD"
        render.drawText(label, 274, 195, if (failed) 0xff5050ff.toInt() else -1, 1)
    }

    override fun cleanup() = game.cleanup()

    companion object {
        const val TICKS = 900
    }
}
