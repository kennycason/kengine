package com.kengine.n64

import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

internal fun JsonObject.int(key: String, default: Int? = null): Int =
    this[key]?.jsonPrimitive?.int ?: default ?: throw IllegalArgumentException("Missing $key")

internal fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content
internal fun JsonObject.items(key: String) = this[key]?.jsonArray.orEmpty()
internal fun JsonObject.entry(key: String, index: Int): JsonObject =
    items(key).getOrNull(index)?.jsonObject ?: throw IllegalArgumentException("Missing $key[$index]")

internal fun JsonObject.vector(key: String, size: Int): DoubleArray? {
    val values = this[key]?.jsonArray ?: return null
    require(values.size == size) { "Expected $size values in $key" }
    return DoubleArray(size) { values[it].jsonPrimitive.double.also { v -> require(v.isFinite()) } }
}

/** Only the component encodings used by the N64 baker. */
internal enum class Encoding(val component: Int, val bytes: Int, val normalized: Boolean = false) {
    FLOAT(5126, 4), U8(5121, 1), U16(5123, 2), U32(5125, 4),
    UNORM8(5121, 1, true), UNORM16(5123, 2, true)
}

/** A bounded view of one accessor, including interleaved vertex attributes. */
internal class Accessor(
    private val data: ByteBuffer,
    val count: Int,
    private val offset: Int,
    private val stride: Int,
    private val width: Int,
    private val encoding: Encoding
) {
    operator fun get(row: Int, column: Int = 0): Double {
        require(row in 0 until count && column in 0 until width)
        val index = offset + row * stride + column * encoding.bytes
        return when (encoding) {
            Encoding.FLOAT -> data.getFloat(index).toDouble().also { require(it.isFinite()) { "Non-finite GLB data" } }
            Encoding.U32 -> (data.getInt(index).toLong() and 0xffffffffL).toDouble()
            Encoding.U16 -> (data.getShort(index).toInt() and 65535).toDouble()
            Encoding.U8 -> (data.get(index).toInt() and 255).toDouble()
            Encoding.UNORM8 -> (data.get(index).toInt() and 255) / 255.0
            Encoding.UNORM16 -> (data.getShort(index).toInt() and 65535) / 65535.0
        }
    }

    fun row(index: Int) = DoubleArray(width) { get(index, it) }
}

internal class GlbData(bytes: ByteArray) {
    val json: JsonObject
    private val bin: ByteBuffer

    init {
        val input = ByteBuffer.wrap(bytes).order(LITTLE_ENDIAN)
        require(input.remaining() >= 12 && input.int == 0x46546c67 && input.int == 2 && input.int == bytes.size) {
            "Expected a binary glTF 2.0 file with a valid length"
        }
        fun chunk(type: Int): ByteBuffer {
            require(input.remaining() >= 8) { "Expected JSON and embedded BIN chunks" }
            val length = input.int
            require(input.int == type && length in 0..input.remaining() && length % 4 == 0) { "Invalid GLB chunk" }
            val chunk = input.slice().limit(length).order(LITTLE_ENDIAN)
            input.position(input.position() + length)
            return chunk
        }
        val metadata = chunk(0x4e4f534a)
        json = Json.parseToJsonElement(Charsets.UTF_8.decode(metadata).toString()).jsonObject
        require(json["asset"]?.jsonObject?.string("version") == "2.0") { "Expected glTF 2.0" }
        for (ext in json.items("extensionsRequired")) {
            require(ext.jsonPrimitive.content == "KHR_materials_unlit") { "Unsupported required extension $ext" }
        }
        val buffer = json.entry("buffers", 0)
        require(json.items("buffers").size == 1 && "uri" !in buffer) { "Embed a single buffer in the GLB" }
        bin = chunk(0x004e4942)
        val length = buffer.int("byteLength")
        require(length in 1..bin.limit() && bin.limit() - length <= 3) { "Invalid embedded buffer length" }
        bin.limit(length)
    }

    fun view(id: Int): ByteBuffer {
        val view = json.entry("bufferViews", id)
        val offset = view.int("byteOffset", 0)
        val length = view.int("byteLength")
        require(view.int("buffer") == 0 && length > 0 && offset in 0..(bin.limit() - length)) {
            "bufferView $id outside embedded GLB buffer"
        }
        return bin.duplicate().position(offset).limit(offset + length).slice().order(LITTLE_ENDIAN)
    }

    fun accessor(id: Int, type: String, vararg allowed: Encoding): Accessor {
        val spec = json.entry("accessors", id)
        require("sparse" !in spec && spec.string("type") == type) { "Expected dense $type accessor $id" }
        val normalized = spec["normalized"]?.jsonPrimitive?.boolean ?: false
        val component = spec.int("componentType")
        val encoding = allowed.firstOrNull { it.component == component && it.normalized == normalized }
        require(encoding != null) { "Unsupported encoding for $type accessor $id. Expected ${allowed.toList()}" }
        val width = when (type) {
            "SCALAR" -> 1
            "VEC2" -> 2
            "VEC3" -> 3
            "VEC4" -> 4
            "MAT4" -> 16
            else -> error("Unknown accessor type $type")
        }
        val viewId = spec.int("bufferView")
        val data = view(viewId)
        val view = json.entry("bufferViews", viewId)
        val size = width * encoding.bytes
        val stride = view.int("byteStride", size)
        val count = spec.int("count")
        val offset = spec.int("byteOffset", 0)
        require(count > 0 && offset >= 0 && stride >= size &&
            ("byteStride" !in view || (stride in 4..252 && stride % 4 == 0)) &&
            offset % encoding.bytes == 0 && view.int("byteOffset", 0) % encoding.bytes == 0 &&
            offset + (count - 1L) * stride + size <= data.remaining()) {
            "Invalid stride or range for accessor $id in bufferView $viewId"
        }
        return Accessor(data, count, offset, stride, width, encoding)
    }
}
