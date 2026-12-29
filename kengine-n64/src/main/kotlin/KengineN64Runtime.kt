@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.kengine.audio.AudioContext
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.PortableGame
import com.kengine.render.RenderContext
import kengine.n64runtime.n64GameName
import kengine.n64runtime.createN64PortableGame
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.pin

private const val INPUT_LEFT = 1
private const val INPUT_RIGHT = 1 shl 1
private const val INPUT_UP = 1 shl 2
private const val INPUT_DOWN = 1 shl 3
private const val INPUT_A = 1 shl 4
private const val INPUT_B = 1 shl 5
private const val INPUT_START = 1 shl 6
private const val INPUT_C_UP = 1 shl 7
private const val INPUT_C_DOWN = 1 shl 8
private const val INPUT_L = 1 shl 9
private const val INPUT_R = 1 shl 10
private const val INPUT_Z = 1 shl 11
private const val INPUT_C_LEFT = 1 shl 12
private const val INPUT_C_RIGHT = 1 shl 13
// Buttons occupy bits 0..13. Two signed-byte stick axes use bits 14..29,
// deliberately leaving the sign bit clear across the experimental ABI bridge.
private const val INPUT_STICK_X_SHIFT = 14
private const val INPUT_STICK_Y_SHIFT = 22
private const val N64_STICK_MAX = 85
private const val COMMAND_CAPACITY = 512
private const val AUDIO_COMMAND_CAPACITY = 16

private class KengineN64Runtime {
    private val input = InputState()
    private val audio = AudioContext(AUDIO_COMMAND_CAPACITY)
    private val render = RenderContext(COMMAND_CAPACITY)
    val renderBudget get() = render.budget
    val audioBudget get() = audio.budget
    // C borrows these buffers from start until cleanup. Writing through
    // CPointer<IntVar>[i] allocates wrappers per field on the N64 compiler.
    // With gc=noop even a five-command frame would exhaust the heap.
    private lateinit var renderWords: Pinned<IntArray>
    private lateinit var audioWords: Pinned<IntArray>
    private var game: PortableGame? = null
    private var started = false
    private var supportsWorld3D = false
    private var checksum = 0x4E_36_34

    fun start(world3D: Boolean): String {
        if (!started) {
            supportsWorld3D = world3D
            val createdGame = createN64PortableGame()
            createdGame.attachStorage(N64PortableStorage(createdGame.storageNamespace))
            renderWords = IntArray(COMMAND_CAPACITY * RenderContext.FIELD_COUNT).pin()
            audioWords = IntArray(AUDIO_COMMAND_CAPACITY * AudioContext.FIELD_COUNT).pin()
            game = createdGame
            started = true
            checksum = mix(checksum, n64GameName().length)
        }
        return "started ${snapshotPayload()}"
    }

    fun update(hostFrame: Int, inputMask: Int): Int {
        val activeGame = game ?: return -1
        inputFromMask(inputMask)
        activeGame.update(input)
        checksum = mix(checksum xor input.mask, hostFrame)
        return checksum
    }

    fun audio(hostFrame: Int): Int {
        val activeGame = game ?: return -1
        audio.beginFrame()
        activeGame.audio(audio)
        checksum = mix(checksum + audio.commandCount, audio.droppedCommandCount xor hostFrame)
        return checksum
    }

    fun draw(hostFrame: Int, screenWidth: Int, screenHeight: Int): Int {
        val activeGame = game ?: return -1
        render.beginFrame(screenWidth, screenHeight, supportsWorld3D)
        activeGame.draw(render)
        checksum = mix(checksum + render.commandCount, render.droppedCommandCount xor hostFrame)
        return checksum
    }

    fun step(
        hostFrame: Int,
        inputMask: Int,
        screenWidth: Int,
        screenHeight: Int
    ): Int {
        val activeGame = game ?: return -1

        inputFromMask(inputMask)
        activeGame.update(input)
        checksum = mix(checksum xor input.mask, hostFrame)

        audio.beginFrame()
        activeGame.audio(audio)
        checksum = mix(checksum + audio.commandCount, audio.droppedCommandCount xor hostFrame)

        render.beginFrame(screenWidth, screenHeight, supportsWorld3D)
        activeGame.draw(render)
        checksum = mix(checksum + render.commandCount, render.droppedCommandCount xor hostFrame)

        return render.commandCount
    }

    fun snapshot(): String {
        val state = if (started) "running" else "stopped"
        return "$state ${snapshotPayload()}"
    }

    fun cleanup(): String {
        val message = "cleanup ${snapshotPayload()}"
        if (started) {
            try {
                game?.cleanup()
            } finally {
                renderWords.unpin()
                audioWords.unpin()
                game = null
                started = false
            }
        }
        return message
    }

    fun renderBuffer(): CPointer<IntVar>? = if (started) renderWords.addressOf(0) else null

    fun audioBuffer(): CPointer<IntVar>? = if (started) audioWords.addressOf(0) else null

    fun copyCommands(maxCommands: Int): Int =
        if (started) render.copyCommandsTo(renderWords.get(), maxCommands) else 0

    fun copyAudioCommands(maxCommands: Int): Int =
        if (started) audio.copyCommandsTo(audioWords.get(), maxCommands) else 0

    fun commandText(commandIndex: Int): String {
        return render.commandText(commandIndex)
    }

