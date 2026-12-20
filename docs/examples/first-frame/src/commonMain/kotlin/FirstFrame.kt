package firstframe

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext

class FirstFrame : PortableGame {
    private var x = 152

    override fun update(input: InputState) {
        x = (x + input.axis(InputButton.LEFT, InputButton.RIGHT) * 2).coerceIn(0, 304)
    }

    override fun draw(render: RenderContext) {
        render.clear(0xff2a1911.toInt())
        render.fillRect(x, 112, 16, 16, 0xffaac855.toInt())
    }

    override fun cleanup() {}
}
