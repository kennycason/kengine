package firstframe

import kotlin.test.*

class FirstFrameTest {
    @Test fun collectEveryStarAndRestart() {
        val game = FirstFrame()
        assertFalse(game.complete)
        for (star in game.stars) {
            repeat(kotlin.math.abs(star.x - game.x) / 3) { game.update(star.x.compareTo(game.x), 0, false) }
            repeat(kotlin.math.abs(star.y - game.y) / 3) { game.update(0, star.y.compareTo(game.y), false) }
            assertTrue(star.found)
        }
        assertTrue(game.complete)
        repeat(120) { game.update(1, -1, false) }
        assertEquals(120, game.x)
        assertEquals(-57, game.y)
        game.update(0, 0, true)
        assertTrue(game.stars.none { it.found })
        assertEquals(0, game.x)
        assertEquals(21, game.y)
    }
}
