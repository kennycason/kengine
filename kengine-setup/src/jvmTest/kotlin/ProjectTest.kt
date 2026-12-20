package setup

import java.io.File
import kotlin.test.*

class ProjectTest {
    private fun read(path: String) = File("../$path").readText()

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
        val files = game.render(::read)
        assertEquals(files, game.render(::read))
        assertEquals(10, files.size)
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
        val files = game.render { if (it.endsWith(".toml")) "kotlin = \"2.6.0\"" else read(it) }
        assertTrue(files.keys.none { "n64" in it })
        assertContains(files.getValue("build.gradle.kts"), "version \"2.6.0\"")
        assertNotNull(game.copy(n64 = true).problem())
        assertNull(Project("A".repeat(20)).problem())
    }

    @Test fun rejectsUnsafeNamesBeforeReading() {
        for (title in listOf("", "a..", "../escape", "/tmp", "a\nb", "x\"", "a$(id)", "1a", "Kengine", "a--b")) {
            assertFailsWith<IllegalArgumentException> { Project(title).render { fail(it) } }
        }
        for (name in listOf("", ".foo", "a..b", "a.class", "kotlin.test", "x\n", "foo.1", "my-pkg")) {
            assertNotNull(Project("Valid", name).problem(), name)
        }
        assertNull(Project("Class").problem())
        assertEquals("game.starlane", defaultPackage("Star Lane"))
    }
}
