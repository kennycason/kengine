@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package setup

import platform.Foundation.*
import platform.posix.*

private val files = NSFileManager.defaultManager
private fun read(path: String): String = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
    ?: error("Cannot read $path")

fun absolute(path: String): String = NSURL.fileURLWithPath(path).URLByStandardizingPath?.path
    ?: error("Invalid directory")

// Gradle writes into the composite build. Keep it outside the signed app
// and pin existing games to their original engine across app updates.
private fun installEngine(bundled: String): Checkout {
    val revision = read("$bundled/revision").trim()
    require(revision.matches(Regex("[0-9a-f]{40}"))) { "Invalid bundled engine revision." }
    val home = NSHomeDirectory()
    val directory = "$home/.kengine/engines/$revision"
    val root = "$directory/kengine"
    if (!files.fileExistsAtPath(root)) {
        check(files.createDirectoryAtPath(directory, true, null, null)) { "Cannot create $directory" }
        val stage = "$directory/.${NSUUID().UUIDString}"
        try {
            check(files.copyItemAtPath(bundled, stage, null)) { "Cannot copy the bundled engine." }
            // A second launch can finish installing this revision first.
            check(renamex_np(stage, root, RENAME_EXCL.toUInt()) == 0 || files.fileExistsAtPath(root)) {
                "Cannot install the engine in $directory"
            }
        } finally {
            files.removeItemAtPath(stage, null)
        }
    }
    check(read("$root/revision").trim() == revision) { "Unexpected engine revision at $root" }
    return Checkout(root, home)
}

fun findCheckout(): Checkout {
    NSBundle.mainBundle.resourcePath?.let { resources ->
        if (files.fileExistsAtPath("$resources/kengine/revision")) return installEngine("$resources/kengine")
    }
    val executable = NSProcessInfo.processInfo.arguments.first() as String
    for (start in listOf(absolute(executable), files.currentDirectoryPath)) {
        var dir = start
        while (dir.contains('/')) {
            if (files.fileExistsAtPath("$dir/kengine-setup/build.gradle.kts")) return Checkout(dir)
            dir = dir.substringBeforeLast('/')
        }
    }
    error("Run Setup from your Kengine checkout.")
}

class Checkout(val root: String, val parent: String = root.substringBeforeLast('/').ifEmpty { "/" }) {

    // A quick local hint only. Gradle validates the actual compiler and Docker SDK on build.
    fun compilerHint(console: String): String {
        val target = if (console == "switch") "switch_arm64" else "n64_mips32"
        val path = "$root/kengine-kotlin/local.properties"
        val settings = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)?.lines().orEmpty()
        fun value(key: String) = settings.lastOrNull {
            it.substringBefore('=').trim() == "kengine.$console.$key"
        }?.substringAfter('=')?.trim()
        val home = value("kotlinNativeHome")
        return when {
            value("kotlinTarget") != target -> "Set kengine.$console.kotlinTarget to $target."
            home == null || !files.isExecutableFileAtPath("$home/bin/kotlinc-native") ||
                !files.isExecutableFileAtPath("$home/bin/cinterop") -> "Configure the compiler in kengine-kotlin/local.properties."
            console == "switch" -> "Switch compiler found. Building an NRO needs devkitPro."
            else -> "N64 compiler found. Start Docker before building a ROM."
        }
    }

    fun generate(game: Project, directory: String): String {
        val parentPath = absolute(directory)
        val destination = "$parentPath/${game.slug}"
        game.problem()?.let { throw IllegalArgumentException(it) }
        check(!files.fileExistsAtPath(destination)) { "That folder already exists. Choose another name or location." }
        val contents = game.render { read("$root/$it") }
        val stage = "$parentPath/.kengine-${NSUUID().UUIDString}"
        check(mkdir(stage, S_IRWXU.toUShort()) == 0) { "Cannot create a project here. Choose a writable folder." }
        try {
            fun output(name: String): String {
                val path = "$stage/$name"
                check(files.createDirectoryAtPath(path.substringBeforeLast('/'), true, null, null)) {
                    "Cannot create folder for $name"
                }
                return path
            }
            fun write(name: String, text: String) {
                check(NSString.create(string = text).writeToFile(output(name), false, NSUTF8StringEncoding, null)) {
                    "Cannot write $name"
                }
            }
            contents.forEach { (path, text) -> write(path, text) }
            if ("$parentPath/kengine" != root) write("kengine.local", "$root\n")
            for (path in wrapper) {
                check(files.copyItemAtPath("$root/$path", output(path), null)) { "Cannot copy $path" }
            }
            for (path in listOfNotNull("gradlew", game.console?.let { "build-$it.sh" })) {
                val executable = S_IRWXU or S_IRGRP or S_IXGRP or S_IROTH or S_IXOTH
                check(chmod("$stage/$path", executable.toUShort()) == 0) { "Cannot make $path executable" }
            }
            // Atomically publish on the same volume. Never replace a racing file, link or empty folder.
            check(renamex_np(stage, destination, RENAME_EXCL.toUInt()) == 0) {
                "Cannot create ${game.slug}. Check for an existing folder or link."
            }
        } catch (failure: Throwable) {
            files.removeItemAtPath(stage, null)
            throw failure
        }
        return destination
    }
}
