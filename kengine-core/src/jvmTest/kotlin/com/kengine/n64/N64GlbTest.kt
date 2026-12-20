package com.kengine.n64

import com.kengine.three.MeshClip3D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import javax.imageio.ImageIO
import kotlin.test.*

class N64GlbTest {
    // Two triangles with a UV seam. The joint is offset by one unit, and the
    // mesh node itself has a transform that only applies when unskinned.
    private fun fixture(
        units: Double = 100.0,
        width: Int = 2,
        middleKey: Float = 1f,
        patch: (String) -> String = { it }
    ): N64Glb {
        val image = BufferedImage(width, 2, BufferedImage.TYPE_INT_ARGB)
        for (i in 0 until width) {
            image.setRGB(i, 0, if (i < width / 2) 0x7fff0000 else 0x8000ff00.toInt())
            image.setRGB(i, 1, if (i < width / 2) 0xff0000ff.toInt() else -1)
        }
        val png = ByteArrayOutputStream().apply { ImageIO.write(image, "png", this) }.toByteArray()
        val bin = ByteBuffer.allocate(328 + png.size + 3).order(LITTLE_ENDIAN)
        fun vertex(x: Float, y: Float, u: Int, v: Int) {
            bin.putFloat(x).putFloat(y).putFloat(0f)
            bin.put(u.toByte()).put(v.toByte()).putShort(0)
            bin.put(byteArrayOf(0, 1, 0, 0, 85, -86, 0, 0))
        }
        vertex(0f, 0f, 0, 0)
        vertex(1f, 0f, 255, 0)
        vertex(0f, 1f, 0, 255)
        vertex(0f, 0f, 255, 255)
        bin.put(byteArrayOf(0, 1, 2, 1, 3, 2, 0, 0))
        for (joint in 0..1) repeat(16) { i ->
            bin.putFloat(when {
                i % 5 == 0 -> 1f
                i == 12 -> -joint.toFloat()
                else -> 0f
            })
        }
        bin.putFloat(0f).putFloat(middleKey).putFloat(2f)
        for (x in listOf(1f, 4f, 7f)) bin.putFloat(x).putFloat(0f).putFloat(0f)
        // Negative quaternion representative tests shortest-arc interpolation.
        bin.putFloat(0f).putFloat(0f).putFloat(0f).putFloat(1f)
        repeat(2) { bin.putFloat(0f).putFloat(0f).putFloat(-0.8660254f).putFloat(-0.5f) }
        assertEquals(328, bin.position())
        bin.put(png)
        val length = bin.position()
        while (bin.position() % 4 != 0) bin.put(0)
        val json = patch("""
            {
              "asset":{"version":"2.0"}, "scenes":[{"nodes":[0]}],
              "nodes":[{"matrix":[1,0,0,0, 0,1,0,0, 0,0,1,0, 2,0,0,1],"children":[1]},
                       {"translation":[1,0,0],"children":[2]},
                       {"translation":[0,4,0],"mesh":0,"skin":0}],
              "skins":[{"joints":[0,1],"inverseBindMatrices":5}],
              "meshes":[{"primitives":[{"material":0,"indices":4,
                "attributes":{"POSITION":0,"TEXCOORD_0":1,"JOINTS_0":2,"WEIGHTS_0":3}}]}],
              "materials":[{"alphaMode":"MASK","pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],
              "textures":[{"source":0,"sampler":0}], "samplers":[{"wrapS":33648,"wrapT":33071}],
              "images":[{"mimeType":"image/png","bufferView":6}],
              "animations":[
                {"name":"Step","channels":[{"sampler":0,"target":{"node":1,"path":"translation"}}],
                 "samplers":[{"input":6,"output":7,"interpolation":"STEP"}]},
                {"name":"Turn","channels":[{"sampler":0,"target":{"node":1,"path":"rotation"}}],
                 "samplers":[{"input":6,"output":8}]}],
              "buffers":[{"byteLength":$length}],
              "bufferViews":[
                {"buffer":0,"byteLength":96,"byteStride":24},
                {"buffer":0,"byteOffset":96,"byteLength":6},
                {"buffer":0,"byteOffset":104,"byteLength":128},
                {"buffer":0,"byteOffset":232,"byteLength":12},
                {"buffer":0,"byteOffset":244,"byteLength":36},
                {"buffer":0,"byteOffset":280,"byteLength":48},
                {"buffer":0,"byteOffset":328,"byteLength":${png.size}}],
              "accessors":[
                {"bufferView":0,"componentType":5126,"count":4,"type":"VEC3"},
                {"bufferView":0,"byteOffset":12,"componentType":5121,"normalized":true,"count":4,"type":"VEC2"},
                {"bufferView":0,"byteOffset":16,"componentType":5121,"count":4,"type":"VEC4"},
                {"bufferView":0,"byteOffset":20,"componentType":5121,"normalized":true,"count":4,"type":"VEC4"},
                {"bufferView":1,"componentType":5121,"count":6,"type":"SCALAR"},
                {"bufferView":2,"componentType":5126,"count":2,"type":"MAT4"},
                {"bufferView":3,"componentType":5126,"count":3,"type":"SCALAR"},
                {"bufferView":4,"componentType":5126,"count":3,"type":"VEC3"},
                {"bufferView":5,"componentType":5126,"count":3,"type":"VEC4"}]
            }
        """.trimIndent()).let { it.padEnd((it.length + 3) / 4 * 4) }.toByteArray()
        val bytes = ByteBuffer.allocate(28 + json.size + bin.position()).order(LITTLE_ENDIAN)
        bytes.putInt(0x46546c67).putInt(2).putInt(bytes.capacity())
        bytes.putInt(json.size).putInt(0x4e4f534a).put(json)
        bytes.putInt(bin.position()).putInt(0x004e4942).put(bin.flip())
        val file = File.createTempFile("n64", ".glb")
        try {
            file.writeBytes(bytes.array())
            return N64Glb(file, units)
        } finally {
            file.delete()
        }
    }

