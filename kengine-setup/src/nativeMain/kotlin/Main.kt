import setup.*
import kotlin.system.exitProcess

private val starterFlags = host.starters.filter { it != Starter.PORTABLE }.joinToString(" | ") { it.flag }
private val USAGE = "Usage: kengine-setup new \"Game Title\" [--package dev.example.game] [--parent DIR] [--no-n64 | $starterFlags]"

fun main(args: Array<String>) {
    try {
        val checkout by lazy { findCheckout() }
        when (args.firstOrNull()) {
            null, "--smoke" -> openSetup(checkout, args.isNotEmpty())
            "--help" -> println(USAGE)
            "new" -> {
                val title = args.getOrNull(1) ?: error(USAGE)
                var namespace = defaultPackage(title)
                var parent = checkout.parent
                var omitN64 = false
                var selected: Starter? = null
                var i = 2
                while (i < args.size) {
                    when (val flag = args[i++]) {
                        "--parent" -> parent = args.getOrNull(i++) ?: error(USAGE)
                        "--package" -> namespace = args.getOrNull(i++) ?: error(USAGE)
                        "--no-n64" -> omitN64 = true
                        else -> {
                            require(selected == null) { "Choose one starter. $USAGE" }
                            selected = Starter.entries.firstOrNull { it.flag == flag } ?: error(USAGE)
                        }
                    }
                }
                val starter = selected ?: Starter.PORTABLE
                require(!omitN64 || starter == Starter.PORTABLE) { "Use --no-n64 with Portable 2D. $USAGE" }
                val project = if (omitN64) Project(title, namespace, n64 = false) else Project(title, namespace, starter)
                val path = checkout.generate(project, parent)
                println("Created $path")
                project.console?.let { println(checkout.compilerHint(it)) }
            }
            else -> error(USAGE)
        }
    } catch (failure: Exception) {
        println(failure.message ?: "Setup failed")
        exitProcess(1)
    }
}
