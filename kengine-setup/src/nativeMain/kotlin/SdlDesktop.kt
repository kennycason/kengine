@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import kotlinx.cinterop.*
import sdl3.*

internal fun readSdlClipboard(): String? {
    val data = SDL_GetClipboardText() ?: return null
    return try { data.toKString() } finally { SDL_free(data) }
}

private class FolderRequest(val window: SetupWindow, val failureMessage: String) {
    var failed = false
    var path: String? = null

    fun finish() {
        if (failed) {
            window.error = failureMessage
        } else {
            // A cancelled Zenity dialog can return a single empty string.
            window.directory = path?.takeIf { it.isNotEmpty() } ?: return
            window.error = null
        }
    }
}

internal fun SetupWindow.pickSdlFolder(failureMessage: String) {
    val request = StableRef.create(FolderRequest(this, failureMessage))
    SDL_ShowOpenFolderDialog(staticCFunction { data, paths, _ ->
        // SDL can deliver the dialog result on a worker thread. Copy the
        // selected path before returning and only edit the form on the UI thread.
        val ref = data!!.asStableRef<FolderRequest>()
        ref.get().failed = paths == null
        ref.get().path = paths?.get(0)?.toKString()
        if (!SDL_RunOnMainThread(staticCFunction { ptr ->
            val result = ptr!!.asStableRef<FolderRequest>()
            result.get().finish()
            result.dispose()
        }, data, false)) ref.dispose()
    }, request.asCPointer(), context.sdl.window, host.normalizePath(directory).trimEnd('/') + "/", false)
}
