package firstframe

import com.kengine.PortableFrameDriver
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.input.InputTrace
import com.kengine.render.RenderCommandBuffer
import com.kengine.render.RenderCommandType
import kotlin.test.*

class FirstFrameTest {
    @Test fun roundTripMatchesOnTheMapAndWorld() {
        val trace = InputTrace(400)
        val input = InputState()
        for (tick in 0 until 400) {
            input.set(InputButton.UP, tick < 185)
            input.set(InputButton.DOWN, tick >= 185)
            input.set(InputButton.A, tick in 12..54)
            assertTrue(trace.record(input))
        }
        val map = FirstFrame()
        val world = FirstFrame()
        val mac = PortableFrameDriver(map)
        val n64 = PortableFrameDriver(world, supportsWorld3D = true, renderCapacity = 512, audioCapacity = 16)
        var changes = 0
        for (tick in 0 until trace.size) {
            val previous = world.room
            mac.step(trace, tick)
            n64.step(trace, tick)
            if (previous != world.room) changes++
            assertEquals(map.x, world.x)
            assertEquals(map.z, world.z)
            assertEquals(map.y, world.y)
            assertEquals(map.room, world.room)
            assertEquals(map.collected, world.collected)
            assertEquals(0, mac.render.droppedCommandCount)
            assertEquals(0, n64.render.droppedCommandCount)
            assertEquals(RenderCommandType.DRAW_WORLD_3D, n64.render.commandField(1, 0))
            assertEquals(world.room, n64.render.commandField(1, RenderCommandBuffer.FIELD_COLOR2))
            assertEquals(RenderCommandType.DRAW_MESH_3D, n64.render.commandField(2, 0))
            assertEquals(world.y, n64.render.commandField(2, RenderCommandBuffer.FIELD_Y))
            val caption = n64.render.commandText(n64.render.commandCount - 1)
            assertEquals(caption, mac.render.commandText(mac.render.commandCount - 1))
            assertEquals(2, n64.render.commandField(n64.render.commandCount - 1, RenderCommandBuffer.FIELD_WIDTH))
            val crystalVisible = (0 until n64.render.commandCount).any { i ->
                n64.render.commandField(i, 0) == RenderCommandType.DRAW_MESH_3D &&
                    n64.render.commandField(i, RenderCommandBuffer.FIELD_COLOR) == Room.CRYSTAL
            }
            assertEquals(world.room == Room.EMBER && !world.collected, crystalVisible)
            if (tick == 14) assertTrue(world.y > Room.floor(world.z))
            if (tick == 45) assertEquals(Room.floor(world.z), world.y)
            if (tick == 90) assertEquals(50, world.y)
            if (tick == 105) assertEquals(Room.EMBER, world.room)
        }
        assertEquals(2, changes)
        assertTrue(world.collected)
        assertEquals(Room.TIDE, world.room)
        assertEquals(Room.HALF - Room.RADIUS, world.z)
        assertEquals("HOME WITH CRYSTAL", n64.render.commandText(n64.render.commandCount - 1))
    }

    @Test fun onlyTheObstructingColumnDisappearsAndCollisionStillWorks() {
        for (side in listOf(-1, 1)) {
            val game = FirstFrame()
            val driver = PortableFrameDriver(game, supportsWorld3D = true)
            val stick = InputState()
            fun move(dx: Int, dz: Int, ticks: Int) {
                stick.setLeftStick(dx * 1000, -dz * 1000)
                repeat(ticks) { driver.step(stick) }
            }
            fun columns() = with(driver.render) {
                (0 until commandCount).filter {
                    commandField(it, 0) == RenderCommandType.DRAW_MESH_3D &&
                        commandField(it, RenderCommandBuffer.FIELD_COLOR) == Room.TIDE_COLUMN
                }.map { commandField(it, RenderCommandBuffer.FIELD_X) }
            }
            move(side, 0, 20)
            move(0, -1, 95)
            assertEquals(listOf(-170, 170), columns())
            move(side, 0, 14)
            assertEquals(listOf(-170 * side), columns())
            move(0, 1, 30)
            assertEquals(-219, game.z)
            assertEquals(Room.floor(game.z), game.y)
            assertEquals(listOf(-170 * side), columns())
            move(-side, 0, 20)
            assertEquals(listOf(-170, 170), columns())
        }
    }

    @Test fun southPostReappearsWhenTheSightLinePassesOverIt() {
        val game = FirstFrame()
        val driver = PortableFrameDriver(game, supportsWorld3D = true)
        fun posts() = with(driver.render) {
            (0 until commandCount).count {
                commandField(it, 0) == RenderCommandType.DRAW_MESH_3D &&
                    commandField(it, RenderCommandBuffer.FIELD_COLOR) == Room.SOUTH_POST
            }
        }
        val north = InputState().apply { set(InputButton.UP) }
        val east = InputState().apply { set(InputButton.RIGHT) }
        repeat(93) { driver.step(north) }
        assertEquals(Room.EMBER, game.room)
        assertEquals(2, posts())
        repeat(16) { driver.step(east) }
        assertEquals(1, posts())
        repeat(32) { driver.step(north) }
        assertEquals(2, posts())
    }

    @Test fun diagonalSpeedIsBounded() {
        val game = FirstFrame()
        game.update(InputState().apply {
            set(InputButton.RIGHT)
            set(InputButton.UP)
        })
        val dz = Room.SPAWN_Z - game.z
        assertEquals(game.x, dz)
        assertTrue(game.x > 0 && dz > 0)
        assertTrue(game.x * game.x + dz * dz <= 25)
    }

    @Test fun stickStopsAtTheColumnAndTheWallOutsideTheDoor() {
        val game = FirstFrame()
        val stick = InputState()
        stick.setLeftStick(1000, 0)
        repeat(34) { game.update(stick) }
        stick.setLeftStick(0, 1000)
        repeat(90) { game.update(stick) }
        assertEquals(170, game.x)
        assertEquals(-120, game.z)
        stick.setLeftStick(1000, 0)
        repeat(15) { game.update(stick) }
        stick.setLeftStick(0, 1000)
        repeat(90) { game.update(stick) }
        assertEquals(Room.TIDE, game.room)
        assertEquals(-284, game.z)
        game.update(InputState().apply { set(InputButton.START) })
        assertEquals(Room.SPAWN_Z, game.z)
        assertEquals(0, game.x)
    }
}
