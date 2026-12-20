package com.kengine.three

import com.kengine.math.IntRect
import com.kengine.three.CharacterAnimation3D.Motion
import kotlin.test.*

class CharacterAnimation3DTest {
    private val body = CharacterMotor3D(
        radius = 2, jumpSpeed = 4, bounds = IntRect(-100, -100, 200, 200),
        walls = arrayOf(IntRect(20, -10, 5, 20)), ground = HeightField3D { _, _ -> 0 }
    ).apply { reset(0, 0) }
    private val animation = CharacterAnimation3D(runSpeed = 4, stepLength = 10)

    private fun tick(x: Int = 0, z: Int = 0, jump: Boolean = false) {
        body.step(x, z, jump)
        animation.update(body)
    }

    @Test fun keepsTheStrideAcrossSpeedChangesAndStopsAgainstWalls() {
        tick(2)
        assertEquals(Motion.WALK, animation.motion)
        assertEquals(0, animation.stride)
        tick(4)
        assertEquals(Motion.RUN, animation.motion)
        assertEquals(-1, animation.stride)
        tick(4)
        assertEquals(0, animation.stride)
        tick(5)
        assertEquals(1, animation.stride)
        tick(5)
        assertEquals(3, body.travelX)
        assertEquals(Motion.WALK, animation.motion)
        tick(5)
        assertEquals(Motion.IDLE, animation.motion)
        assertEquals(0, animation.stride)
        assertEquals(256, animation.yaw)
        tick(5, -4)
        assertEquals(512, animation.yaw)
        tick(-3, -3)
        assertEquals(640, animation.yaw)
        assertEquals(Motion.RUN, animation.motion)
    }

    @Test fun landingHasAnExactDurationAndDoesNotDelayJumpInput() {
        tick(jump = true)
        assertEquals(Motion.RISE, animation.motion)
        repeat(6) { tick() }
        assertEquals(Motion.FALL, animation.motion)
        tick()
        repeat(3) { frame ->
            tick(z = 5)
            assertEquals(Motion.LAND, animation.motion)
            assertEquals(frame, animation.ticks)
        }
        tick(z = 5)
        assertEquals(Motion.RUN, animation.motion)
        tick(jump = true)
        repeat(8) { tick() }
        assertEquals(Motion.LAND, animation.motion)
        tick(jump = true)
        assertEquals(Motion.RISE, animation.motion)
        animation.reset()
        assertEquals(Motion.IDLE, animation.motion)
        assertEquals(0, animation.ticks)
        assertEquals(0, animation.stride)
    }

    @Test fun liftTravelIncludingClippedCarryDoesNotAnimateFootsteps() {
        val deck = MovingPlatform3D(16, 12)
        val active = arrayOf(deck)
        repeat(12) { tick ->
            deck.moveTo(0, 6, 0)
            body.step(0, 0, tick == 0, active)
            animation.update(body)
        }
        assertSame(deck, body.support)
        deck.moveTo(22, 8, 0)
        body.step(0, 0, false, active)
        animation.update(body)
        assertEquals(18, body.x)
        assertEquals(8, body.y)
        assertEquals(0, body.travelX)
        assertEquals(Motion.IDLE, animation.motion)
        assertEquals(0, animation.yaw)
        body.reset(0, 0)
        assertEquals(0, body.travelX)
        assertEquals(0, body.travelZ)
    }
}