    fun droppedRenderCommands(): Int {
        return render.droppedCommandCount
    }

    fun droppedAudioCommands(): Int {
        return audio.droppedCommandCount
    }

    private fun inputFromMask(inputMask: Int) {
        input.reset()
        input.set(InputButton.DPAD_LEFT, (inputMask and INPUT_LEFT) != 0)
        input.set(InputButton.DPAD_RIGHT, (inputMask and INPUT_RIGHT) != 0)
        input.set(InputButton.DPAD_UP, (inputMask and INPUT_UP) != 0)
        input.set(InputButton.DPAD_DOWN, (inputMask and INPUT_DOWN) != 0)
        input.set(InputButton.A, (inputMask and INPUT_A) != 0)
        input.set(InputButton.B, (inputMask and INPUT_B) != 0)
        input.set(InputButton.START, (inputMask and INPUT_START) != 0)
        input.set(InputButton.C_UP, (inputMask and INPUT_C_UP) != 0)
        input.set(InputButton.C_DOWN, (inputMask and INPUT_C_DOWN) != 0)
        input.set(InputButton.C_LEFT, (inputMask and INPUT_C_LEFT) != 0)
        input.set(InputButton.C_RIGHT, (inputMask and INPUT_C_RIGHT) != 0)
        input.set(InputButton.L, (inputMask and INPUT_L) != 0)
        input.set(InputButton.R, (inputMask and INPUT_R) != 0)
        input.set(InputButton.Z, (inputMask and INPUT_Z) != 0)
        input.setLeftStick(
            normalizeN64StickAxis(signedByte(inputMask ushr INPUT_STICK_X_SHIFT)),
            normalizeN64StickAxis(signedByte(inputMask ushr INPUT_STICK_Y_SHIFT))
        )
    }

    private fun signedByte(value: Int): Int {
        val byteValue = value and 0xFF
        return if (byteValue >= 0x80) byteValue - 0x100 else byteValue
    }

    private fun normalizeN64StickAxis(value: Int): Int {
        return ((value * InputState.ANALOG_AXIS_MAX) / N64_STICK_MAX)
            .coerceIn(-InputState.ANALOG_AXIS_MAX, InputState.ANALOG_AXIS_MAX)
    }

    private fun snapshotPayload(): String {
        return "${game?.let { n64GameName() } ?: "without game"} commands=${render.commandCount}/${render.droppedCommandCount} audio=${audio.commandCount}/${audio.droppedCommandCount} checksum=$checksum"
    }

    private fun mix(value: Int, salt: Int): Int {
        return (value * 1_103_515_245 + 12_345) xor salt
    }
}

private val kengineN64Runtime = KengineN64Runtime()

fun kengineN64RuntimeStart(world3D: Int): String {
    return kengineN64Runtime.start(world3D != 0)
}

fun kengineN64RuntimeUpdate(hostFrame: Int, inputMask: Int): Int {
    return kengineN64Runtime.update(hostFrame, inputMask)
}

fun kengineN64RuntimeAudio(hostFrame: Int): Int {
    return kengineN64Runtime.audio(hostFrame)
}

fun kengineN64RuntimeDraw(hostFrame: Int, screenWidth: Int, screenHeight: Int): Int {
    return kengineN64Runtime.draw(hostFrame, screenWidth, screenHeight)
}

fun kengineN64RuntimeStep(
    hostFrame: Int,
    inputMask: Int,
    screenWidth: Int,
    screenHeight: Int
): Int {
    return kengineN64Runtime.step(
        hostFrame = hostFrame,
        inputMask = inputMask,
        screenWidth = screenWidth,
        screenHeight = screenHeight
    )
}

fun kengineN64RuntimeSnapshot(): String {
    return kengineN64Runtime.snapshot()
}

fun kengineN64RuntimeCleanup(): String {
    return kengineN64Runtime.cleanup()
}

fun kengineN64RuntimeRenderBuffer(): CPointer<IntVar>? = kengineN64Runtime.renderBuffer()

fun kengineN64RuntimeAudioBuffer(): CPointer<IntVar>? = kengineN64Runtime.audioBuffer()

fun kengineN64RuntimeCopyCommands(maxCommands: Int): Int = kengineN64Runtime.copyCommands(maxCommands)

fun kengineN64RuntimeCopyAudioCommands(maxCommands: Int): Int = kengineN64Runtime.copyAudioCommands(maxCommands)

fun kengineN64RuntimeCommandText(commandIndex: Int): String {
    return kengineN64Runtime.commandText(commandIndex)
}

fun kengineN64RuntimeDroppedRenderCommands(): Int {
    return kengineN64Runtime.droppedRenderCommands()
}

fun kengineN64RuntimeDroppedAudioCommands(): Int {
    return kengineN64Runtime.droppedAudioCommands()
}

// Read cumulative counters after drawing. AudioContext has already seen
// all catch-up ticks, even when the last tick was silent.
fun kengineN64RuntimePeakRenderCommands(): Int = kengineN64Runtime.renderBudget.peak
fun kengineN64RuntimePeakAudioCommands(): Int = kengineN64Runtime.audioBudget.peak
fun kengineN64RuntimeTotalDroppedRenderCommands(): Int = kengineN64Runtime.renderBudget.totalDropped
fun kengineN64RuntimeTotalDroppedAudioCommands(): Int = kengineN64Runtime.audioBudget.totalDropped
