package com.kengine.n64

import com.kengine.three.HeightField3D
import com.kengine.three.SolidBox3D
import java.nio.ByteBuffer
import kotlin.test.*

class N64WorldTest {
    @Test fun bakesIndexedBoxAndConvertsRedToPortableColor() {
        val world = N64World()
        world.mesh(42) { box(0, 0, 0, 8, 8, 8, 0xff0000) }
        val header = world.header()
        assertEquals(header, world.header())
        assertContains(header, "{ 42, 8, 12, 3, 3, 0,")
        assertContains(header, "    -16776961,")
    }

    @Test fun terrainSharesRampBreaksWithTheHeightField() {
        val floor = HeightField3D { x, z -> x + maxOf(0, -z / 2) }
        val xs = intArrayOf(-4, 8)
        val zs = intArrayOf(-10, 0, 20)
        val world = N64World()
        world.mesh(1) { terrain(floor, xs, zs) { _, row -> row } }
        assertContains(world.header(), "{ 1, 6, 4, 2, 3, 0,")
        assertContains(world.header(), "    8, 13, -10,")
        assertContains(world.header(), "    -4, -4, 0,")
        for (bad in listOf(intArrayOf(), intArrayOf(0), intArrayOf(0, 0), intArrayOf(1, 0))) {
            assertFailsWith<IllegalArgumentException> { world.room(2) { terrain(floor, bad, zs) { _, _ -> 0 } } }
        }
    }

    @Test fun sharedBoundsAndResidentBudgetAreReflectedInTheHeader() {
        val box = SolidBox3D(-7, 18, -13, 40, 23, 16)
        val world = N64World()
        world.room(80) { box(box, 0xffffff) }
        assertContains(world.header(), "#define KENGINE_N64_RESIDENT_MESH_COUNT 0")
        world.mesh(1) { box(box, 0xffffff) }
        assertContains(world.header(), "    -7, 18, -13,")
        assertContains(world.header(), "    40, 23, 16,")
        assertContains(world.report(), "1/64 resident meshes (252 bytes)")
        assertContains(world.report(), "176 bytes in the shared room buffer")
        for (id in 2..64) world.mesh(id) { box(box, 0xffffff) }
        assertContains(world.header(), "#define KENGINE_N64_RESIDENT_MESH_COUNT 64")
        assertFailsWith<IllegalArgumentException> { world.mesh(65) { error("cache overflow") } }
    }

    @Test fun roomsUseOneAlignedBufferAndHaveBigEndianGeometry() {
        val world = N64World()
        world.room(17) {
            triangle(0x123456, N64World.Point(-2, 0, 2), N64World.Point(1, 0, 0), N64World.Point(0, 10, 0))
        }
        for (id in 18..35) world.room(id) { box(0, 0, 0, 1, 2, 3, 0xffffff) }
        assertFalse("meshes[]" in world.header())
        for (id in 1..16) world.mesh(id) { box(0, 0, 0, 1, 2, 3, 0xffffff) }
        val header = world.header()
        assertContains(header, "#define KENGINE_ROOM_BYTES 176")
        assertContains(header, "{ 17, 0, 80 }")
        assertContains(header, "{ 18, 80, 176 }")
        val pack = world.roomPack()
        assertEquals(80 + 18 * 176, pack.size)
        assertContains(header, "#define KENGINE_ROOM_PACK_BYTES ${pack.size}")
        assertContentEquals(pack, world.roomPack())
        val data = ByteBuffer.wrap(pack)
        assertEquals(listOf(17, 3, 1, 1), List(4) { data.int })
        assertEquals(-2, data.short.toInt())
        data.position(48)
        assertEquals(listOf(0, 1, 2), List(3) { data.short.toInt() })
        data.position(64)
        assertEquals(3, data.int)
        assertEquals(0xff563412.toInt(), data.int)
        for (i in 0 until 18) assertEquals(18 + i, data.getInt(80 + i * 176))
    }

    @Test fun roomAndMeshIdsAreUnambiguous() {
        val world = N64World()
        world.mesh(1) { box(0, 0, 0, 1, 1, 1, 0) }
        assertTrue(world.roomPack().isEmpty())
        assertFalse("KENGINE_ROOM_BYTES" in world.header())
        world.room(2) { box(0, 0, 0, 1, 1, 1, 0) }
        for (id in 0..2) {
            assertFailsWith<IllegalArgumentException> { world.room(id) { error("duplicate") } }
            assertFailsWith<IllegalArgumentException> { world.mesh(id) { error("duplicate") } }
        }
    }

    @Test fun rejectsBadAssetsBeforeWritingC() {
        val world = N64World()
        assertFailsWith<IllegalArgumentException> { world.mesh(5) {} }
        assertFailsWith<IllegalArgumentException> { N64World.Point(0, -32769, 0) }
        for (id in 1..16) world.mesh(id) { box(0, 0, 0, 1, 2, 3, 0xffffff) }
        assertFailsWith<IllegalArgumentException> { world.mesh(1) { error("duplicate") } }
    }
}
