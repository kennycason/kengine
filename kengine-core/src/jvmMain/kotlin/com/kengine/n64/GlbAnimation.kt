package com.kengine.n64

import com.kengine.n64.Encoding.FLOAT
import kotlinx.serialization.json.*
import kotlin.math.acos
import kotlin.math.sin
import kotlin.math.sqrt

// glTF matrices are column-major and quaternions use (x, y, z, w).
internal fun multiply(left: DoubleArray, right: DoubleArray) = DoubleArray(16) { i ->
    val row = i % 4
    val col = i - row
    left[row] * right[col] + left[4 + row] * right[col + 1] +
        left[8 + row] * right[col + 2] + left[12 + row] * right[col + 3]
}

private fun unit(q: DoubleArray): DoubleArray {
    val norm = sqrt(q.sumOf { it * it })
    require(norm.isFinite() && norm > 0) { "Invalid GLB rotation" }
    return DoubleArray(4) { q[it] / norm }
}

private fun slerp(a: DoubleArray, b: DoubleArray, t: Double): DoubleArray {
    val dot = a.indices.sumOf { a[it] * b[it] }
    val sign = if (dot < 0) -1 else 1
    val angle = acos((sign * dot).coerceAtMost(1.0))
    fun weight(f: Double) = if (angle < 0.0001) f else sin(f * angle) / sin(angle)
    val left = weight(1 - t)
    val right = sign * weight(t)
    return unit(DoubleArray(4) { left * a[it] + right * b[it] })
}

private class Track(glb: GlbData, sampler: JsonObject, private val rotation: Boolean) {
    private val interpolation = sampler.string("interpolation") ?: "LINEAR"
    private val times: DoubleArray
    private val values: Array<DoubleArray>
    val duration get() = times.last()

    init {
        require(interpolation == "STEP" || interpolation == "LINEAR") {
            "Unsupported interpolation $interpolation. Export STEP or LINEAR keys."
        }
        val input = glb.accessor(sampler.int("input"), "SCALAR", FLOAT)
        val output = glb.accessor(sampler.int("output"), if (rotation) "VEC4" else "VEC3", FLOAT)
        require(input.count == output.count) { "Mismatched keyframe counts" }
        times = DoubleArray(input.count) { input[it] }
        require(times.first() >= 0 && (1..times.lastIndex).all { times[it] > times[it - 1] }) {
            "GLB key times must be nonnegative and strictly increasing"
        }
        values = Array(output.count) { if (rotation) unit(output.row(it)) else output.row(it) }
    }

    fun at(time: Double): DoubleArray {
        val index = times.binarySearch(time)
        if (index >= 0) return values[index]
        val next = -index - 1
        if (next == 0) return values.first()
        val a = values[next - 1]
        if (next == times.size || interpolation == "STEP") return a
        val b = values[next]
        val t = (time - times[next - 1]) / (times[next] - times[next - 1])
        return if (rotation) slerp(a, b, t) else DoubleArray(3) { a[it] + (b[it] - a[it]) * t }
    }
}

internal class GlbAnimation(glb: GlbData, animation: JsonObject) {
    private val tracks = mutableMapOf<Pair<Int, String>, Track>()
    val duration: Double

    init {
        for (item in animation.items("channels")) {
            val channel = item.jsonObject
            val target = requireNotNull(channel["target"]).jsonObject
            val id = target.int("node")
            require("matrix" !in glb.json.entry("nodes", id)) { "Animated nodes must use TRS" }
            val path = target.string("path")
            require(path == "translation" || path == "rotation" || path == "scale") {
                "Unsupported animation target $path. Bake morphs to bones before export."
            }
            val key = id to path
            require(key !in tracks) { "Duplicate $path channel for node $id" }
            tracks[key] = Track(glb, animation.entry("samplers", channel.int("sampler")), path == "rotation")
        }
        require(tracks.isNotEmpty()) { "Animation has no channels" }
        duration = tracks.values.maxOf { it.duration }
    }

    fun value(id: Int, path: String, time: Double) = tracks[id to path]?.at(time)
}

/** A parent-first traversal of the selected scene. All poses use the same origin. */
internal class GlbScene(private val root: JsonObject) {
    private val parents = linkedMapOf<Int, Int>()
    val nodes: Set<Int> get() = parents.keys

    init {
        val scene = root.entry("scenes", root.int("scene", 0))
        fun visit(id: Int, parent: Int) {
            require(id !in parents) { "Cycle or duplicate parent at node $id" }
            val node = root.entry("nodes", id)
            require("matrix" !in node || ("translation" !in node && "rotation" !in node && "scale" !in node)) {
                "Node $id specifies both matrix and TRS"
            }
            parents[id] = parent
            for (child in node.items("children")) visit(child.jsonPrimitive.int, id)
        }
        for (node in scene.items("nodes")) visit(node.jsonPrimitive.int, -1)
    }

    fun transforms(animation: GlbAnimation?, time: Double): Map<Int, DoubleArray> {
        val world = mutableMapOf<Int, DoubleArray>()
        for ((id, parent) in parents) {
            val node = root.entry("nodes", id)
            val local = node.vector("matrix", 16) ?: trs(node, id, animation, time)
            world[id] = if (parent < 0) local else multiply(world.getValue(parent), local)
        }
        return world
    }

    private fun trs(node: JsonObject, id: Int, animation: GlbAnimation?, time: Double): DoubleArray {
        fun value(key: String, size: Int) = animation?.value(id, key, time) ?: node.vector(key, size)
        val p = value("translation", 3) ?: DoubleArray(3)
        val s = value("scale", 3) ?: doubleArrayOf(1.0, 1.0, 1.0)
        val (x, y, z, w) = unit(value("rotation", 4) ?: doubleArrayOf(0.0, 0.0, 0.0, 1.0))
        return doubleArrayOf(
            (1 - 2*y*y - 2*z*z)*s[0], (2*x*y + 2*w*z)*s[0], (2*x*z - 2*w*y)*s[0], 0.0,
            (2*x*y - 2*w*z)*s[1], (1 - 2*x*x - 2*z*z)*s[1], (2*y*z + 2*w*x)*s[1], 0.0,
            (2*x*z + 2*w*y)*s[2], (2*y*z - 2*w*x)*s[2], (1 - 2*x*x - 2*y*y)*s[2], 0.0,
            p[0], p[1], p[2], 1.0
        )
    }
}
