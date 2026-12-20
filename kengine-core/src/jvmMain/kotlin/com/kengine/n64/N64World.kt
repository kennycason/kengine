package com.kengine.n64

import com.kengine.three.HeightField3D
import com.kengine.three.SolidBox3D
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Offline, opaque flat-color geometry for the libdragon GL host. Integers are
 * game units. Pass colors as 0xRRGGBB. No geometry builder runs on the console.
 */
class N64World {
    companion object {
        // The host allocates only the slots declared in the generated header.
        const val MAX_RESIDENT_MESHES = 64
    }

    private val meshes = linkedMapOf<Int, Mesh>()

    private val rooms = linkedMapOf<Int, ByteArray>()

    /** Permanently resident geometry, available to both world and instance commands. */
    fun mesh(id: Int, build: Mesh.() -> Unit) {
        require(meshes.size < MAX_RESIDENT_MESHES) {
            "Exceeded $MAX_RESIDENT_MESHES resident meshes. Bake static scenery with room()."
        }
        meshes[id] = buildMesh(id, build)
    }

    /** A world command loads one room at a time from DragonFS. */
    fun room(id: Int, build: Mesh.() -> Unit) {
        rooms[id] = buildMesh(id, build).pack(id)
    }

    private fun buildMesh(id: Int, build: Mesh.() -> Unit): Mesh {
        require(id != 0 && id !in meshes && id !in rooms) { "Missing or duplicate mesh ID $id" }
        val mesh = Mesh().apply(build)
        require(mesh.faces.isNotEmpty()) { "Mesh $id has no triangles" }
        return mesh
    }

    /** Write alongside [header] and supply to the game's worldRoomPack property. */
    fun roomPack(): ByteArray = ByteArrayOutputStream().apply {
        rooms.values.forEach { write(it) }
    }.toByteArray()

    /** Raw payload sizes. Linker padding, descriptors and GL display lists are extra. */
    fun report(): String {
        val geometryBytes = meshes.values.sumOf {
            it.vertices.size * 6 + it.triangleCount * 16 + it.faces.size * 4
        }
        val largest = rooms.values.maxOfOrNull { it.size } ?: 0
        return "${meshes.size}/$MAX_RESIDENT_MESHES resident meshes ($geometryBytes bytes), " +
            "${rooms.size} streamed rooms (${rooms.values.sumOf { it.size }} bytes), " +
            "$largest bytes in the shared room buffer"
    }

    data class Point(val x: Int, val y: Int, val z: Int) {
        init {
            require(x in -32768..32767 && y in -32768..32767 && z in -32768..32767) {
                "N64 vertices must fit in signed 16 bits"
            }
        }
    }

    class Mesh internal constructor() {
        internal val vertices = linkedMapOf<Point, Int>()
        internal val faces = linkedMapOf<Int, MutableList<Int>>()

        private fun index(point: Point): Int = vertices.getOrPut(point) {
            require(vertices.size < 65536) { "N64 GL indices must fit in unsigned 16 bits" }
            vertices.size
        }

        fun triangle(rgb: Int, a: Point, b: Point, c: Point) {
            require(rgb in 0..0xffffff)
            require(a != b && a != c && b != c) { "Repeated triangle vertex" }
            val indices = faces.getOrPut(rgb) { mutableListOf() }
            indices.add(index(a))
            indices.add(index(b))
            indices.add(index(c))
        }

        fun quad(rgb: Int, a: Point, b: Point, c: Point, d: Point) {
            triangle(rgb, a, b, c)
            triangle(rgb, a, c, d)
        }

        /**
         * Sample the same terrain as the motor at the supplied grid edges.
         * Include each slope break. The interior of each triangle is planar.
         */
        fun terrain(
            ground: HeightField3D, xs: IntArray, zs: IntArray,
            color: (column: Int, row: Int) -> Int
        ) {
            fun increasing(edges: IntArray) = edges.size >= 2 &&
                (1..edges.lastIndex).all { edges[it] > edges[it - 1] }
            require(increasing(xs) && increasing(zs)) { "Terrain needs increasing X and Z edges" }
            fun row(z: Int) = Array(xs.size) { i -> Point(xs[i], ground.heightAt(xs[i], z), z) }
            var previous = row(zs[0])
            for (j in 0 until zs.lastIndex) {
                val next = row(zs[j + 1])
                for (i in 0 until xs.lastIndex) {
                    quad(color(i, j), previous[i], next[i], next[i + 1], previous[i + 1])
                }
                previous = next
            }
        }

        fun box(bounds: SolidBox3D, rgb: Int) =
            box(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ, rgb)

