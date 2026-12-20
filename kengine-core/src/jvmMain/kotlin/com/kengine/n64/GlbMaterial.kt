package com.kengine.n64

import kotlinx.serialization.json.*
import javax.imageio.ImageIO
import kotlin.math.pow
import kotlin.math.roundToInt

private fun wrap(mode: Int) = when (mode) {
    10497 -> "REPEAT"
    33071 -> "CLAMP_TO_EDGE"
    33648 -> "MIRRORED_REPEAT"
    else -> throw IllegalArgumentException("Unknown GLB texture wrap $mode")
}

// glTF stores color factors in linear space and base color images in sRGB.
private fun tint(byte: Int, factor: Double): Int {
    if (factor == 1.0) return byte
    val c = byte / 255.0
    val linear = factor * if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    val srgb = if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1.0 / 2.4) - 0.055
    return (srgb * 255).roundToInt()
}

internal class GlbMaterial(glb: GlbData, spec: JsonObject, val index: Int) {
    val color: Int
    val texture: MeshTexture?
    val indices = mutableListOf<Int>()

    init {
        require(index < 32) { "N64 GL supports 32 material slots per imported mesh" }
        val pbr = spec["pbrMetallicRoughness"]?.jsonObject ?: JsonObject(emptyMap())
        val factor = pbr.vector("baseColorFactor", 4) ?: DoubleArray(4) { 1.0 }
        require(factor.all { it in 0.0..1.0 }) { "Invalid baseColorFactor" }
        color = -0x1000000 or (tint(255, factor[2]) shl 16) or
            (tint(255, factor[1]) shl 8) or tint(255, factor[0])
        val mode = spec.string("alphaMode") ?: "OPAQUE"
        require(mode == "OPAQUE" || mode == "MASK") { "Use OPAQUE or MASK materials, got $mode" }
        val cutoff = spec["alphaCutoff"]?.jsonPrimitive?.double ?: 0.5
        require(cutoff.isFinite() && cutoff >= 0.0)
        val info = pbr["baseColorTexture"]?.jsonObject
        if (info == null) {
            require(mode != "MASK" || factor[3] >= cutoff) { "Fully masked flat material $index" }
            texture = null
        } else {
            require(info.int("texCoord", 0) == 0 && info["extensions"]?.jsonObject?.containsKey("KHR_texture_transform") != true) {
                "Bake UV transforms into TEXCOORD_0 before export"
            }
            val source = glb.json.entry("textures", info.int("index"))
            val sampler = if ("sampler" in source) glb.json.entry("samplers", source.int("sampler")) else JsonObject(emptyMap())
            val image = glb.json.entry("images", source.int("source"))
            require("uri" !in image && image.string("mimeType") in listOf("image/png", "image/jpeg")) {
                "Embed PNG or JPEG textures in the GLB"
            }
            val data = glb.view(image.int("bufferView"))
            val bytes = ByteArray(data.remaining())
            data.get(bytes)
            val bitmap = requireNotNull(ImageIO.read(bytes.inputStream())) { "Cannot decode material $index" }
            // Keep each RGBA16 texture within 2 KiB. glTF's UV origin is already top left.
            val width = Integer.highestOneBit(minOf(32, bitmap.width))
            val height = Integer.highestOneBit(minOf(32, bitmap.height))
            val pixels = IntArray(width * height) { i ->
                val x = (2 * (i % width) + 1) * bitmap.width / (2 * width)
                val y = (2 * (i / width) + 1) * bitmap.height / (2 * height)
                val argb = bitmap.getRGB(x, y)
                val r = tint((argb ushr 16) and 255, factor[0]) ushr 3
                val g = tint((argb ushr 8) and 255, factor[1]) ushr 3
                val b = tint(argb and 255, factor[2]) ushr 3
                val a = if (mode == "OPAQUE" || (argb ushr 24) * factor[3] / 255 >= cutoff) 1 else 0
                (r shl 11) or (g shl 6) or (b shl 1) or a
            }
            texture = MeshTexture(index, width, height, mode == "MASK",
                wrap(sampler.int("wrapS", 10497)), wrap(sampler.int("wrapT", 10497)), pixels)
        }
    }
}
