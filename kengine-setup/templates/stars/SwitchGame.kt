package firstframe

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext

// The same commands run at 1280 x 720 on Switch and 960 x 540 on Mac.
class SwitchGame : PortableGame {
    private val game = FirstFrame()

    override fun update(input: InputState) {
        game.update(input.axis(InputButton.LEFT, InputButton.RIGHT),
            input.axis(InputButton.UP, InputButton.DOWN), input.isPressed(InputButton.A))
    }

    override fun draw(render: RenderContext) {
        val scale = minOf(render.width / 320, render.height / 180).coerceAtLeast(1)
        val left = (render.width - 320 * scale) / 2
        val top = (render.height - 180 * scale) / 2
        fun box(x: Int, y: Int, w: Int, h: Int, color: UInt) {
            render.fillRect(left + x * scale, top + y * scale, w * scale, h * scale, color.toInt())
        }
        render.clear(0xff291811.toInt())
        box(30, 22, 260, 136, 0xff744536u)
        box(31, 23, 258, 134, 0xff46251du)
        for (i in 0 until 13) for (j in 0 until 7) {
            box(40 + i * 20, 30 + j * 20, 1, 1, 0xff975848u)
        }
        for (star in game.stars) {
            if (star.found) continue
            val x = 160 + star.x
            val y = 90 + star.y
            val radius = 5 + (game.ticks / 15) % 2
            box(x - radius, y - 1, radius * 2 + 1, 3, 0xff5bcaffu)
            box(x - 1, y - radius, 3, radius * 2 + 1, 0xff5bcaffu)
            box(x - 1, y - 1, 3, 3, 0xffffffffu)
        }
        val x = 160 + game.x
        val y = 90 + game.y
        box(x - 6, y - 6, 12, 12, 0xffcfff82u)
        box(x - 4, y - 2, 8, 4, 0xff45211cu)
        box(x - 2, y - 1, 1, 2, 0xffffffffu)
        box(x + 1, y - 1, 1, 2, 0xffffffffu)
        render.drawText(if (game.complete) "ALL STARS FOUND!" else "COLLECT THE STARS",
            left + 31 * scale, top + 7 * scale, -1, scale)
        render.drawText("D-PAD  MOVE        A / SPACE  RESET",
            left + 31 * scale, top + 165 * scale, -1, scale)
    }

    override fun cleanup() {}
}
