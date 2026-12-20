package com.kengine.three

import com.kengine.input.InputButton
import com.kengine.input.InputState
import kotlin.test.*

class CharacterControls3DTest {
    private val camera = PortableThirdPersonCamera(200, 120, -64)
    private val input = InputState()

    @Test fun rotatesStickAndDigitalMovementAndResetsAfterRelease() {
        val controls = CharacterControls3D()
        input.set(InputButton.UP)
        input.setLeftStick(400, 0)
        controls.read(input, camera)
        assertEquals(2, controls.dx)
        assertEquals(-4, controls.dz)
        camera.yaw = 256
        input.setLeftStick(0, 600)
        controls.read(input, camera)
        assertEquals(3, controls.dx)
        assertEquals(0, controls.dz)
        input.reset()
        controls.read(input, camera)
        assertEquals(0, controls.dx)
        assertEquals(0, controls.dz)
    }

    @Test fun fullDiagonalStaysWithinSpeedDuringACompleteOrbit() {
        input.set(InputButton.UP)
        input.set(InputButton.RIGHT)
        for (speed in listOf(1, 5, 10, 100)) {
            val controls = CharacterControls3D(speed)
            for (angle in 0..1023) {
                camera.yaw = angle
                controls.read(input, camera)
                assertTrue(controls.dx * controls.dx + controls.dz * controls.dz in 1..speed * speed)
            }
        }
    }
}
