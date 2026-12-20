package com.kengine.three

import kotlin.test.*

class MeshClip3DTest {
    @Test fun loopingAndHoldingClipsUseSimulationTicks() {
        val loop = MeshClip3D(40, 3, 2)
        assertEquals(6, loop.durationTicks)
        assertEquals(listOf(40, 40, 41, 41, 42, 42, 40), (0..6).map(loop::meshAt))
        val once = MeshClip3D(50, 3, 2, loop = false)
        assertEquals(50, once.meshAt(-1))
        assertEquals(51, once.meshAt(3))
        assertEquals(52, once.meshAt(4))
        assertEquals(52, once.meshAt(Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, MeshClip3D(Int.MAX_VALUE, 1, 1).meshAt(42))
    }

    @Test fun rejectsInvalidIdsAndOverflow() {
        assertFailsWith<IllegalArgumentException> { MeshClip3D(0, 2, 3) }
        assertFailsWith<IllegalArgumentException> { MeshClip3D(Int.MAX_VALUE, 2, 1) }
        assertFailsWith<IllegalArgumentException> { MeshClip3D(1, 0, 1) }
        assertFailsWith<IllegalArgumentException> { MeshClip3D(1, 2, 0) }
        assertFailsWith<IllegalArgumentException> { MeshClip3D(1, 2, Int.MAX_VALUE) }
    }
}
