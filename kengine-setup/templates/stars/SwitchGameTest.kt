package firstframe

import com.kengine.PortableFrameDriver
import com.kengine.input.InputState
import com.kengine.render.RenderCommandBuffer
import kotlin.test.*

class SwitchGameTest {
    @Test fun textFitsTheMacAndSwitchFramebuffers() {
        for (scale in 3..4) {
            val driver = PortableFrameDriver(SwitchGame(), width = 320 * scale, height = 180 * scale)
            driver.step(InputState())
            val render = driver.render
            assertEquals(0, render.droppedCommandCount)
            val title = render.commandCount - 2
            assertEquals("COLLECT THE STARS", render.commandText(title))
            assertEquals(scale, render.commandField(title, RenderCommandBuffer.FIELD_WIDTH))
            assertTrue(render.commandText(title + 1).length * 6 + 31 <= 320)
        }
    }
}