    @Test fun textureEncodingAndSeams() {
        val mesh = fixture().restPose()
        assertContentEquals(shortArrayOf(200, 0, 0, 0, 0, 300, 0, 0, 1024, 0,
            200, 100, 0, 0, 1024, 200, 0, 0, 1024, 1024), mesh.vertices)
        val texture = mesh.layout.textures.single()
        assertTrue(texture.masked)
        assertEquals("MIRRORED_REPEAT", texture.wrapS)
        assertEquals("CLAMP_TO_EDGE", texture.wrapT)
        assertContentEquals(intArrayOf(0xf800, 0x07c1, 0x003f, 0xffff), texture.pixels)
        val opaque = fixture(width = 65) { it.replace("MASK", "OPAQUE") }.restPose().layout.textures.single()
        assertEquals(32, opaque.width)
        assertEquals(2, opaque.height)
        assertEquals(0xf801, opaque.pixels.first())
        assertFalse(opaque.masked)
    }

    @Test fun weightsAndInverseBindsRespectExactStepKeysAndLoopBoundaries() {
        val model = fixture()
        assertEquals(mapOf("Step" to 2.0, "Turn" to 2.0), model.clips)
        fun positions(frames: Int, loop: Boolean) = model.sample("Step", frames, loop).map { it.vertices[0].toInt() }
        assertEquals(listOf(200, 200, 400, 400, 600), positions(5, false))
        assertEquals(listOf(200, 200, 400, 400), positions(4, true))
        assertEquals(listOf(200), positions(1, false))
        // At t=0.25 the second joint rotates the origin 30 degrees around (1,0).
        val first = model.sample("Turn", 8, true)[1].vertices
        assertEquals(209, first[0].toInt())
        assertEquals(-33, first[1].toInt())
    }

    @Test fun fractionalStepKeysUseSourcePrecision() {
        val model = fixture(middleKey = 0.1f)
        assertEquals(200, model.sample("Step", 0.099).vertices[0].toInt())
        assertEquals(400, model.sample("Step", 0.1).vertices[0].toInt())
        assertEquals(400, model.sample("Step", 20, true)[1].vertices[0].toInt())
    }

