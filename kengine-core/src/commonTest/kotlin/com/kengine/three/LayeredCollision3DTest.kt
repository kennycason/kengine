package com.kengine.three

import com.kengine.math.IntRect
import kotlin.test.*

class LayeredCollision3DTest {
    private val bridge = SolidBox3D(-10, 9, -10, 10, 11, 10)

    private fun motor(
        vararg boxes: SolidBox3D,
        terrain: HeightField3D = HeightField3D { _, _ -> 0 },
        gravity: Int = 1
    ) = CharacterMotor3D(
        radius = 2, height = 6, jumpSpeed = 6,
        bounds = IntRect(-100, -100, 200, 200), walls = emptyArray(),
        ground = terrain, gravity = gravity, solids = arrayOf(*boxes),
        stepHeight = 2, maxGroundChange = 2
    )

    @Test fun underpassStopsAJumpAndBlocksASecondJumpUntilLanding() {
        val body = motor(bridge)
        body.reset(0, 20)
        body.step(0, -20, false)
        assertEquals(0, body.z)
        body.step(0, 0, true)
        assertEquals(3, body.y)
        assertFalse(body.rising)
        assertFalse(body.grounded)
        body.step(0, 0, true)
        assertEquals(2, body.y)
        body.step(0, -20, false)
        assertEquals(0, body.y)
        assertTrue(body.grounded)
    }

    @Test fun jumpOntoRoofWalkOffAndFallPastTheSide() {
        val body = motor(bridge)
        body.reset(-16, 0)
        body.step(0, 0, true)
        body.step(0, 0, false)
        assertEquals(11, body.y)
        body.step(16, 0, false)
        assertEquals(11, body.floorY)
        repeat(10) { body.step(0, 0, false) }
        assertEquals(11, body.y)
        assertTrue(body.grounded)
        body.step(11, 0, false)
        assertTrue(body.grounded)
        body.step(1, 0, false)
        assertFalse(body.grounded)
        assertEquals(10, body.y)
        assertEquals(0, body.floorY)
        body.step(-30, 0, true)
        assertEquals(12, body.x)
        assertFalse(body.rising)
        repeat(5) { body.step(0, 0, false) }
        assertEquals(0, body.y)
        body.step(-12, 0, false)
        assertEquals(0, body.x)
    }

    @Test fun highSpeedLandingSelectsHighestSurfaceBelowFeetInEitherOrder() {
        val roof = SolidBox3D(-10, 20, -10, 10, 21, 10)
        for (body in listOf(motor(roof, bridge, gravity = 50), motor(bridge, roof, gravity = 50))) {
            for ((spawn, floor) in listOf(40 to 21, 14 to 11, 2 to 0)) {
                body.reset(0, spawn, 0)
                assertFalse(body.grounded)
                repeat(2) { body.step(0, 0, false) }
                assertTrue(body.grounded)
                assertEquals(floor, body.y)
            }
            assertFailsWith<IllegalArgumentException> { body.reset(0, 4, 0) }
            assertFailsWith<IllegalArgumentException> { body.reset(0, 10, 0) }
        }
    }

    @Test fun thinSidesSweepInBothDirectionsAndSlideAtExactContact() {
        val body = motor(SolidBox3D(0, -1, -8, 1, 8, 8))
        body.reset(-40, 0)
        body.step(80, 10, false)
        assertEquals(-2, body.x)
        assertEquals(10, body.z)
        body.step(2, -60, false)
        assertEquals(0, body.x)
        assertEquals(10, body.z)
        body.reset(40, 0)
        body.step(-80, -12, false)
        assertEquals(3, body.x)
        body.step(-3, 60, false)
        assertEquals(-10, body.z)
        body.reset(0, 8, 0)
        body.step(20, 0, false)
        assertEquals(20, body.x)
        assertFalse(body.grounded)
    }

    @Test fun smallStepsNeedHeadroomAndCannotBeClimbedInMidair() {
        val step = SolidBox3D(0, 0, -10, 10, 2, 10)
        val high = SolidBox3D(10, 0, -10, 14, 5, 10)
        val clear = SolidBox3D(-10, 8, -10, 10, 10, 10)
        val body = motor(step, high, clear)
        body.reset(-5, 0)
        body.step(10, 0, false)
        assertEquals(2, body.y)
        body.step(10, 0, true)
        assertEquals(8, body.x)
        assertEquals(2, body.y)
        assertTrue(body.grounded)

        val low = SolidBox3D(-10, 7, -10, 10, 10, 10)
        val blocked = motor(step, low)
        blocked.reset(-5, 0)
        blocked.step(20, 0, false)
        assertEquals(-2, blocked.x)
        assertEquals(0, blocked.y)
        body.reset(-5, 1, 0)
        body.step(10, 0, false)
        assertEquals(-2, body.x)
    }

