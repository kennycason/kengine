package com.kengine.three

import kotlin.test.*

class PortableThirdPersonCameraTest {
    private val camera = PortableThirdPersonCamera(distance = 100, height = 80, pitch = -88)

    @Test fun viewAndMovementUseTheSameAxesAcrossAWrappedTurn() {
        camera.snap(10, 5, -10)
        assertEquals(10, camera.x)
        assertEquals(85, camera.y)
        assertEquals(90, camera.z)
        assertEquals(5, camera.worldX(5, 0))
        assertEquals(-5, camera.worldZ(0, 5))
        camera.yaw = -768
        assertEquals(256, camera.yaw)
        assertEquals(-90, camera.x)
        assertEquals(-10, camera.z)
        assertEquals(5, camera.worldX(0, 5))
        assertEquals(5, camera.worldZ(5, 0))
        camera.yaw = 1024 + 384
        assertEquals(71, camera.worldX(0, 100))
        assertEquals(-71, camera.worldZ(0, 100))
        assertEquals(0, camera.worldZ(4, 4))
        assertEquals(-camera.worldX(1, 2), camera.worldX(-1, -2))
    }

    @Test fun followsGraduallySettlesExactlyAndSnapsAcrossRooms() {
        camera.follow(32, -16, -8)
        assertEquals(8, camera.x)
        assertEquals(76, camera.y)
        assertEquals(98, camera.z)
        repeat(32) { camera.follow(32, -16, -8) }
        assertEquals(32, camera.x)
        assertEquals(64, camera.y)
        assertEquals(92, camera.z)
        camera.snap(-40, 30, 150)
        assertEquals(-40, camera.x)
        assertEquals(110, camera.y)
        assertEquals(250, camera.z)
    }

    @Test fun aThinBeamCanBlockTheTorsoWhileMissingBothFeetAndHead() {
        val beam = SolidBox3D(-5, 49, 49, 5, 51, 51)
        assertFalse(camera.obstructed(0, 0, 0, beam))
        assertFalse(camera.obstructed(0, 40, 0, beam))
        assertTrue(camera.obstructed(0, 0, 0, beam, targetHeight = 40))
        assertFalse(camera.obstructed(0, 52, 0, beam, targetHeight = 40))
        camera.snap(0, -80, 0)
        assertTrue(camera.obstructed(0, 80, 0, beam, targetHeight = 40))
        assertFalse(camera.obstructed(0, 5, 0, beam, targetHeight = 40))
    }

    @Test fun clipsTheFiniteSightLineOnAllThreeAxes() {
        fun blocked(x: Int, z: Int, top: Int = 80) =
            camera.obstructed(0, 20, 0, x - 5, 0, z - 5, x + 5, top, z + 5)
        assertTrue(blocked(0, 50))
        assertFalse(blocked(6, 50))
        assertFalse(blocked(0, -50))
        assertFalse(blocked(0, 110))
        assertFalse(blocked(0, 50, 46))
        assertTrue(blocked(0, 50, 47))
        camera.yaw = 384
        assertTrue(blocked(-40, 40))
        assertFalse(blocked(-40, 20))
        assertFalse(blocked(40, 40))
        camera.yaw = 768
        assertTrue(blocked(40, 0))
        assertFalse(blocked(40, 6))
    }
}
