package northgate

import com.kengine.PortableFrameDriver
import com.kengine.input.InputState
import com.kengine.render.RenderCommandBuffer
import com.kengine.render.RenderCommandType
import kotlin.test.*

class NorthGateTest {
    @Test fun finishOnBothViewsWithPadAndStick() {
        val replay = GateReplay()
        val map = GateReplay()
        val world = PortableFrameDriver(replay, supportsWorld3D = true)
        val overhead = PortableFrameDriver(map)
        val input = InputState()
        val meshes = mutableSetOf<Int>()
        repeat(GateReplay.TICKS * 2) { frame ->
            world.step(input)
            overhead.step(input)
            val game = replay.game
            val body = game.body
            assertFalse(replay.failed || map.failed,
                "Tick $frame in room ${game.room.id} at ${body.x},${body.y},${body.z} with ${game.found}")
            assertEquals(map.game.body.x, body.x)
            assertEquals(map.game.body.y, body.y)
            assertEquals(map.game.body.z, body.z)
            assertEquals(map.game.found, game.found)
            assertEquals(0, world.render.droppedCommandCount)
            assertEquals(0, overhead.render.droppedCommandCount)
            assertEquals(game.room.id, world.render.commandField(1, RenderCommandBuffer.FIELD_COLOR2))
            val visible = mutableSetOf<Int>()
            for (i in 0 until world.render.commandCount) {
                if (world.render.commandField(i, 0) == RenderCommandType.DRAW_MESH_3D) {
                    visible.add(world.render.commandField(i, RenderCommandBuffer.FIELD_COLOR))
                }
            }
            assertTrue(game.pose in visible)
            val tick = (frame + 1) % GateReplay.TICKS
            assertTrue(Art.FLIGHT.meshAt(tick) in visible)
            meshes.addAll(visible)
            when (frame % GateReplay.TICKS) {
                47 -> assertFalse(Chamber.court.meshBase + 1 in visible)
                191 -> assertTrue(Chamber.court.meshBase + 1 in visible)
                345 -> assertFalse(Chamber.cave.meshBase in visible)
            }
        }
        val flight = Art.FLIGHT.firstMeshId until Art.FLIGHT.firstMeshId + Art.FLIGHT.frameCount
        assertEquals((Art.IDLE..Art.SHADOW).toSet() + (20..26) + (30..33) + flight, meshes)
    }
}
