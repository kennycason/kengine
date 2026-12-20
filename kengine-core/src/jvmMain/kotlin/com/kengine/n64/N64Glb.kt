package com.kengine.n64

import com.kengine.n64.Encoding.*
import kotlinx.serialization.json.*
import java.io.File
import kotlin.math.roundToInt

/**
 * JVM-only binary glTF 2.0 baker. Reuse one instance for [N64World.model] and
 * [N64World.animation] to share the material table and topology in the ROM.
 * The source origin, Y-up axes and root motion are preserved across frames.
 */
class N64Glb(file: File, private val unitsPerMeter: Double = 100.0) {
    private val data = GlbData(file.readBytes())
    private val scene = GlbScene(data.json)
    private val parts = mutableListOf<Part>()
    private val layout: MeshLayout
    private val animations = linkedMapOf<String, GlbAnimation>()
    private var vertexCount = 0

    /** Animation names and source durations in seconds. Unnamed clips use animation_0, etc. */
    val clips: Map<String, Double>

    init {
        require(unitsPerMeter.isFinite() && unitsPerMeter > 0) { "Expected positive unitsPerMeter" }
        val root = data.json
        val materials = linkedMapOf<Int, GlbMaterial>()
        for (id in scene.nodes) {
            val node = root.entry("nodes", id)
            require(node["extensions"]?.jsonObject?.containsKey("EXT_mesh_gpu_instancing") != true) {
                "Expand mesh instances before export"
            }
            if ("mesh" !in node) continue
            val mesh = root.entry("meshes", node.int("mesh"))
            val skin = if ("skin" in node) Skin(data, root.entry("skins", node.int("skin")), scene.nodes) else null
            for (item in mesh.items("primitives")) {
                val primitive = item.jsonObject
                require(primitive.int("mode", 4) == 4 && "targets" !in primitive) {
                    "Export triangle lists without morph targets"
                }
                val index = primitive.int("material", -1)
                val material = materials.getOrPut(index) {
                    val spec = if ("material" in primitive) root.entry("materials", index) else JsonObject(emptyMap())
                    GlbMaterial(data, spec, materials.size)
                }
                val part = Part(data, primitive, id, skin, material.texture != null)
                require(part.positions.count <= 65536 - vertexCount) { "GLB exceeds 16-bit vertex indices" }
                val indices = if ("indices" in primitive) {
                    data.accessor(primitive.int("indices"), "SCALAR", U8, U16, U32)
                } else null
                val count = indices?.count ?: part.positions.count
                require(count % 3 == 0) { "Expected a triangle list" }
                for (i in 0 until count) {
                    val vertex = indices?.get(i)?.toInt() ?: i
                    require(vertex in 0 until part.positions.count) { "Invalid primitive index $vertex" }
                    material.indices.add(vertexCount + vertex)
                    if (i % 3 == 2) material.indices.add(material.index)
                }
                vertexCount += part.positions.count
                parts.add(part)
            }
        }
        require(parts.isNotEmpty()) { "No mesh in the selected GLB scene" }
        layout = MeshLayout(
            materials.values.flatMap { it.indices }.toIntArray(),
            materials.values.map { it.color }.toIntArray(),
            materials.values.mapNotNull { it.texture }
        )
        root.items("animations").forEachIndexed { i, entry ->
            val animation = entry.jsonObject
            val name = animation.string("name")?.takeIf { it.isNotBlank() } ?: "animation_$i"
            require(name !in animations) { "Duplicate animation name $name" }
            animations[name] = GlbAnimation(data, animation)
        }
        clips = animations.mapValues { it.value.duration }
    }

    fun report(): String = "$vertexCount vertices (${vertexCount * layout.stride * 2} bytes/pose), " +
        "${layout.triangles.size / 4} triangles, ${layout.colors.size} materials, " +
        "textures=${layout.textures.size} (${layout.textures.sumOf { it.pixels.size * 2 }} bytes), " +
        "${layout.bytes} shared bytes, clips in seconds $clips"

    internal fun restPose() = pose(null, 0.0)

    private fun clip(name: String) = requireNotNull(animations[name]) {
        "Unknown clip '$name'. Available clips: ${clips.keys}"
    }

    internal fun sample(name: String, seconds: Double): ResidentMesh {
        val animation = clip(name)
        require(seconds >= 0.0 && seconds.toFloat() <= animation.duration) { "Expected $name time in 0..${animation.duration} seconds" }
        return pose(animation, seconds)
    }

