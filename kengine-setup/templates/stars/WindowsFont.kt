@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import kotlinx.cinterop.toKString
import sdl3.SDL_getenv

fun desktopMonoFont(): String {
    val windows = SDL_getenv("windir")?.toKString() ?: "C:/Windows"
    return "$windows/Fonts/consola.ttf"
}
