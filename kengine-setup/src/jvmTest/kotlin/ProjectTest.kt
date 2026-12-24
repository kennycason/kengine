package setup

import java.io.File
import kotlin.test.*

class ProjectTest {
    private fun read(path: String) = File("../$path").readText()

    @Test fun roomIncludesTheOfflineBakerAndBothViews() {
        val room = Project("Sky Gate", "dev.example.sky", starter = Starter.ROOM)
        val files = room.render(DesktopHost.MAC, ::read)
        assertContains(files.getValue("build.gradle.kts"), "dev.example.sky.BakeRoomKt")
        assertContains(files.getValue("src/jvmMain/kotlin/BakeRoom.kt"), "package dev.example.sky")
        assertContains(files.getValue("src/commonMain/kotlin/MainGame.kt"), "render.supportsWorld3D")
        assertContains(files.getValue("n64.gradle.kts"), "worldMeshHeader")
        assertContains(files.getValue("n64.gradle.kts"), "worldRoomPack")
        assertContains(files.getValue("build.gradle.kts"), "rooms.bin")
        assertContains(files.getValue("src/jvmMain/kotlin/BakeRoom.kt"), "world.room(Room.TIDE)")
        assertContains(files.getValue("build-n64.sh"), "./gradlew bakeRoom")
        assertNotNull(room.copy(n64 = false).problem())
        assertFalse(files.values.any { "firstframe" in it || "FirstFrame" in it || "first-frame" in it })
    }

    @Test fun switchRegistersOnlyItsOwnConsoleBuild() {
        val game = Project("Star Map", "dev.star.map", Starter.SWITCH)
        val files = game.render(DesktopHost.MAC, ::read)
        assertFalse(files.keys.any { "n64" in it })
        assertContains(files.getValue("switch.gradle.kts"), "dev.star.map.SwitchGame")
        assertContains(files.getValue("switch.init.gradle.kts"), "switch.gradle.kts")
        assertContains(files.getValue("build-switch.sh"), "-Pkengine.enableNintendoSwitch=true")
        assertContains(files.getValue("build-switch.sh"), ":games:external-star-map:buildSwitchNro")
        assertContains(files.getValue("src/macosArm64Main/kotlin/Main.kt"), "SwitchGame()")
        assertContains(files.getValue("src/commonMain/kotlin/SwitchGame.kt"), "MainGame()")
        assertContains(files.getValue("README.md"), "build/switch/external-star-map.nro")
        assertNotNull(game.copy(n64 = true).problem())
    }

    @Test fun desktopStartersOnlyPullInGpuCodeFor3D() {
        for (starter in listOf(Starter.DESKTOP_2D, Starter.DESKTOP_3D)) {
            val game = Project("Star Map", "dev.star.map", starter)
            val files = game.render(DesktopHost.MAC, ::read)
            assertNull(game.console)
            assertNotNull(game.copy(n64 = true).problem())
            assertTrue(files.keys.none { "n64" in it || "switch" in it || it.endsWith(".sh") })
            assertContains(files.getValue("src/macosArm64Main/kotlin/Controls.kt"), "dev.star.map.MainGame")
            assertFalse(files.values.any { "firstframe" in it || "FirstFrame" in it })
            val gpu = starter == Starter.DESKTOP_3D
            val main = files.getValue("src/macosArm64Main/kotlin/Main.kt")
            assertEquals(gpu, "SDL_GPU_3D" in main)
            assertEquals(!gpu, "geometry.fillCircle" in main)
            for (path in listOf("settings.gradle.kts", "build.gradle.kts")) {
                assertEquals(gpu, "kengine-3d" in files.getValue(path))
                assertEquals(gpu, "kengine-reactive" in files.getValue(path))
            }
        }
    }

    @Test fun linuxStartersGenerateNativeLaunchersAndKeepConsoleSelections() {
        val host = DesktopHost.LINUX
        assertEquals(Starter.entries - Starter.DESKTOP_3D, host.starters)
        for (starter in host.starters) {
            val project = Project("Star Lane", starter = starter)
            val files = project.render(host, ::read)
            val build = files.getValue("build.gradle.kts")
            assertContains(build, "linuxX64 {")
            assertContains(build, "linuxX64Main.dependencies")
            assertContains(build, "-lSDL3_ttf")
            assertContains(files.getValue("README.md"), "runDebugExecutableLinuxX64")
            val launcher = files.getValue("src/linuxX64Main/kotlin/Main.kt")
            if (starter == Starter.DESKTOP_2D) {
                assertContains(launcher, host.monoFont)
                assertTrue("src/linuxX64Main/kotlin/Controls.kt" in files)
            }
            project.console?.let { assertTrue("build-$it.sh" in files) }
            assertFalse(files.keys.any { "macosArm64" in it })
            assertFalse(files.values.any { "macosArm64" in it || "/opt/homebrew" in it || "/System/Library" in it })
        }
        assertFailsWith<IllegalArgumentException> {
            Project("Star Lane", starter = Starter.DESKTOP_3D).render(host) { fail(it) }
        }
    }

