object KengineBuildTarget {
    val hostOs: String = System.getProperty("os.name")
    private val hostArch: String = System.getProperty("os.arch")

    private val detectedName: String = when {
        hostOs == "Mac OS X" && hostArch == "aarch64" -> "macosArm64"
        hostOs == "Mac OS X" -> "macosX64"
        hostOs == "Linux" && hostArch == "aarch64" -> "linuxArm64"
        hostOs == "Linux" -> "linuxX64"
        hostOs.startsWith("Windows") -> "mingwX64"
        else -> throw IllegalStateException("Host OS [$hostOs/$hostArch] is not supported in Kotlin/Native.")
    }

    val name: String
        get() = (
            System.getProperty("kengine.target")
                ?: System.getenv("KENGINE_TARGET")
                ?: detectedName
            ).also {
                require(it in setOf("macosArm64", "macosX64", "linuxArm64", "linuxX64", "mingwX64")) {
                    "Unsupported Kengine target: $it"
                }
            }

    val dependencyRoot: String?
        get() = System.getProperty("kengine.dependencyRoot")
            ?: System.getenv("KENGINE_DEPENDENCY_ROOT")

    val isMacOS: Boolean get() = name.startsWith("macos")
    val isLinux: Boolean get() = name.startsWith("linux")
    val isWindows: Boolean get() = name == "mingwX64"
    val isCrossCompilation: Boolean get() = name != detectedName
}
