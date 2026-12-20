package com.kengine.three

import com.kengine.math.IntRect
import kotlin.test.*

class CharacterMotor3DTest {
    private val deck = MovingPlatform3D(8, 6)
    private val platforms = arrayOf(deck)
    private val body = CharacterMotor3D(
        radius = 2, jumpSpeed = 5, bounds = IntRect(-60, -60, 120, 120),
        walls = arrayOf(IntRect(20, -8, 1, 16), IntRect(-21, -8, 1, 16)),
        ground = HeightField3D { _, z -> maxOf(0, -z / 3) }
    )

    @Test fun sweepsToEachFaceAndSlidesAtContact() {
        for (side in listOf(-1, 1)) {
            body.reset(0, 0)
            body.step(50 * side, 4, false)
            assertEquals(18 * side, body.x)
            body.step(50 * side, 6, false)
            assertEquals(10, body.z)
            body.step(2 * side, -40, false)
            assertEquals(20 * side, body.x)
            assertEquals(10, body.z)
            body.reset(40 * side, 0)
            body.step(-80 * side, 0, false)
            assertEquals(23 * side, body.x)
            body.step(80 * side, -90, false)
            assertEquals(58 * side, body.x)
            assertEquals(-58, body.z)
            assertEquals(19, body.y)
            body.step(0, 58, false)
            assertEquals(0, body.y)
        }
    }

    private fun board() {
        body.reset(0, 0)
        deck.moveTo(0, 9, 0)
        repeat(8) {
            deck.moveTo(0, 9, 0)
            body.step(0, 0, it == 0, platforms)
            assertFalse(body.grounded)
        }
        assertEquals(12, body.y)
        body.step(0, 0, false, platforms)
        assertSame(deck, body.support)
        assertEquals(9, body.y)
    }

    @Test fun followsBothDirectionsClipsCarryAndDetachesOnJump() {
        board()
        deck.moveTo(6, 12, 2)
        body.step(1, 0, false, platforms)
        assertEquals(7, body.x)
        assertEquals(12, body.y)
        assertEquals(2, body.z)
        deck.moveTo(-21, 8, -1)
        body.step(0, 0, false, platforms)
        assertEquals(-18, body.x)
        assertEquals(8, body.y)
        assertEquals(-1, body.z)
        deck.moveTo(-14, 11, 0)
        body.step(0, 0, true, platforms)
        assertNull(body.support)
        assertEquals(-18, body.x)
        assertEquals(13, body.y)
        deck.moveTo(-14, 11, 0)
        body.step(0, 0, true, platforms)
        assertEquals(17, body.y)
    }

    @Test fun walkingOffOrRemovingTheSupportStartsAFall() {
        board()
        body.step(0, 7, false, platforms)
        assertFalse(body.grounded)
        assertNull(body.support)
        assertEquals(8, body.y)
        repeat(6) { body.step(0, 0, false, platforms) }
        assertTrue(body.grounded)
        assertEquals(0, body.y)
        board()
        body.step(0, 0, false)
        assertFalse(body.grounded)
        assertNull(body.support)
        body.reset(0, -12)
        assertEquals(4, body.y)
        assertTrue(body.grounded)
    }

    @Test fun crossingUsesPreviousTopAndSelectsHighestLanding() {
        val upper = MovingPlatform3D(8, 6)
        val all = arrayOf(deck, upper)
        body.reset(0, 0)
        repeat(8) {
            deck.moveTo(0, 18, 0)
            upper.moveTo(0, 10, 0)
            body.step(0, 0, it == 0, all)
        }
        assertEquals(12, body.y)
        deck.moveTo(0, 12, 0) // Feet were below this descending deck.
        upper.moveTo(0, 11, 0)
        body.step(0, 0, false, all)
        assertSame(upper, body.support)
        assertEquals(11, body.y)
        body.reset(0, 0)
        repeat(9) {
            deck.moveTo(0, 9, 0)
            upper.moveTo(0, 11, 0)
            body.step(0, 0, it == 0, all)
        }
        assertSame(upper, body.support)
    }
}