    @Test fun windowsProjectsBuildWithMingwAndUseTheCorrectShell() {
        val host = DesktopHost.WINDOWS
        assertEquals(DesktopHost.LINUX.starters, host.starters)
        for (starter in host.starters) {
            val project = Project("Star Lane", starter = starter)
            val files = project.render(host, ::read)
            assertContains(files.getValue("build.gradle.kts"), "mingwX64Main.dependencies")
            assertContains(files.getValue("build.gradle.kts"), "KENGINE_DEPENDENCY_ROOT")
            assertTrue("src/mingwX64Main/kotlin/Main.kt" in files)
            assertContains(files.getValue("README.md"), ".\\gradlew.bat jvmTest runDebugExecutableMingwX64")
            project.console?.let { target ->
                val script = files.getValue("build-$target.sh")
                assertContains(script, "exec sh")
                assertContains(script, "cygpath -am")
            }
            assertFalse(files.values.any { "macosArm64" in it || "/System/Library/Fonts/" in it })
        }
        val desktop = Project("Star Lane", starter = Starter.DESKTOP_2D).render(host, ::read)
        assertContains(desktop.getValue("src/mingwX64Main/kotlin/Main.kt"), "desktopMonoFont()")
        assertContains(desktop.getValue("src/mingwX64Main/kotlin/DesktopFont.kt"), "consola.ttf")
        assertContains(host.desktopCommandIn("C:/Kenny's Games/star-lane"), "Set-Location -LiteralPath 'C:/Kenny''s Games/star-lane'")
        assertEquals("C:/", host.parentDirectory(host.normalizePath("C:\\kengine")))
    }

    @Test fun windowsRejectsDeviceNamesBeforeReadingTemplates() {
        val host = DesktopHost.WINDOWS
        for (name in listOf("CON", "Prn", "Aux", "Nul", "COM1", "Lpt9")) {
            assertFailsWith<IllegalArgumentException> { Project(name).render(host) { fail(it) } }
        }
        assertNull(Project("Com10").problem(host))
    }

    @Test fun typingReplacesTheSelectedRange() {
        val field = TextField("Star Lane")
        field.selectAll()
        field.insert("Orbit")
        field.move(1)
        field.move(4, extend = true)
        assertEquals("rbi", field.selection)
        field.insert("u")
        assertEquals("Out", field.text)
        field.erase(backwards = true)
        field.erase(backwards = false)
        field.insert("ne")
        assertEquals("One", field.text)
        field.selectAll()
        field.insert("two\nthree")
        assertEquals("One", field.text)
    }

    @Test fun generatesFromThePlayableExample() {
        val game = Project("Star Lane 64", "dev.example.star64")
        val files = game.render(DesktopHost.MAC, ::read)
        assertEquals(files, game.render(DesktopHost.MAC, ::read))
        assertEquals(11, files.size)
        assertContains(files.getValue("gradle.properties"), "org.gradle.jvmargs=")
        assertContains(files.getValue("settings.gradle.kts"), "rootProject.name = \"star-lane-64\"")
        assertContains(files.getValue("src/commonMain/kotlin/MainGame.kt"), "package dev.example.star64")
        assertContains(files.getValue("src/commonTest/kotlin/MainGameTest.kt"), "class MainGameTest")
        assertContains(files.getValue("src/macosArm64Main/kotlin/Main.kt"), "title = \"Star Lane 64\"")
        assertContains(files.getValue("n64.gradle.kts"), "dev.example.star64.MainGame")
        assertContains(files.getValue("n64.init.gradle.kts"), ":games:external-star-lane-64")
        assertContains(files.getValue("build-n64.sh"), ":games:external-star-lane-64:buildN64Z64")
        assertContains(files.getValue(".gitignore"), "kengine.local")
        assertFalse(files.values.any { "firstframe" in it || "FirstFrame" in it || "first-frame" in it })
    }

    @Test fun desktopOnlyUsesCheckoutVersion() {
        val game = Project("An Unusually Long Title", n64 = false)
        val files = game.render(DesktopHost.MAC) { if (it.endsWith(".toml")) "kotlin = \"2.6.0\"" else read(it) }
        assertTrue(files.keys.none { "n64" in it })
        assertContains(files.getValue("build.gradle.kts"), "version \"2.6.0\"")
        assertNotNull(game.copy(n64 = true).problem())
        assertNull(Project("A".repeat(20)).problem())
    }

    @Test fun rejectsUnsafeNamesBeforeReading() {
        for (title in listOf("", "a..", "../escape", "/tmp", "a\nb", "x\"", "a$(id)", "1a", "Kengine", "a--b")) {
            assertFailsWith<IllegalArgumentException> { Project(title).render(DesktopHost.MAC) { fail(it) } }
        }
        for (name in listOf("", ".foo", "a..b", "a.class", "kotlin.test", "x\n", "foo.1", "my-pkg")) {
            assertNotNull(Project("Valid", name).problem(), name)
        }
        assertNull(Project("Class").problem())
        assertEquals("game.starlane", defaultPackage("Star Lane"))
    }
}
