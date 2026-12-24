@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import kotlinx.cinterop.*
import sdl3.*

private fun read(path: String): String {
    val data = SDL_LoadFile(path, null) ?: error("Cannot read $path")
    return try { data.reinterpret<ByteVar>().toKString() } finally { SDL_free(data) }
}

// Gradle writes into the composite build. Pin games to their original engine
// in a writable location independent of Setup upgrades and uninstalls.
private fun installEngine(bundled: String): Checkout {
    val revision = read("$bundled/revision").trim()
    require(revision.matches(Regex("[0-9a-f]{40}"))) { "Invalid bundled engine revision." }
    val home = homeDirectory()
    val directory = "$home/.kengine/engines/$revision"
    val root = "$directory/kengine"
    if (!exists(root)) {
        check(SDL_CreateDirectory(directory)) { "Cannot create $directory" }
        val stage = stageIn(directory)
        try {
            check(copyTree(bundled, "$stage/kengine")) { "Cannot copy the bundled engine." }
            // A second launch can finish installing this revision first.
            check(publish("$stage/kengine", root) || exists(root)) {
                "Cannot install the engine in $directory"
            }
        } finally {
            removeTree(stage)
        }
    }
    check(read("$root/revision").trim() == revision) { "Unexpected engine revision at $root" }
    return Checkout(root, home)
}

fun findCheckout(): Checkout {
    val basePath = SDL_GetBasePath()?.toKString() ?: error("Cannot locate Setup.")
    val base = host.normalizePath(basePath).trimEnd('/')
    val bundled = bundledEngine(base)
    if (exists("$bundled/revision")) return installEngine(bundled)
    for (start in listOf(base, absolute("."))) {
        var dir = start
        while (dir.contains('/')) {
            if (exists("$dir/kengine-setup/build.gradle.kts")) return Checkout(dir)
            dir = dir.substringBeforeLast('/')
        }
    }
    error("Run Setup from your Kengine checkout.")
}

class Checkout(val root: String, val parent: String = host.parentDirectory(root)) {

    // A quick local hint only. Gradle validates the actual compiler and Docker SDK on build.
    fun compilerHint(console: String): String {
        val target = if (console == "switch") "switch_arm64" else "n64_mips32"
        val path = "$root/kengine-kotlin/local.properties"
        val settings = if (isReadable(path)) read(path).lines() else emptyList()
        fun value(key: String) = settings.lastOrNull {
            it.substringBefore('=').trim() == "kengine.$console.$key"
        }?.substringAfter('=')?.trim()
        val home = value("kotlinNativeHome")
        return when {
            value("kotlinTarget") != target -> "Set kengine.$console.kotlinTarget to $target."
            home == null || !isExecutable("$home/bin/kotlinc-native") ||
                !isExecutable("$home/bin/cinterop") -> "Configure the compiler in kengine-kotlin/local.properties."
            console == "switch" -> "Switch compiler found. Building an NRO needs devkitPro."
            else -> "N64 compiler found. Start Docker before building a ROM."
        }
    }

    fun generate(game: Project, directory: String): String {
        val parentPath = absolute(directory).trimEnd('/')
        val destination = "$parentPath/${game.slug}"
        game.problem(host)?.let { throw IllegalArgumentException(it) }
        check(!exists(destination)) { "That folder already exists. Choose another name or location." }
        val contents = game.render(host) { read("$root/$it") }
        val stage = stageIn(parentPath)
        try {
            fun output(name: String): String {
                val path = "$stage/$name"
                check(SDL_CreateDirectory(path.substringBeforeLast('/'))) {
                    "Cannot create folder for $name"
                }
                return path
            }
            fun write(name: String, text: String) {
                val bytes = text.encodeToByteArray()
                check(SDL_SaveFile(output(name), bytes.refTo(0), bytes.size.toULong())) {
                    "Cannot write $name"
                }
            }
            contents.forEach { (path, text) -> write(path, text) }
            if ("$parentPath/kengine" != root) write("kengine.local", "$root\n")
            for (path in wrapper) {
                check(SDL_CopyFile("$root/$path", output(path))) { "Cannot copy $path" }
            }
            for (path in listOfNotNull("gradlew", game.console?.let { "build-$it.sh" })) {
                check(markExecutable("$stage/$path")) { "Cannot make $path executable" }
            }
            // Atomically publish on the same volume. Never replace a racing file, link or empty folder.
            check(publish(stage, destination)) {
                "Cannot create ${game.slug}. Check for an existing folder or link."
            }
        } catch (failure: Throwable) {
            removeTree(stage)
            throw failure
        }
        return destination
    }
}