    @Test fun followsSlopesFallsOffCliffsAndStopsOnTheWayBack() {
        val body = motor(terrain = HeightField3D { x, _ -> if (x > 8) 0 else 10 + x / 2 })
        body.reset(0, 0)
        body.step(4, 0, false)
        assertEquals(12, body.y)
        body.step(-4, 0, false)
        assertTrue(body.grounded)
        assertEquals(10, body.y)
        body.step(4, 0, false)
        body.step(4, 0, false)
        body.step(1, 0, false)
        assertFalse(body.grounded)
        assertEquals(13, body.y)
        repeat(6) { body.step(0, 0, false) }
        body.step(-4, 5, false)
        assertEquals(9, body.x)
        assertEquals(5, body.z)
        assertEquals(0, body.y)
    }

    @Test fun liftReleasesAtCeilingAndCannotCarryThroughSolidFloor() {
        val body = motor(bridge)
        val lift = MovingPlatform3D(5, 5)
        val decks = arrayOf(lift)
        body.reset(0, 0)
        lift.moveTo(0, 1, 0)
        body.step(0, 0, false, decks)
        assertSame(lift, body.support)
        lift.moveTo(0, 12, 0)
        body.step(0, 0, false, decks)
        assertNull(body.support)
        assertEquals(3, body.y)
        assertFalse(body.grounded)
        body.reset(0, 11, 0)
        lift.moveTo(0, 11, 0)
        lift.moveTo(0, 14, 0)
        body.step(0, 0, false, decks)
        assertSame(lift, body.support)
        lift.moveTo(0, 0, 0)
        body.step(0, 0, false, decks)
        assertEquals(11, body.y)
        assertTrue(body.grounded)
        assertNull(body.support)
    }

    @Test fun crossingASlopeDoesNotBoostJumpHeightOrChangeTheFinalContour() {
        val body = motor(terrain = HeightField3D { x, z -> x - z })
        body.reset(0, 0)
        body.step(2, 2, false)
        assertEquals(0, body.y)
        assertTrue(body.grounded)
        body.step(2, 0, true)
        assertEquals(6, body.y)
        assertEquals(2, body.floorY)
    }

    @Test fun movementIsIndependentOfBoxOrderAndNeverEmbedsTheBody() {
        val boxes = arrayOf(
            bridge, SolidBox3D(-5, -1, 10, 5, 2, 20),
            SolidBox3D(-12, 0, -4, -10, 15, 6), SolidBox3D(10, 0, -4, 12, 15, 6),
            SolidBox3D(-14, 20, -13, 14, 22, 14)
        )
        val a = motor(*boxes)
        val b = motor(*boxes.reversedArray())
        val lift = MovingPlatform3D(5, 5)
        val decks = arrayOf(lift)
        val random = kotlin.random.Random(64)
        repeat(4000) { tick ->
            if (tick % 20 == 0) {
                a.reset(0, 0)
                b.reset(0, 0)
            }
            lift.moveTo(random.nextInt(-3, 4), random.nextInt(0, 25), 0)
            val dx = random.nextInt(-12, 13)
            val dz = random.nextInt(-12, 13)
            val jump = random.nextInt(4) == 0
            a.step(dx, dz, jump, decks)
            b.step(dx, dz, jump, decks)
            assertEquals(a.x, b.x)
            assertEquals(a.y, b.y)
            assertEquals(a.z, b.z)
            assertEquals(a.grounded, b.grounded)
            assertTrue(a.y >= a.floorY)
            for (box in boxes) {
                if (box.overlaps(a.x, a.z, 2)) assertTrue(a.y >= box.maxY || a.y + 6 <= box.minY)
            }
        }
    }

    @Test fun sameBridgeCanOccludeOnlyTheLowerPath() {
        val camera = PortableThirdPersonCamera(100, 80, -88)
        assertTrue(camera.obstructed(0, 3, 0, bridge))
        assertFalse(camera.obstructed(0, 14, 0, bridge))
        assertFailsWith<IllegalArgumentException> { SolidBox3D(0, 1, 0, 8, 1, 8) }
    }
}
