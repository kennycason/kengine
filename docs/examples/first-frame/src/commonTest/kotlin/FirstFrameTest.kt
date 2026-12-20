package firstframe

import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderCommandBuffer
import com.kengine.render.RenderCommandType
import com.kengine.render.RenderContext
import kotlin.test.Test
import kotlin.test.assertEquals

class FirstFrameTest {
    @Test fun movesRightWithoutDroppingCommands() {
        val game = FirstFrame()
        val render = RenderContext(2)
        game.update(InputState().apply { set(InputButton.RIGHT) })
        render.beginFrame(320, 240)
        game.draw(render)
        assertEquals(2, render.commandCount)
        assertEquals(0, render.droppedCommandCount)
        assertEquals(RenderCommandType.FILL_RECT, render.commandField(1, RenderCommandBuffer.FIELD_TYPE))
        assertEquals(154, render.commandField(1, RenderCommandBuffer.FIELD_X))
        game.cleanup()
    }
}
