@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import kotlinx.cinterop.*
import platform.linux.SYS_renameat2
import platform.posix.*
import sdl3.*

internal val host = DesktopHost.LINUX
internal val monoFont = host.monoFont
internal const val regularFont = "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"
internal const val boldFont = "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"
internal const val openLabel = "Open folder"
internal val shortcutMask = SDL_KMOD_CTRL.toInt()

internal fun homeDirectory() = getenv("HOME")?.toKString()?.takeIf { it.startsWith('/') }
    ?: error("Set HOME to your home directory.")
internal fun bundledEngine(base: String) = "$base/../share/kengine-setup/kengine"

// Pass paths as separate arguments, including spaces and shell metacharacters.
private fun runProgram(vararg args: String): Boolean = memScoped {
    val argv = allocArray<CPointerVar<ByteVar>>(args.size + 1)
    args.forEachIndexed { i, arg -> argv[i] = arg.cstr.getPointer(this) }
    argv[args.size] = null
    val process = SDL_CreateProcess(argv, false) ?: return false
    try {
        val status = alloc<IntVar>()
        SDL_WaitProcess(process, true, status.ptr) && status.value == 0
    } finally {
        SDL_DestroyProcess(process)
    }
}

internal fun copyTree(source: String, destination: String) =
    runProgram("/usr/bin/cp", "-R", "--", source, destination)
internal fun removeTree(path: String) = runProgram("/usr/bin/rm", "-rf", "--", path)

internal fun publish(source: String, destination: String): Boolean = memScoped {
    // Kotlin/Native's Linux sysroot predates the glibc renameat2 wrapper.
    val AT_FDCWD = -100
    val noReplace = 1
    syscall(SYS_renameat2.toLong(), AT_FDCWD, source.cstr.getPointer(this),
        AT_FDCWD, destination.cstr.getPointer(this), noReplace) == 0L
}

internal fun showFolder(path: String) = runProgram("/usr/bin/xdg-open", path)
internal fun copy(text: String) = SDL_SetClipboardText(text)
internal fun paste() = readSdlClipboard()
internal fun SetupWindow.pickDirectory() = pickSdlFolder("Cannot open folder chooser. Check your desktop portal.")
