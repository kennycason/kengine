package mario64

import com.kengine.PortableReplay
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext

/** Loop both gait clips, a stomp, the C-button orbit and each special move. */
class BattlefieldReplay : PortableReplay<Mario64Game>(Mario64Game()) {
    private val sample = InputState()
    private var tick = 0

    override fun update(input: InputState) {
        sample.reset()
        sample.set(InputButton.DPAD_UP, tick < 104 || tick in 164..192 || tick in 301..320)
        sample.set(InputButton.B, tick < 104 || tick in 301..320)
        sample.set(InputButton.A, tick in 15..36 || tick == 192 || tick == 224 || tick == 262 || tick == 303)
        sample.set(InputButton.Z, tick == 192 || tick in 222..224 || tick == 272 || tick == 332)
        sample.set(InputButton.C_RIGHT, tick in 104..160)
        // L+Start enters the summit. Run, stomp once, then pound on the rebound.
        sample.set(InputButton.L, tick == 300)
        sample.set(InputButton.START, tick == 163 || tick == 218 || tick == 260 || tick == 300 || tick == TICKS - 1)
        game.update(sample)
        val ok = when (tick) {
            36 -> game.verticalVelocity == 56 && game.energy == 5
            192 -> game.airMove == AirMove.LONG_JUMP
            224 -> game.airMove == AirMove.BACKFLIP
            272 -> game.airMove == AirMove.POUND_FLIP
            272 + Mario64Game.POUND_FLIP_TICKS -> game.airMove == AirMove.POUND && game.verticalVelocity == -80
            300 -> game.bodyY == 2147 && game.bossHealth == 3
            318 -> game.bossHealth == 2
            333 + Mario64Game.POUND_FLIP_TICKS -> game.bossHealth == 0 && game.energy == 5
            TICKS - 1 -> game.isGrounded && game.bodyY == 485
            else -> true
        }
        if (!ok) fail()
        tick = (tick + 1) % TICKS
    }

    override fun drawStatus(render: RenderContext) {
        render.drawText(if (failed) "FAIL" else "REPLAY", 12, 202, rgba(255, 255, 255), 1)
    }

    companion object {
        const val TICKS = 400
    }
}
