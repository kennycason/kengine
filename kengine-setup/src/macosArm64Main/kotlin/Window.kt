@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package setup

import com.kengine.GameContext
import com.kengine.GameLoop
import com.kengine.createGameContext
import com.kengine.log.Logger
import com.kengine.sdl.SDLEventContext.EventType
import kotlinx.cinterop.toKString
import platform.AppKit.*
import platform.Foundation.NSURL
import sdl3.*

fun openSetup(checkout: Checkout, smoke: Boolean) {
    createGameContext("Kengine Setup", 900, 600, Logger.Level.WARN) {
        SDL_SetWindowResizable(sdl.window, false)
        val window = SetupWindow(this, checkout)
        val canvas = Canvas(this)
        sdlEvent.subscribe(EventType.TEXT_INPUT) { event ->
            event.text.text?.toKString()?.let { input -> window.edit { insert(input) } }
        }
        sdlEvent.subscribe(EventType.KEYBOARD) { event ->
            if (event.type == SDL_EVENT_KEY_DOWN) {
                window.key(event.key.key, event.key.mod.toInt(), event.key.repeat)
            }
        }
        sdlEvent.subscribe(EventType.MOUSE) { event ->
            if (event.type == SDL_EVENT_MOUSE_MOTION) {
                window.x = event.motion.x.toInt()
                window.y = event.motion.y.toInt()
            } else if (event.type == SDL_EVENT_MOUSE_BUTTON_DOWN && event.button.button.toInt() == SDL_BUTTON_LEFT) {
                window.click(event.button.x.toInt(), event.button.y.toInt(), event.button.clicks.toInt(), canvas)
            }
        }
        var drawn = false
        check(SDL_StartTextInput(sdl.window)) { "Cannot start text input" }
        try {
            GameLoop(24, update = {}, draw = {
                canvas.draw(window)
                sdl.flipScreen()
                drawn = true
                if (smoke) isRunning = false
            }).start()
            if (smoke) check(drawn)
        } finally {
            SDL_StopTextInput(sdl.window)
        }
    }
}

internal data class Box(val x: Int, val y: Int, val width: Int, val height: Int = 44) {
    fun contains(mx: Int, my: Int) = mx in x until x + width && my in y until y + height
}

internal val starterBoxes = Starter.entries.mapIndexed { i, starter ->
    starter to Box(368 + 97 * i, 61, 92, 36)
}
internal val titleBox = Box(368, 135, 480)
internal val packageBox = Box(368, 222, 480)
internal val folderBox = Box(368, 309, 480)
internal val n64Box = Box(368, 382, 480, 78)
internal val submitBox = Box(368, 510, 480, 50)
internal val copyMac = Box(368, 262, 480, 52)
internal val copyConsole = Box(368, 326, 480, 52)
internal val another = Box(368, 510, 188, 50)
internal val finder = Box(568, 510, 280, 50)

internal class SetupWindow(private val context: GameContext, private val checkout: Checkout) {
    val title = TextField("Star Lane")
    var namespace = TextField(defaultPackage(title.text))
        private set
    var focus: TextField? = title
    var directory = checkout.parent
    private var portableN64 = true
    var starter = Starter.PORTABLE
    val n64 get() = starter == Starter.ROOM || (starter == Starter.PORTABLE && portableN64)
    val project get() = Project(title.text, namespace.text, starter, n64)
    private val n64Hint = checkout.compilerHint("n64")
    private val switchHint = checkout.compilerHint("switch")
    val hint get() = when {
        n64 -> n64Hint
        starter == Starter.SWITCH -> switchHint
        starter == Starter.DESKTOP_3D -> "Use Metal for a depth-tested scene with animated collectibles."
        starter == Starter.DESKTOP_2D -> "Draw with Kengine geometry, keyboard input and a font."
        else -> "You can run the macOS game without the console toolchain."
    }
    var x = -1
    var y = -1
    var error: String? = null
    var created: String? = null
    var copied: Box? = null
    val macCommand = "./gradlew jvmTest runDebugExecutableMacosArm64"
    val romCommand get() = "./build-${project.console}.sh"