        /** Separate shades on the side faces give depth without runtime lights. */
        fun box(x0: Int, y0: Int, z0: Int, x1: Int, y1: Int, z1: Int, rgb: Int) {
            require(x0 < x1 && y0 < y1 && z0 < z1)
            val a = Point(x0, y0, z0)
            val b = Point(x1, y0, z0)
            val c = Point(x1, y0, z1)
            val d = Point(x0, y0, z1)
            val e = a.copy(y = y1)
            val f = b.copy(y = y1)
            val g = c.copy(y = y1)
            val h = d.copy(y = y1)
            val dark = (rgb and 0xfefefe) ushr 1
            val mid = dark + ((rgb and 0xfcfcfc) ushr 2)
            quad(rgb, e, h, g, f)
            quad(mid, d, c, g, h)
            quad(mid, b, a, e, f)
            quad(dark, a, d, h, e)
            quad(dark, c, b, f, g)
            quad(dark, a, b, c, d)
        }

        internal val triangleCount get() = faces.values.sumOf { it.size / 3 }

        internal fun triangles(emit: (Int, Int, Int, Int) -> Unit) {
            faces.values.forEachIndexed { material, indices ->
                for (j in indices.indices step 3) emit(indices[j], indices[j + 1], indices[j + 2], material)
            }
        }

        internal fun abgr(rgb: Int) =
            -0x1000000 or ((rgb and 255) shl 16) or (rgb and 0xff00) or (rgb ushr 16)

        // Big-endian N64 words. Keep each section and the next room aligned for DMA.
        internal fun pack(id: Int): ByteArray {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(id)
                out.writeInt(vertices.size)
                out.writeInt(triangleCount)
                out.writeInt(faces.size)
                for (p in vertices.keys) {
                    out.writeShort(p.x)
                    out.writeShort(p.y)
                    out.writeShort(p.z)
                }
                while (out.size() % 16 != 0) out.writeByte(0)
                // glDrawElements consumes the indices in place. Each color gets one run.
                for (indices in faces.values) for (index in indices) out.writeShort(index)
                while (out.size() % 16 != 0) out.writeByte(0)
                for ((rgb, indices) in faces) {
                    out.writeInt(indices.size)
                    out.writeInt(abgr(rgb))
                }
                while (out.size() % 16 != 0) out.writeByte(0)
            }
            return bytes.toByteArray()
        }
    }

    /** Emit indexed position rows and contiguous material batches in first-use order. */
    fun header(): String = buildString {
        require(meshes.isNotEmpty() || rooms.isNotEmpty())
        appendLine("#pragma once")
        appendLine("#include \"kengine_n64_world_mesh_types.h\"")
        appendLine("#define KENGINE_N64_RESIDENT_MESH_COUNT ${meshes.size}")
        val records = mutableListOf<String>()
        meshes.entries.forEachIndexed { i, (id, mesh) ->
            val name = "mesh_$i"
            appendLine("static const int16_t ${name}_xyz[] = {")
            for (p in mesh.vertices.keys) appendLine("    ${p.x}, ${p.y}, ${p.z},")
            appendLine("};")
            appendLine("static const int ${name}_tri[] = {")
            mesh.triangles { a, b, c, material -> appendLine("    $a, $b, $c, $material,") }
            appendLine("};")
            appendLine("static const int ${name}_colors[] = {")
            for (rgb in mesh.faces.keys) appendLine("    ${mesh.abgr(rgb)},")
            appendLine("};")
            records += "    { $id, ${mesh.vertices.size}, ${mesh.triangleCount}, ${mesh.faces.size}, 3, 0, " +
                "${name}_xyz, ${name}_tri, ${name}_colors, 0 },"
        }
        if (records.isNotEmpty()) {
            appendLine("static const KengineWorldMesh meshes[] = {")
            records.forEach { appendLine(it) }
            appendLine("};")
        }
        appendLine("static const KengineWorldMesh* kengine_find_world_mesh(int id) {")
        if (records.isNotEmpty()) {
            appendLine("    for (int i = 0; i < ${meshes.size}; ++i) if (meshes[i].mesh_id == id) return &meshes[i];")
        }
        appendLine("    return 0;")
        appendLine("}")
        if (rooms.isNotEmpty()) {
            appendLine("#define KENGINE_ROOM_BYTES ${rooms.values.maxOf { it.size }}")
            appendLine("static const KengineRoomEntry kengine_rooms[] = {")
            var offset = 0
            for ((id, bytes) in rooms) {
                appendLine("    { $id, $offset, ${bytes.size} },")
                offset = Math.addExact(offset, bytes.size)
            }
            appendLine("};")
            appendLine("#define KENGINE_ROOM_PACK_BYTES $offset")
        }
    }
}
