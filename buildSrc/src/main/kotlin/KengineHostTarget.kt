object KengineHostTarget {
    // Kept under the existing name to avoid churn in build scripts. It is the
    // requested build target, which may differ from the machine running Gradle.
    val name: String get() = KengineBuildTarget.name

    val taskSuffix: String get() = name.replaceFirstChar { it.uppercase() }

    fun binPath(vararg parts: String): String =
        listOf("bin", name, *parts).joinToString("/")
}
