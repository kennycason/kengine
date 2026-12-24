@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import kotlinx.cinterop.*
import platform.posix.*

internal fun absolute(path: String): String {
    val resolved = realpath(path, null) ?: error("Invalid directory: $path")
    return try { resolved.toKString() } finally { free(resolved) }
}

internal fun stageIn(parent: String): String = memScoped {
    mkdtemp("$parent/.kengine-XXXXXX".cstr.getPointer(this))?.toKString()
        ?: error("Cannot create a project here. Choose a writable folder.")
}

internal fun exists(path: String) = access(path, F_OK) == 0
internal fun isReadable(path: String) = access(path, R_OK) == 0
internal fun isExecutable(path: String) = access(path, X_OK) == 0

internal fun markExecutable(path: String): Boolean {
    val mode = S_IRWXU or S_IRGRP or S_IXGRP or S_IROTH or S_IXOTH
    return chmod(path, mode.convert()) == 0
}
