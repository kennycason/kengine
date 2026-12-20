package setup

private val titlePattern = Regex("[A-Za-z][A-Za-z0-9]*([ -][A-Za-z0-9]+)*")
private val identifier = Regex("[a-z][a-z0-9_]*")
private val reserved = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if",
    "in", "interface", "is", "null", "object", "package", "return", "super", "this",
    "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while"
)

data class Project(
    val title: String,
    val namespace: String = defaultPackage(title),
    val n64: Boolean = true
) {
    val slug = title.lowercase().replace(' ', '-')
    val artifact = "external-$slug"

    fun problem(): String? = when {
        !titlePattern.matches(title) -> "Start with a letter. Use letters, digits, single spaces or hyphens."
        title.length > 48 -> "Use up to 48 characters for the title."
        n64 && title.length > 20 -> "N64 ROM titles fit 20 characters. Shorten the title or turn off N64."
        slug in setOf("kengine", "buildsrc", "build", "gradle") -> "Choose a different project name. This name is reserved."
        namespace.length > 120 || namespace.split('.').any { !identifier.matches(it) || it in reserved } ->
            "Use a lowercase Kotlin package such as dev.example.orbit."
        namespace.substringBefore('.') in setOf("kotlin", "java") -> "Use a package outside the kotlin and java namespaces."
        else -> null
    }
}

fun defaultPackage(title: String): String {
    val name = title.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
    return "game." + if (name in reserved) "${name}game" else name
}

// This is also a runnable Gradle build. Only read the listed files, never its build output.
const val SAMPLE = "docs/examples/first-frame"
val wrapper = listOf(
    "gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"
)

fun Project.render(read: (String) -> String): Map<String, String> {
    problem()?.let { throw IllegalArgumentException(it) }
    val version = Regex("""(?m)^kotlin\s*=\s*"([^"]+)"""").find(read("gradle/libs.versions.toml"))
        ?.groupValues?.get(1) ?: error("Missing Kotlin version in gradle/libs.versions.toml")
    fun sample(path: String) = read("$SAMPLE/$path")
    fun game(path: String) = sample(path).replace("FirstFrame", "MainGame")
        .replace("firstframe", namespace)

    return buildMap {
        put(".gitignore", sample(".gitignore"))
        put("settings.gradle.kts", sample("settings.gradle.kts").replace("first-frame", slug))
        put("build.gradle.kts", sample("build.gradle.kts").replace(
            Regex("""version "[^"]+""""), "version \"$version\""
        ))
        put("src/commonMain/kotlin/MainGame.kt", game("src/commonMain/kotlin/FirstFrame.kt"))
        put("src/commonTest/kotlin/MainGameTest.kt", game("src/commonTest/kotlin/FirstFrameTest.kt"))
        put("src/macosArm64Main/kotlin/Main.kt", game("src/macosArm64Main/kotlin/Main.kt")
            .replace("title = \"First frame\"", "title = \"$title\""))
        if (n64) {
            put("n64.gradle.kts", game("n64.gradle.kts")
                .replace("first-frame-n64", artifact).replace("First Frame", title))
            put("n64.init.gradle.kts", sample("n64.init.gradle.kts")
                .replace("firstFrameDir", "kengineGameDir")
                .replace("first-frame-n64", artifact).replace("to/first-frame\"", "to/$slug\""))
            put("build-n64.sh", n64Script())
        }
        put("README.md", readme())
    }
}

private fun Project.n64Script() = """
    #!/bin/sh
    set -eu
    CDPATH='' cd -- "$(dirname -- "$0")"
    engine=../kengine
    if [ -f kengine.local ]; then
        IFS= read -r engine < kengine.local || [ -n "${'$'}engine" ]
    fi
    if [ ! -x "${'$'}engine/gradlew" ]; then
        echo 'Put the path to your Kengine checkout in kengine.local.' >&2
        exit 1
    fi
    exec "${'$'}engine/gradlew" -p "${'$'}engine" -I "${'$'}PWD/n64.init.gradle.kts" \
        -PkengineGameDir="${'$'}PWD" -Pkengine.enableNintendo64=true \
        :games:$artifact:buildN64Z64 "$@"
""".trimIndent() + "\n"

private fun Project.readme() = buildString {
    appendLine("# $title")
    appendLine()
    appendLine("Open this directory in IntelliJ or run the wrapper with JDK 17 on Apple Silicon.")
    appendLine("Install Xcode and Homebrew SDL3, SDL3_image and SDL3_ttf. Follow the")
    appendLine("[Kengine prerequisites](https://github.com/kennycason/kengine#installation).")
    appendLine("Keep a matching Kengine checkout at `../kengine` or put its path on one line")
    appendLine("in the ignored `kengine.local` file. Keep the Kotlin versions aligned.")
    appendLine()
    appendLine("```sh")
    appendLine("./gradlew jvmTest runDebugExecutableMacosArm64")
    appendLine("```")
    appendLine()
    appendLine("Move the square with the arrow keys. Edit `src/commonMain/kotlin/MainGame.kt`")
    appendLine("and test its draw commands in `src/commonTest/kotlin/MainGameTest.kt`.")
    appendLine("The desktop entry point is in `src/macosArm64Main/kotlin/Main.kt`.")
    if (n64) {
        appendLine()
        appendLine("## Nintendo 64")
        appendLine()
        appendLine("Follow the [N64 setup](https://github.com/kennycason/kengine/blob/main/docs/NINTENDO_64.md)")
        appendLine("in your engine checkout, including the compiler fork and Docker.")
        appendLine("Run `./build-n64.sh` and open `build/n64/$artifact.z64` in ares. Use the D-pad.")
        appendLine("The script registers `$namespace.MainGame` for this build only.")
        appendLine("Keep its no-argument constructor and keep SDL out of common code.")
        appendLine("The console runtime uses gc=noop. Reuse objects in the game loop.")
    }
}
