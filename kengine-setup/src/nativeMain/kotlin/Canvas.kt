@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import com.kengine.GameContext
import com.kengine.font.Font
import sdl3.SDL_GetTicks
import kotlin.math.roundToInt

private const val ink = 0x182339ffu
private const val muted = 0x536178ffu
private const val accent = 0x4641ceffu
private const val mint = 0x7fffd5ffu
private const val border = 0xc6cedbffu
private const val paper = 0xffffffffu
private const val sky = 0x181c42ffu

internal class Canvas(private val game: GameContext) {
    private fun face(name: String, size: Int) = game.font.addFont(
        name, name, size.toFloat(), smooth = true
    )
    private val heading = face(boldFont, 32)
    private val brand = face(boldFont, 27)
    private val label = face(boldFont, 16)
    private val button = face(boldFont, 17)
    private val regular = face(regularFont, 16)
    private val small = face(regularFont, 14)
    private val mono = face(monoFont, 14)
    private val code = face(monoFont, 16)
    private val advance = code.measureTextWidth("0")
    private val capacity = (titleBox.width - 32) / advance
    private val textX = titleBox.x + 16

    private fun rect(x: Int, y: Int, w: Int, h: Int, color: UInt) {
        game.geometry.fillRectangle(x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble(), color)
    }

    private fun Box.fill(color: UInt, inset: Int = 0) {
        val w = width - 2 * inset
        val h = height - 2 * inset
        rect(x + inset + 4, y + inset, w - 8, h, color)
        rect(x + inset + 2, y + inset + 1, w - 4, h - 2, color)
        rect(x + inset + 1, y + inset + 2, w - 2, h - 4, color)
        rect(x + inset, y + inset + 4, w, h - 8, color)
    }

    private fun Font.text(value: String, x: Int, y: Int, color: UInt = ink) {
        if (value.isNotEmpty()) drawText(value, x, y, color)
    }

    private fun Font.fit(value: String, width: Int): String {
        if (value.isEmpty() || measureTextWidth(value) <= width) return value
        var suffix = value.takeLast(width / 6)
        while (suffix.isNotEmpty() && measureTextWidth("...$suffix") > width) suffix = suffix.drop(1)
        return "...$suffix"
    }

    private fun TextField.offset() = (cursor - capacity).coerceAtLeast(0)
    fun indexAt(field: TextField, mx: Int) =
        field.offset() + ((mx - textX).toFloat() / advance).roundToInt()

    private fun input(box: Box, name: String, field: TextField, active: Boolean) {
        label.text(name, box.x, box.y - 25)
        box.fill(if (active) accent else border)
        box.fill(paper, if (active) 2 else 1)
        val from = field.offset()
        val value = field.text.drop(from).take(capacity)
        val start = (field.start - from).coerceIn(0, value.length)
        val end = (field.end - from).coerceIn(0, value.length)
        if (active && start != end) rect(textX + start * advance, box.y + 10, (end - start) * advance, 24, 0xdad9ffffu)
        code.text(value, textX, box.y + 12)
        if (active && start == end && SDL_GetTicks() % 1000u < 600u) {
            rect(textX + (field.cursor - from) * advance, box.y + 11, 2, 22, accent)
        }
    }