    @Test fun unskinnedNodesUseFullHierarchyAndLinearTranslation() {
        val model = fixture { it.replace(""","skin":0""", "").replace("STEP", "LINEAR") }
        assertContentEquals(shortArrayOf(300, 400, 0), model.restPose().vertices.copyOf(3))
        assertContentEquals(shortArrayOf(450, 400, 0), model.sample("Step", 4, true)[1].vertices.copyOf(3))
        assertContentEquals(shortArrayOf(187, 396, 0), model.sample("Turn", 8, true)[1].vertices.copyOfRange(5, 8))
    }

    @Test fun staticUnindexedGeometryCanOmitTexturesAndClips() {
        val model = fixture {
            it.replace(""","indices":4""", "")
                .replace(""""count":4""", """"count":3""")
                .replace(""""animations":""", """"extras":""")
                .replace(""""baseColorTexture":{"index":0}""", """"baseColorFactor":[1,0,0,1]""")
        }
        assertTrue(model.clips.isEmpty())
        val mesh = model.restPose()
        assertEquals(3, mesh.layout.stride)
        assertContentEquals(intArrayOf(0, 1, 2, 0), mesh.layout.triangles)
        assertContentEquals(intArrayOf(0xff0000ff.toInt()), mesh.layout.colors)
        assertTrue(mesh.layout.textures.isEmpty())
    }

    @Test fun singlePoseUsesSourceSecondsAndOneSlot() {
        val world = N64World()
        val model = fixture()
        for (bad in listOf(-1.0, 2.1, Double.NaN)) {
            assertFailsWith<IllegalArgumentException> { world.pose(8, model, "Step", bad) }
        }
        world.pose(8, model, "Step", seconds = 1.5)
        assertContains(world.header(), "    400, 0, 0, 0, 0,")
        assertContains(world.report(), "1/64 resident meshes (84 bytes)")
    }

    @Test fun headerSharesDataAcrossRestPoseAndClips() {
        val world = N64World()
        val model = fixture()
        world.model(1, model)
        world.animation(MeshClip3D(2, 3, 1, false), model, "Turn")
        world.animation(MeshClip3D(5, 2, 1), model, "Step")
        val header = world.header()
        assertEquals(header, world.header())
        assertContains(header, "KENGINE_WORLD_MATERIAL_MASKED")
        assertContains(header, "{ 6, 4, 2, 1, 5, 1, mesh_5_xyz, mesh_0_tri, mesh_0_colors, mesh_0_textures }")
        assertEquals(1, header.lines().count { it.startsWith("static const uint16_t") })
        assertContains(world.report(), "6/64 resident meshes (284 bytes)")
        assertTrue(world.roomPack().isEmpty())
    }

    @Test fun failuresLeaveTheWorldUnchanged() {
        val world = N64World()
        val model = fixture()
        world.room(4) { box(0, 0, 0, 1, 1, 1, 0) }
        val before = world.header()
        val clip = MeshClip3D(1, 3, 1, false)
        assertFailsWith<IllegalArgumentException> { world.animation(clip, model, "Missing") }
        assertFailsWith<IllegalArgumentException> { world.animation(clip, fixture(units = 6000.0), "Step") }
        assertFailsWith<IllegalArgumentException> { world.animation(MeshClip3D(3, 2, 1), model, "Turn") }
        assertFailsWith<IllegalArgumentException> { world.animation(MeshClip3D(5, 65, 1), model, "Turn") }
        assertEquals(before, world.header())
        world.animation(clip, model, "Step")
        assertFailsWith<IllegalArgumentException> { world.model(3, model) }
    }

    @Test fun unsupportedAssetsAndInvalidRangesFailAtBakeTime() {
        for ((source, invalid) in listOf(
            "MASK" to "BLEND", "STEP" to "CUBICSPLINE", "TEXCOORD_0" to "TEXCOORD_1",
            "translation\"" to "weights\"", "\"byteLength\":96" to "\"byteLength\":40",
            "\"byteStride\":24" to "\"byteStride\":8", "\"byteOffset\":328" to "\"byteOffset\":2147483647",
            "\"children\":[2]" to "\"children\":[0]", "\"bufferView\":6" to "\"uri\":\"image.png\"",
            "\"count\":4" to "\"count\":3", "\"indices\":4" to "\"mode\":5,\"indices\":4"
        )) {
            assertFailsWith<IllegalArgumentException>(invalid) { fixture { it.replace(source, invalid) }.restPose() }
        }
    }
}
