package dev.example.court

import com.kengine.PortableFrameDriver
import com.kengine.input.InputState
import com.kengine.render.RenderCommandBuffer
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomReplayTest {
    @Test fun tenLapsReachAllRoomIdsAndPassEveryCheckpoint() {
        val driver = PortableFrameDriver(RoomReplay(), supportsWorld3D = true)
        val input = InputState()
        val rooms = mutableSetOf<Int>()
        try {
            repeat(10) { lap ->
                val label = if (lap % 2 == 0) "D-PAD" else "STICK"
                repeat(607) {
                    driver.step(input)
                    val render = driver.render
                    assertEquals(0, render.droppedCommandCount)
                    assertEquals(label, render.commandText(render.commandCount - 1))
                    rooms.add(render.commandField(1, RenderCommandBuffer.FIELD_COLOR2))
                }
            }
            assertEquals(20, rooms.size)
        } finally {
            replayOffset = 0
        }
    }
}