    fun draw(window: SetupWindow) = with(window) {
        game.sdl.fillScreen(0xf6f8fcffu)
        landscape()
        label.text(starter.label, 32, 490, mint)
        val console = when {
            n64 -> "   /   N64"
            project.switch -> "   /   Switch"
            else -> ""
        }
        regular.text("${host.label}   /   JVM tests$console", 32, 522, paper)
        mono.text(mono.fit("${project.slug}/", 256), 32, 557, 0xb3bce1ffu)

        fun Box.hover() = contains(window.x, window.y)
        fun Box.action(title: String, enabled: Boolean = true, primary: Boolean = true) {
            fill(when {
                !enabled -> 0x717992ffu
                !primary -> if (hover()) 0xd9deefffu else 0xe6eaf6ffu
                hover() -> 0x3731adffu
                else -> accent
            })
            button.text(title, this.x + (width - button.measureTextWidth(title)) / 2, this.y + 15,
                if (primary) paper else accent)
        }
        val destination = created
        if (destination == null) {
            heading.text("New project", 368, 14)
            fun Box.template(name: String, selected: Boolean) {
                fill(if (selected) accent else if (hover()) 0xd9deefffu else 0xe6eaf6ffu)
                small.text(name, x + (width - small.measureTextWidth(name)) / 2, y + 10, if (selected) paper else accent)
            }
            for ((option, box) in starterBoxes) {
                val name = when (option) {
                    Starter.ROOM -> "N64 3D"
                    Starter.SWITCH -> "Switch"
                    else -> option.label
                }
                box.template(name, option == starter)
            }
            input(titleBox, "Game title", title, focus === title)
            input(packageBox, "Kotlin package", namespace, focus === namespace)
            label.text("Parent folder", 368, 284)
            folderBox.fill(if (folderBox.hover()) accent else border)
            folderBox.fill(paper, 1)
            mono.text(mono.fit(directory, 348), textX, 322)
            label.text("Browse...", 758, 322, accent)

            n64Box.fill(if (project.console != null) 0xe7e9ffffu else 0xe9edf5ffu)
            val detail = when (starter) {
                Starter.PORTABLE -> "Add Nintendo 64 support"
                Starter.ROOM -> "3D on N64, overhead map on desktop"
                Starter.SWITCH -> "Nintendo Switch homebrew with desktop preview"
                Starter.DESKTOP_2D -> "Desktop 2D  /  SDL renderer"
                Starter.DESKTOP_3D -> "Desktop 3D  /  SDL GPU"
            }
            label.text(detail, 384, 397)
            small.text(small.fit(hint, 448), 384, 425, muted)
            if (starter == Starter.PORTABLE) {
                val toggle = Box(784, 398, 48, 26)
                toggle.fill(if (n64) accent else 0x69758bffu)
                Box(if (n64) 809 else 788, 402, 19, 18).fill(paper)
            }

            val issue = error ?: project.problem(host)
            if (issue != null) small.text(small.fit(issue, 480), 368, 475, 0xb12643ffu)
            submitBox.action("Create project", project.problem(host) == null)
        } else {
            heading.text("Project created", 368, 47)
            regular.text("Open your new folder in IntelliJ or run it from Terminal.", 368, 98, muted)
            mono.text(mono.fit(destination, 478), 368, 142, accent)
            label.text("Copy a command", 368, 203)
            val shellHint = if (host == DesktopHost.WINDOWS && project.console != null) {
                "Use PowerShell for desktop and MSYS2 or Git Bash for console."
            } else {
                "Each command changes to your game folder first."
            }
            small.text(shellHint, 368, 229, muted)
            fun Box.command(value: String) {
                fill(if (hover()) 0xd9deefffu else 0xe6eaf6ffu)
                mono.text(value, 380, this.y + 17)
                small.text(if (copied == this) "Copied" else "Copy", 785, this.y + 17, accent)
            }
            copyDesktop.command(desktopCommand)
            if (project.console != null) copyConsole.command(romCommand)
            val tip = when (starter) {
                Starter.ROOM -> "Explore the map on desktop. Open the 3D ROM in ares."
                Starter.PORTABLE -> "Edit MainGame.kt to change how the square moves."
                Starter.SWITCH -> "Collect the stars. Find the NRO under build/switch."
                else -> "Collect the stars with WASD. Press Space to reset."
            }
            regular.text(tip, 368, 410, muted)
            another.action("New project", primary = false)
            openFolder.action(openLabel)
        }
    }

    private fun landscape() {
        rect(0, 0, 320, 600, sky)
        val mark = listOf("110011", "110110", "111100", "111000", "111100", "110110", "110011")
        mark.forEachIndexed { row, line ->
            line.forEachIndexed { col, c -> if (c == '1') rect(32 + col * 4, 40 + row * 4, 4, 4, mint) }
        }
        brand.text("engine", 58, 38, paper)
        val t = SDL_GetTicks().toInt() / 120
        for (i in 1..32) {
            val x = 12 + (i * 79) % 292
            val y = 96 + (i * 53) % 139
            val c = if ((i + t / 4) % 7 == 0) mint else 0x8993cfffU
            rect(x, y, 3, 3, c)
            if (i % 6 == 0) {
                rect(x - 3, y, 9, 3, c)
                rect(x, y - 3, 3, 9, c)
            }
        }
        for ((i, color) in listOf(0x282761ffu, 0x41377bffu, 0x67529dffu, 0xae70adffu, 0xff989bffu).withIndex()) {
            rect(0, 232 + i * 24, 320, 24, color)
        }
        for (i in -11..11) {
            val r = kotlin.math.sqrt((132 - i * i).toDouble()).toInt() * 4
            if (i != 3 && i != 6 && i != 9) rect(212 - r, 244 + i * 4, 2 * r, 4, 0xffd99bffu)
        }
        for (i in 0 until 80) {
            val far = 252 + kotlin.math.abs(i - 16) * 4
            val y = minOf(far, 276 + kotlin.math.abs(i - 72) * 4, 316)
            rect(4 * i, y, 4, 352 - y, 0x624e9bffu)
            val ridge = minOf(300 + kotlin.math.abs(i - 32) * 4, 348 - kotlin.math.abs(i - 52) * 2)
            rect(4 * i, ridge, 4, 380 - ridge, 0x393477ffu)
        }
        rect(0, 352, 320, 68, 0x5854aaffu)
        for (i in 1..12) {
            val w = 28 - i * 2
            rect(212 - w + ((i + t / 2) % 3) * 4, 352 + 4 * i, w * 2, 4, 0xd78fbbffu)
        }
        for (i in listOf(0, 24, 48, 80, 268, 300, 316)) {
            val top = 304 + (i % 45)
            for (j in 0..16) {
                val radius = (j % 6 + j / 6 * 2) * 4
                rect(maxOf(i - radius, 0), top + j * 4, minOf(i + radius, 320) - maxOf(i - radius, 0), 4, sky)
            }
            rect(i, top + 60, 4, 60, sky)
        }
        rect(0, 412, 320, 6, 0x51dabaffu)
        rect(0, 418, 320, 8, 0x287a88ffu)
        for (i in 0..39) rect(i * 8, 426, 8, 4 * (i * 7 % 5), 0x284677ffu)
        val jump = (t % 36 - 18).coerceIn(-5, 5)
        val y = 384 - 25 + jump * jump
        rect(138, y, 28, 28, mint)
        rect(150, y + 8, 4, 8, sky)
        rect(160, y + 8, 4, 8, sky)
    }
}
