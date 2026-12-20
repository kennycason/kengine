rootProject.name = "first-frame"

val engine = providers.gradleProperty("kengineDir").orNull
    ?: file("kengine.local").takeIf { it.isFile }?.readLines()?.firstOrNull()
    ?: "../kengine"
includeBuild(engine) {
    dependencySubstitution {
        substitute(module("local.kengine:kengine-core")).using(project(":kengine-core"))
        substitute(module("local.kengine:kengine")).using(project(":kengine"))
    }
}
