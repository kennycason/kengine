package com.kengine.n64

/** One row per source vertex. UV seams must survive even when positions coincide. */
internal class ResidentMesh(val vertices: ShortArray, val layout: MeshLayout)

/** Shared by every pose of one model, including poses from different clips. */
internal class MeshLayout(
    val triangles: IntArray,
    val colors: IntArray,
    val textures: List<MeshTexture> = emptyList()
) {
    val stride = if (textures.isEmpty()) 3 else 5
    val bytes = (triangles.size + colors.size) * 4 + textures.sumOf { it.pixels.size * 2 }
}

internal class MeshTexture(
    val material: Int,
    val width: Int,
    val height: Int,
    val masked: Boolean,
    val wrapS: String,
    val wrapT: String,
    val pixels: IntArray
)

private fun StringBuilder.table(type: String, name: String, values: IntArray, columns: Int) {
    appendLine("static const $type $name[] = {")
    for (i in values.indices) {
        if (i % columns == 0) append("   ")
        append(' ').append(values[i]).append(',')
        if (i % columns == columns - 1 || i == values.lastIndex) appendLine()
    }
    appendLine("};")
}

private fun StringBuilder.writeLayout(name: String, layout: MeshLayout) {
    table("int", "${name}_tri", layout.triangles, 4)
    table("int", "${name}_colors", layout.colors, 1)
    if (layout.textures.isEmpty()) return
    layout.textures.forEachIndexed { i, texture ->
        table("uint16_t", "${name}_tex_$i", texture.pixels, 16)
    }
    appendLine("static const KengineWorldTexture ${name}_textures[] = {")
    layout.textures.forEachIndexed { i, t ->
        val mode = if (t.masked) "MASKED" else "OPAQUE"
        appendLine("    { ${t.material}, ${t.width}, ${t.height}, KENGINE_WORLD_TEXTURE_RGBA16, " +
            "KENGINE_WORLD_MATERIAL_$mode, KENGINE_WORLD_TEXTURE_${t.wrapS}, " +
            "KENGINE_WORLD_TEXTURE_${t.wrapT}, ${name}_tex_$i },")
    }
    appendLine("};")
}

internal fun StringBuilder.writeResidents(meshes: Map<Int, ResidentMesh>) {
    appendLine("#define KENGINE_N64_RESIDENT_MESH_COUNT ${meshes.size}")
    if (meshes.isEmpty()) return
    // The GL host reuses texture uploads by descriptor pointer identity.
    val names = mutableMapOf<MeshLayout, String>()
    val records = mutableListOf<String>()
    meshes.entries.forEachIndexed { i, (id, mesh) ->
        val name = "mesh_$i"
        val layout = mesh.layout
        val rows = mesh.vertices
        table("int16_t", "${name}_xyz", IntArray(rows.size) { rows[it].toInt() }, layout.stride)
        val shared = names.getOrPut(layout) {
            writeLayout(name, layout)
            name
        }
        val textures = if (layout.textures.isEmpty()) "0" else "${shared}_textures"
        records += "    { $id, ${rows.size / layout.stride}, ${layout.triangles.size / 4}, " +
            "${layout.colors.size}, ${layout.stride}, ${layout.textures.size}, " +
            "${name}_xyz, ${shared}_tri, ${shared}_colors, $textures },"
    }
    appendLine("static const KengineWorldMesh meshes[] = {")
    records.forEach { appendLine(it) }
    appendLine("};")
}
