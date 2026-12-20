import setup.*
import kotlin.system.exitProcess

private const val USAGE = "Usage: kengine-setup new \"Game Title\" [--package dev.example.game] [--parent DIR] [--no-n64]"

fun main(args: Array<String>) {
    try {
        val checkout = Checkout(findCheckout())
        when (args.firstOrNull()) {
            null, "--smoke" -> openSetup(checkout, args.isNotEmpty())
            "--help" -> println(USAGE)
            "new" -> {
                val title = args.getOrNull(1) ?: error(USAGE)
                var namespace = defaultPackage(title)
                var parent = checkout.parent
                var n64 = true
                var i = 2
                while (i < args.size) {
                    when (args[i++]) {
                        "--parent" -> parent = args.getOrNull(i++) ?: error(USAGE)
                        "--package" -> namespace = args.getOrNull(i++) ?: error(USAGE)
                        "--no-n64" -> n64 = false
                        else -> error(USAGE)
                    }
                }
                val path = checkout.generate(Project(title, namespace, n64), parent)
                println("Created $path")
                if (n64) println(checkout.n64Hint())
            }
            else -> error(USAGE)
        }
    } catch (failure: Exception) {
        println(failure.message ?: "Setup failed")
        exitProcess(1)
    }
}
