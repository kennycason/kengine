// Register this game only in the engine invocation that received this script.
gradle.settingsEvaluated {
    if (rootProject.name == "kengine") {
        val gameDir = File(requireNotNull(providers.gradleProperty("firstFrameDir").orNull) {
            "Pass -PfirstFrameDir=/absolute/path/to/first-frame"
        })
        require(gameDir.isAbsolute && gameDir.resolve("n64.gradle.kts").isFile) {
            "Expected an absolute path to the folder containing n64.gradle.kts"
        }
        val path = ":games:first-frame-n64"
        check(findProject(path) == null) { "$path is already registered" }
        include(path)
        project(path).projectDir = gameDir
        project(path).buildFileName = "n64.gradle.kts"
    }
}