    internal fun sample(name: String, frames: Int, loop: Boolean): List<ResidentMesh> {
        val animation = clip(name)
        val intervals = if (loop) frames else maxOf(1, frames - 1)
        return List(frames) { i -> pose(animation, animation.duration * i / intervals) }
    }

    private fun pose(animation: GlbAnimation?, time: Double): ResidentMesh {
        // GLB key times are float32. Match their precision so a STEP key
        // stored as 0.1f is reached when the caller requests 0.1 seconds.
        val world = scene.transforms(animation, time.toFloat().toDouble())
        val vertices = ShortArray(vertexCount * layout.stride)
        var cursor = 0
        for (part in parts) {
            val palette = part.skin?.palette(world)
            for (i in 0 until part.positions.count) {
                val p = part.point(i, world.getValue(part.node), palette)
                for (axis in 0..2) vertices[cursor++] = fixed(p[axis] * unitsPerMeter, "position")
                if (layout.stride == 5) {
                    for (axis in 0..1) vertices[cursor++] = fixed((part.uv?.get(i, axis) ?: 0.0) * 1024, "UV")
                }
            }
        }
        return ResidentMesh(vertices, layout)
    }

    private fun fixed(value: Double, field: String): Short {
        require(value.isFinite() && value.roundToInt() in -32768..32767) {
            "GLB $field $value does not fit in signed 16 bits"
        }
        return value.roundToInt().toShort()
    }
}

private class Skin(glb: GlbData, skin: JsonObject, nodes: Set<Int>) {
    private val joints = skin.items("joints").map { it.jsonPrimitive.int }
    private val inverse = if ("inverseBindMatrices" in skin) {
        glb.accessor(skin.int("inverseBindMatrices"), "MAT4", FLOAT)
    } else null

    init {
        require(joints.isNotEmpty() && joints.all { it in nodes }) { "Skin requires joints in the selected scene" }
        require(inverse == null || inverse.count >= joints.size) { "Missing inverse bind matrices" }
    }

    fun palette(world: Map<Int, DoubleArray>) = Array(joints.size) { i ->
        val transform = world.getValue(joints[i])
        if (inverse == null) transform else multiply(transform, inverse.row(i))
    }
}

private class Part(
    glb: GlbData, primitive: JsonObject, val node: Int, val skin: Skin?, textured: Boolean
) {
    private val attributes = requireNotNull(primitive["attributes"]).jsonObject
    val positions = glb.accessor(attributes.int("POSITION"), "VEC3", FLOAT)
    val uv = if (textured) glb.accessor(attributes.int("TEXCOORD_0"), "VEC2", FLOAT, UNORM8, UNORM16) else null
    private val joints = if (skin != null) glb.accessor(attributes.int("JOINTS_0"), "VEC4", U8, U16) else null
    private val weights = if (skin != null) glb.accessor(attributes.int("WEIGHTS_0"), "VEC4", FLOAT, UNORM8, UNORM16) else null

    init {
        require("COLOR_0" !in attributes) { "Bake vertex colors into the base color texture" }
        require("JOINTS_1" !in attributes && "WEIGHTS_1" !in attributes) { "Limit skinning to four joints per vertex" }
        require(listOfNotNull(uv, joints, weights).all { it.count == positions.count }) { "Mismatched attribute counts" }
    }

    fun point(i: Int, transform: DoubleArray, palette: Array<DoubleArray>?): DoubleArray {
        val result = DoubleArray(3)
        val x = positions[i, 0]
        val y = positions[i, 1]
        val z = positions[i, 2]
        fun add(m: DoubleArray, w: Double) {
            for (a in 0..2) result[a] += w * (x * m[a] + y * m[a + 4] + z * m[a + 8] + m[a + 12])
        }
        if (palette == null) {
            add(transform, 1.0)
        } else {
            // Joint transforms already include the scene hierarchy. Applying the
            // mesh node's world transform again would move skinned vertices twice.
            var total = 0.0
            for (j in 0..3) {
                val weight = weights!![i, j]
                val joint = joints!![i, j].toInt()
                require(weight >= 0 && joint in palette.indices) { "Invalid joint or weight at vertex $i" }
                if (weight != 0.0) add(palette[joint], weight)
                total += weight
            }
            require(total > 0) { "No skin weights at vertex $i" }
            for (a in 0..2) result[a] /= total
        }
        return result
    }
}
