@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import platform.AppKit.*
import platform.Foundation.*
import platform.posix.*
import sdl3.SDL_KMOD_GUI

internal val host = DesktopHost.MAC
internal val monoFont = host.monoFont
internal const val regularFont = "/System/Library/Fonts/Supplemental/Arial.ttf"
internal const val boldFont = "/System/Library/Fonts/Supplemental/Arial Bold.ttf"
internal const val openLabel = "Show in Finder"
internal val shortcutMask = SDL_KMOD_GUI.toInt()

internal fun homeDirectory() = NSHomeDirectory()
internal fun bundledEngine(base: String) = "$base/kengine"
internal fun copyTree(source: String, destination: String) =
    NSFileManager.defaultManager.copyItemAtPath(source, destination, null)
internal fun removeTree(path: String) = NSFileManager.defaultManager.removeItemAtPath(path, null)
internal fun publish(source: String, destination: String) =
    renamex_np(source, destination, RENAME_EXCL.toUInt()) == 0

internal fun showFolder(path: String) = NSWorkspace.sharedWorkspace.openURL(NSURL.fileURLWithPath(path))
internal fun paste() = NSPasteboard.generalPasteboard.stringForType(NSPasteboardTypeString)

internal fun SetupWindow.pickDirectory() {
    val panel = NSOpenPanel.openPanel()
    panel.canChooseFiles = false
    panel.canChooseDirectories = true
    panel.canCreateDirectories = true
    panel.allowsMultipleSelection = false
    panel.directoryURL = NSURL.fileURLWithPath(directory)
    panel.prompt = "Choose folder"
    if (panel.runModal() == NSModalResponseOK) {
        directory = panel.URL?.path ?: directory
        error = null
    }
}

internal fun copy(text: String) {
    NSPasteboard.generalPasteboard.apply {
        clearContents()
        setString(text, forType = NSPasteboardTypeString)
    }
}
