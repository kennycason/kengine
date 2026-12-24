@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.uuid.ExperimentalUuidApi::class)

package setup

import kotlinx.cinterop.*
import kotlin.uuid.Uuid
import platform.windows.*
import sdl3.*

internal val host = DesktopHost.WINDOWS
private val fonts get() = "${SDL_getenv("windir")?.toKString() ?: "C:/Windows"}/Fonts"
internal val regularFont get() = "$fonts/segoeui.ttf"
internal val boldFont get() = "$fonts/segoeuib.ttf"
internal val monoFont get() = "$fonts/${host.monoFont}"
internal const val openLabel = "Show in File Explorer"
internal val shortcutMask = SDL_KMOD_CTRL.toInt()

private fun windowsPath(path: String) = path.replace('/', '\\')
private fun attributes(path: String) = GetFileAttributesW(windowsPath(path))
private fun UInt.isDirectory() = this and FILE_ATTRIBUTE_DIRECTORY.toUInt() != 0u
private fun UInt.isReparsePoint() = this and FILE_ATTRIBUTE_REPARSE_POINT.toUInt() != 0u

internal fun absolute(path: String): String = memScoped {
    val capacity = GetFullPathNameW(windowsPath(path), 0u, null, null)
    check(capacity > 0u) { "Invalid directory: $path" }
    val buffer = allocArray<UShortVar>(capacity.toInt())
    val length = GetFullPathNameW(windowsPath(path), capacity, buffer, null)
    check(length in 1u until capacity) { "Invalid directory: $path" }
    val resolved = host.normalizePath(buffer.toKStringFromUtf16())
    val info = attributes(resolved)
    check(info != INVALID_FILE_ATTRIBUTES && info.isDirectory()) { "Invalid directory: $path" }
    resolved
}

internal fun homeDirectory() = absolute(SDL_getenv("USERPROFILE")?.toKString()
    ?: error("Set USERPROFILE to your home directory."))

internal fun bundledEngine(base: String) = "$base/kengine"
internal fun exists(path: String) = attributes(path) != INVALID_FILE_ATTRIBUTES
internal fun isReadable(path: String): Boolean {
    val file = SDL_IOFromFile(path, "rb") ?: return false
    return SDL_CloseIO(file)
}

internal fun isExecutable(path: String) = listOf(".bat", ".exe").any { exists(path + it) }
internal fun markExecutable(path: String) = exists(path)

internal fun stageIn(parent: String): String {
    val stage = "$parent/.kengine-${Uuid.random()}"
    check(CreateDirectoryW(windowsPath(stage), null) != 0) { "Cannot create a project here. Choose a writable folder." }
    return stage
}

internal fun publish(source: String, destination: String) =
    MoveFileExW(windowsPath(source), windowsPath(destination), 0u) != 0

private fun children(path: String): List<String>? {
    val entries = mutableListOf<String>()
    val ref = StableRef.create(entries)
    return try {
        val success = SDL_EnumerateDirectory(path, staticCFunction { data, _, filename ->
            data!!.asStableRef<MutableList<String>>().get().add(filename!!.toKString())
            SDL_EnumerationResult.SDL_ENUM_CONTINUE
        }, ref.asCPointer())
        entries.takeIf { success }
    } finally {
        ref.dispose()
    }
}

internal fun copyTree(source: String, destination: String): Boolean {
    val info = attributes(source)
    if (info == INVALID_FILE_ATTRIBUTES || info.isReparsePoint()) return false
    if (!info.isDirectory()) return SDL_CopyFile(source, destination)
    if (!SDL_CreateDirectory(destination)) return false
    val files = children(source) ?: return false
    return files.all { copyTree("$source/$it", "$destination/$it") }
}

internal fun removeTree(path: String) {
    val info = attributes(path)
    if (info == INVALID_FILE_ATTRIBUTES) return
    if (info.isDirectory()) {
        // Removing the staging directory must never follow junctions or symlinks.
        if (!info.isReparsePoint()) children(path)?.forEach { removeTree("$path/$it") }
        RemoveDirectoryW(windowsPath(path))
    } else {
        DeleteFileW(windowsPath(path))
    }
}

internal fun showFolder(path: String) {
    ShellExecuteW(null, "open", windowsPath(path), null, null, SW_SHOWNORMAL)
}

internal fun copy(text: String) = SDL_SetClipboardText(text)
internal fun paste() = readSdlClipboard()
internal fun SetupWindow.pickDirectory() = pickSdlFolder("Cannot open the Windows folder picker.")
