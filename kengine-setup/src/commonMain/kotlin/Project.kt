package setup

private val titlePattern = Regex("[A-Za-z][A-Za-z0-9]*([ -][A-Za-z0-9]+)*")
private val identifier = Regex("[a-z][a-z0-9_]*")
private val reserved = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if",
    "in", "interface", "is", "null", "object", "package", "return", "super", "this",
    "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while"
)

enum class Starter(val label: String, val flag: String) {
    PORTABLE("Portable 2D", "--portable"),
    ROOM("N64 3D room", "--room"),
    SWITCH("Nintendo Switch", "--switch"),
    DESKTOP_2D("Desktop 2D", "--desktop-2d"),
    DESKTOP_3D("Desktop 3D", "--desktop-3d")
}

data class Project(
    val title: String,
    val namespace: String = defaultPackage(title),
    val starter: Starter = Starter.PORTABLE,
    val n64: Boolean = starter == Starter.PORTABLE || starter == Starter.ROOM
) {
    val room get() = starter == Starter.ROOM
    val switch get() = starter == Starter.SWITCH
    val desktop get() = starter == Starter.DESKTOP_2D || starter == Starter.DESKTOP_3D
    val console get() = when {
        n64 -> "n64"
        switch -> "switch"
        else -> null
    }
    val slug = title.lowercase().replace(' ', '-')
    val artifact = "external-$slug"

    fun problem(): String? = when {
        n64 && (desktop || switch) -> "Choose Portable 2D or N64 3D room for Nintendo 64."
        room && !n64 -> "The 3D room template requires Nintendo 64 support."
        !titlePattern.matches(title) -> "Start with a letter. Use letters, digits, single spaces or hyphens."
        title.length > 48 -> "Use up to 48 characters for the title."
        n64 && title.length > 20 -> "N64 ROM titles fit 20 characters. Shorten the title."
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
    fun customize(text: String) = text.replace("FirstFrame", "MainGame")
        .replace("firstframe", namespace)
    fun game(path: String) = customize(sample(path))
    fun template(name: String) = customize(read("kengine-setup/templates/${if (room) "room" else "stars"}/$name"))
    val gpu = starter == Starter.DESKTOP_3D
    val sampleGame = starter == Starter.PORTABLE
    val main = "src/commonMain/kotlin"
    val tests = "src/commonTest/kotlin"
    val mac = "src/macosArm64Main/kotlin"

    return buildMap {
        put(".gitignore", sample(".gitignore"))
        // The composite loads the engine's buildSrc, KMP and native compiler in the same daemon.
        put("gradle.properties", "org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8\n")
        val settings = sample("settings.gradle.kts").replace("first-frame", slug)
        val build = sample("build.gradle.kts").replace(Regex("""version "[^"]+""""), "version \"$version\"")
        put("settings.gradle.kts", if (gpu) settings.replace("dependencySubstitution {", """
            |dependencySubstitution {
            |        substitute(module("local.kengine:kengine-reactive")).using(project(":kengine-reactive"))
            |        substitute(module("local.kengine:kengine-3d")).using(project(":kengine-3d"))
        """.trimMargin()) else settings)
        put("build.gradle.kts", when {
            room -> build + "\n" + template("bake.gradle.kts")
            gpu -> build.replace("""macosArm64Main.dependencies { implementation("local.kengine:kengine:dev") }""", """
                |macosArm64Main.dependencies {
                |            implementation("local.kengine:kengine:dev")
                |            implementation("local.kengine:kengine-reactive:dev")
                |            implementation("local.kengine:kengine-3d:dev")
                |        }
            """.trimMargin())
            else -> build
        })
        put("$main/MainGame.kt", if (sampleGame) game("$main/FirstFrame.kt") else template("FirstFrame.kt"))
        put("$tests/MainGameTest.kt", if (sampleGame) game("$tests/FirstFrameTest.kt") else template("FirstFrameTest.kt"))
        val launcher = when {
            desktop -> {
                put("$mac/Controls.kt", template("Controls.kt"))
                template(if (gpu) "Desktop3D.kt" else "Desktop2D.kt")
            }
            switch -> {
                put("$main/SwitchGame.kt", template("SwitchGame.kt"))
                put("$tests/SwitchGameTest.kt", template("SwitchGameTest.kt"))
                customize(sample("$mac/Main.kt").replace("FirstFrame", "SwitchGame"))
                    .replace("width = 320, height = 240", "width = 960, height = 540")
            }
            else -> game("$mac/Main.kt")
        }
        put("$mac/Main.kt", launcher.replace("title = \"First frame\"", "title = \"$title\""))
        if (room) put("src/jvmMain/kotlin/BakeRoom.kt", template("BakeRoom.kt"))
        console?.let { target ->
            val config = if (switch) """
                plugins { id("kengine.nintendo-switch-game") }

                kengineNintendoSwitch {
                    artifactBaseName.set("$artifact")
                    displayName.set("$title")
                    mainClass.set("$namespace.SwitchGame")
                }
            """.trimIndent() + "\n" else game("n64.gradle.kts")
                .replace("first-frame-n64", artifact).replace("First Frame", title)
            val meshConfig = """
                kengineN64.worldMeshHeader.set(layout.buildDirectory.file("generated/n64/kengine_n64_world_mesh.h"))
                kengineN64.worldRoomPack.set(layout.buildDirectory.file("generated/n64/rooms.bin"))
            """.trimIndent()
            put("$target.gradle.kts", if (room) "$config\n$meshConfig\n" else config)
            put("$target.init.gradle.kts", sample("n64.init.gradle.kts")
                .replace("n64.gradle.kts", "$target.gradle.kts")
                .replace("firstFrameDir", "kengineGameDir")
                .replace("first-frame-n64", artifact).replace("to/first-frame\"", "to/$slug\""))
            put("build-$target.sh", consoleScript(target))
        }
        put("README.md", readme())
    }
}

private fun Project.consoleScript(target: String) = """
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
    ${if (room) "./gradlew bakeRoom \"$@\"" else ""}
    exec "${'$'}engine/gradlew" -p "${'$'}engine" -I "${'$'}PWD/$target.init.gradle.kts" \
        -PkengineGameDir="${'$'}PWD" -Pkengine.enableNintendo${if (switch) "Switch" else "64"}=true \
        :games:$artifact:${if (switch) "buildSwitchNro" else "buildN64Z64"} "$@"
""".trimIndent() + "\n"

private fun Project.readme() = buildString {
    appendLine("# $title")
    appendLine()
    appendLine("Open this directory in IntelliJ or run the wrapper with JDK 17 on Apple Silicon.")
    appendLine("Follow the [Mac build instructions](https://github.com/kennycason/kengine/tree/main/kengine-setup#run-your-game)")
    appendLine("to install Xcode and the Homebrew SDL libraries.")
    appendLine("The downloaded Setup app installs the matching engine and writes its path")
    appendLine("to the ignored `kengine.local` file. To use your own checkout, put its path")
    appendLine("in that file or remove it and use `../kengine`. Keep Kotlin versions aligned.")
    appendLine()
    appendLine("```sh")
    appendLine("./gradlew jvmTest runDebugExecutableMacosArm64")
    appendLine("```")
    appendLine()
    if (room) {
        appendLine("Use WASD or arrows to move, Space to jump and Return to restart.")
        appendLine("Turn with Q/E and face north again with B. The map stays north-up.")
        appendLine("The white line shows which way forward will take you.")
        appendLine()
        appendLine("Walk right under the gold-edged lift and jump to board it. Stand still")
        appendLine("to ride it. For the main route, enter the north gate, collect the crystal")
        appendLine("and return south. Edit `src/commonMain/kotlin/MainGame.kt`")
    } else if (switch || desktop) {
        appendLine("Collect all five stars. Move with WASD or the arrows and reset with Space.")
        if (starter == Starter.DESKTOP_3D) appendLine("The 3D launcher uses SDL GPU with Metal and needs a display.")
        appendLine("Edit the game rules in `src/commonMain/kotlin/MainGame.kt`")
    } else {
        appendLine("Move the square with the arrow keys. Edit `src/commonMain/kotlin/MainGame.kt`")
    }
    appendLine("and run its tests in `src/commonTest/kotlin/MainGameTest.kt`.")
    appendLine("The desktop entry point is in `src/macosArm64Main/kotlin/Main.kt`.")
    if (switch) {
        appendLine()
        appendLine("## Nintendo Switch")
        appendLine()
        appendLine("Follow the [Switch guide](https://github.com/kennycason/kengine/blob/main/docs/NINTENDO_SWITCH.md)")
        appendLine("to configure devkitPro and the Kengine Kotlin fork. Run `./build-switch.sh`")
        appendLine("to produce `build/switch/$artifact.nro`. Use the D-pad or stick to move and A to reset.")
        appendLine("The Mac preview and Switch share `src/commonMain/kotlin/SwitchGame.kt`.")
    }
    if (n64) {
        appendLine()
        appendLine("## Nintendo 64")
        appendLine()
        appendLine("Follow the [N64 setup](https://github.com/kennycason/kengine/blob/main/docs/NINTENDO_64.md)")
        appendLine("in your engine checkout, including the compiler fork and Docker.")
        appendLine("Run `./build-n64.sh` and open `build/n64/$artifact.z64` in ares.")
        if (room) {
            appendLine("The 3D view uses the stick or D-pad, A to jump and Start to restart.")
            appendLine("Orbit with L/R or C-Left/C-Right. B faces north. Up follows the camera.")
            appendLine("Edit `src/jvmMain/kotlin/BakeRoom.kt` for the geometry. The script runs")
            appendLine("`./gradlew bakeRoom` to rebuild the mesh header and `rooms.bin` before compiling the ROM.")
            appendLine("Use `world.room(id)` for streamed scenery and `world.mesh(id)` for shared props.")
            appendLine("The robot uses seven baked poses. Edit `robot` in the baker and `playerMesh` in")
            appendLine("`MainGame.kt` to change them. The baker reports resident mesh and room sizes.")
            appendLine("The camera hides obstructing columns and south posts while their bases stay visible.")
        } else {
            appendLine("Use the D-pad to move.")
        }
        appendLine("The script registers `$namespace.MainGame` for this build only.")
        appendLine("Keep its no-argument constructor and keep SDL out of common code.")
        appendLine("The console runtime uses gc=noop. Reuse objects in the game loop.")
    }
}
