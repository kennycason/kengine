@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.kengine.storage.DEFAULT_PORTABLE_STORAGE_RECORD_LIMIT
import com.kengine.storage.PortableStorage
import com.kengine.storage.PortableStorageKey
import kengine.n64host.kengine_n64_storage_delete
import kengine.n64host.kengine_n64_storage_exists
import kengine.n64host.kengine_n64_storage_load
import kengine.n64host.kengine_n64_storage_save
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned

private const val N64_STORAGE_KEY_PREFIX_MAX_LENGTH = 16
private const val N64_STORAGE_KEY_MAX_LENGTH = 31

class N64PortableStorage(
    namespace: String,
    private val maxRecordSize: Int = DEFAULT_PORTABLE_STORAGE_RECORD_LIMIT
) : PortableStorage {
    private val keyPrefix = sanitizeKeyPrefix(namespace)

    override fun load(key: String): ByteArray? {
        val hostKey = hostKey(key) ?: return null
        val size = kengine_n64_storage_load(hostKey, null, 0)
        if (size < 0 || size > maxRecordSize) return null
        val destination = ByteArray(size)
        if (size == 0) return destination
        val read = destination.usePinned { pinned ->
            kengine_n64_storage_load(hostKey, pinned.addressOf(0), destination.size)
        }
        if (read != size) {
            return null
        }
        return destination
    }

    override fun save(key: String, value: ByteArray): Boolean {
        if (value.size > maxRecordSize) {
            return false
        }
        val hostKey = hostKey(key) ?: return false
        val result = if (value.isEmpty()) {
            kengine_n64_storage_save(hostKey, null, 0)
        } else {
            value.usePinned { pinned ->
                kengine_n64_storage_save(hostKey, pinned.addressOf(0), value.size)
            }
        }
        return result == 1
    }

    override fun delete(key: String): Boolean {
        val hostKey = hostKey(key) ?: return false
        return kengine_n64_storage_delete(hostKey) == 1
    }

    override fun exists(key: String): Boolean {
        val hostKey = hostKey(key) ?: return false
        return kengine_n64_storage_exists(hostKey) == 1
    }

    private var cachedKey = ""
    private var cachedHostKey = ""

    private fun hostKey(key: String): String? {
        if (key == cachedKey && key.isNotEmpty()) return cachedHostKey
        PortableStorageKey.requireValid(key)
        if (keyPrefix.length + 1 + key.length > N64_STORAGE_KEY_MAX_LENGTH) return null
        val hostKey = "$keyPrefix.$key"
        cachedKey = key
        cachedHostKey = hostKey
        return hostKey
    }
}

private fun sanitizeKeyPrefix(namespace: String): String {
    val sanitized = namespace.map { char ->
        if (
            char in 'a'..'z' ||
            char in 'A'..'Z' ||
            char in '0'..'9' ||
            char == '_' ||
            char == '-'
        ) {
            char
        } else {
            '_'
        }
    }.joinToString("").trim('_', '-')
    return sanitized.ifEmpty { "kengine" }.take(N64_STORAGE_KEY_PREFIX_MAX_LENGTH)
}