    init { title.selectAll() }

    fun edit(action: TextField.() -> Unit) {
        val field = focus ?: return
        val auto = field === title && namespace.text == defaultPackage(title.text)
        field.action()
        if (auto) namespace = TextField(defaultPackage(title.text))
        error = null
    }

    private fun submit() {
        if (project.problem() != null || created != null) return
        try {
            created = checkout.generate(project, directory)
            focus = null
            error = null
        } catch (e: Exception) {
            error = e.message ?: "Cannot create project here."
        }
    }

    private fun pickDirectory() {
        val panel = NSOpenPanel.openPanel()
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.canCreateDirectories = true
        panel.allowsMultipleSelection = false
        panel.directoryURL = NSURL.fileURLWithPath(directory)
        panel.prompt = "Choose folder"
        if (panel.runModal() == NSModalResponseOK) {
            directory = panel.URL?.path ?: directory
            error = null
        }
    }

    private fun copy(text: String) {
        NSPasteboard.generalPasteboard.apply {
            clearContents()
            setString(text, forType = NSPasteboardTypeString)
        }
    }

    fun key(key: UInt, mods: Int, repeated: Boolean) {
        val command = (mods and SDL_KMOD_GUI.toInt()) != 0
        val shift = (mods and SDL_KMOD_SHIFT.toInt()) != 0
        if (key == SDLK_ESCAPE || (command && key == SDLK_Q)) context.isRunning = false
        if (created != null) return
        when (key) {
            SDLK_RETURN, SDLK_KP_ENTER -> if (!repeated) submit()
            SDLK_TAB -> {
                focus = if (focus === title) namespace else title
                focus?.selectAll()
            }
            SDLK_BACKSPACE, SDLK_DELETE -> edit { erase(key == SDLK_BACKSPACE) }
            SDLK_LEFT -> edit { move(if (command) 0 else if (shift || start == end) cursor - 1 else start, shift) }
            SDLK_RIGHT -> edit { move(if (command) text.length else if (shift || start == end) cursor + 1 else end, shift) }
            SDLK_HOME -> edit { move(0, shift) }
            SDLK_END -> edit { move(text.length, shift) }
            SDLK_A -> if (command) focus?.selectAll()
            SDLK_V -> if (command && !repeated) {
                NSPasteboard.generalPasteboard.stringForType(NSPasteboardTypeString)?.let { edit { insert(it.trim()) } }
            }
            SDLK_C, SDLK_X -> if (command && !repeated) edit {
                if (start != end) {
                    copy(selection)
                    if (key == SDLK_X) insert("")
                }
            }
        }
    }

    fun click(mx: Int, my: Int, clicks: Int, canvas: Canvas) {
        val path = created
        if (path != null) {
            val cd = "cd '" + path.replace("'", "'\\''") + "' && "
            when {
                finder.contains(mx, my) -> NSWorkspace.sharedWorkspace.openURL(NSURL.fileURLWithPath(path))
                another.contains(mx, my) -> {
                    created = null
                    copied = null
                    focus = title
                    title.selectAll()
                }
                copyMac.contains(mx, my) -> {
                    copy(cd + macCommand)
                    copied = copyMac
                }
                project.console != null && copyConsole.contains(mx, my) -> {
                    copy(cd + romCommand)
                    copied = copyConsole
                }
            }
            return
        }
        focus = when {
            titleBox.contains(mx, my) -> title
            packageBox.contains(mx, my) -> namespace
            else -> null
        }
        focus?.let { field ->
            if (clicks > 1) field.selectAll() else field.move(canvas.indexAt(field, mx))
        }
        val selection = starterBoxes.firstOrNull { it.second.contains(mx, my) }
        when {
            selection != null -> {
                starter = selection.first
                error = null
            }
            folderBox.contains(mx, my) -> pickDirectory()
            starter == Starter.PORTABLE && n64Box.contains(mx, my) -> {
                portableN64 = !portableN64
                error = null
            }
            submitBox.contains(mx, my) -> submit()
        }
    }
}
