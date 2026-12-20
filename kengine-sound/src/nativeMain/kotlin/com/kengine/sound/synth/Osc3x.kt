package com.kengine.sound.synth

import com.kengine.log.Logging
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cValue
import kotlinx.cinterop.pin
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import platform.posix.pow
import sdl3.SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK
import sdl3.SDL_AUDIO_F32
import sdl3.SDL_AudioSpec
import sdl3.SDL_ClearAudioStream
import sdl3.SDL_DestroyAudioStream
import sdl3.SDL_GetError
import sdl3.SDL_INIT_AUDIO
import sdl3.SDL_InitSubSystem
import sdl3.SDL_LockAudioStream
import sdl3.SDL_OpenAudioDeviceStream
import sdl3.SDL_PauseAudioStreamDevice
import sdl3.SDL_PutAudioStreamData
import sdl3.SDL_ResumeAudioStreamDevice
import sdl3.SDL_UnlockAudioStream

@OptIn(ExperimentalForeignApi::class)
class Osc3x(
    private val sampleRate: Int = 44100,
    private val bufferSize: Int = 512
) : Logging {

    data class OscillatorConfig(
        var enabled: Boolean = true,
        var frequency: Double = 440.0,
        var waveform: Oscillator.Waveform = Oscillator.Waveform.SINE,
        var detune: Double = 0.0,
        val adsr: ADSR = ADSR(),
        val lfo: LFO = LFO(),
        val filter: Filter = Filter(),
        var volume: Double = 1.0,
        var isTriggered: Boolean = false
    )

    private val configs = listOf(
        OscillatorConfig(),  // Osc 1
        OscillatorConfig(),  // Osc 2
        OscillatorConfig()   // Osc 3
    )

    val oscillators = configs.map {
        Oscillator(it.frequency, sampleRate, it.waveform, it.detune)
    }

    private var masterVolume = 1.0 // Global volume control
        get

    private val buffer = FloatArray(bufferSize)
    private val pinnedBuffer: Pinned<FloatArray> = buffer.pin()
    private val callbackRef: StableRef<Osc3x>
    private val stream: CPointer<cnames.structs.SDL_AudioStream>
    private var isCleanedUp = false

    init {
        check(SDL_InitSubSystem(SDL_INIT_AUDIO)) {
            "Failed to initialize SDL audio: ${SDL_GetError()?.toKString()}"
        }

        val srcSpec = cValue<SDL_AudioSpec> {
            freq = sampleRate
            format = SDL_AUDIO_F32
            channels = 1
        }

        callbackRef = StableRef.create(this)
        stream = SDL_OpenAudioDeviceStream(
            SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK,
            srcSpec,
            AUDIO_CALLBACK,
            callbackRef.asCPointer()
        ) ?: run {
            callbackRef.dispose()
            pinnedBuffer.unpin()
            error("Failed to open audio stream: ${SDL_GetError()?.toKString()}")
        }

        SDL_ResumeAudioStreamDevice(stream)
    }

    private companion object {
        val AUDIO_CALLBACK = staticCFunction {
                userdata: COpaquePointer?,
                stream: CPointer<cnames.structs.SDL_AudioStream>?,
                additionalAmount: Int,
                _: Int ->
            if (userdata != null && stream != null && additionalAmount > 0) {
                userdata.asStableRef<Osc3x>().get().supplyAudio(stream, additionalAmount)
            }
        }
    }

    /**
     * SDL invokes this from its audio thread whenever the device needs more
     * source data. Audio production therefore runs at the device cadence and
     * never depends on the render/update frame rate.
     */
    private fun supplyAudio(
        audioStream: CPointer<cnames.structs.SDL_AudioStream>,
        additionalAmount: Int
    ) {
        val bytesPerSample = Float.SIZE_BYTES
        var samplesRemaining = (additionalAmount + bytesPerSample - 1) / bytesPerSample

        var activeOscillators = 0
        for (index in configs.indices) {
            if (configs[index].enabled) activeOscillators++
        }

        while (samplesRemaining > 0) {
            val sampleCount = minOf(samplesRemaining, buffer.size)
            for (sampleIndex in 0 until sampleCount) {
                var sample = 0.0

                for (index in oscillators.indices) {
                    val config = configs[index]
                    if (!config.enabled) continue

                    if (!config.isTriggered) {
                        oscillators[index].trigger()
                        config.isTriggered = true
                    }
                    sample += oscillators[index].nextSample() * config.volume
                }

                buffer[sampleIndex] = if (activeOscillators > 0) {
                    (sample * masterVolume / activeOscillators).toFloat()
                } else {
                    0.0f
                }
            }

            if (!SDL_PutAudioStreamData(
                    audioStream,
                    pinnedBuffer.addressOf(0),
                    sampleCount * bytesPerSample
                )
            ) {
                return
            }
            samplesRemaining -= sampleCount
        }
    }

    private inline fun withAudioStreamLock(block: () -> Unit) {
        check(SDL_LockAudioStream(stream)) {
            "Failed to lock audio stream: ${SDL_GetError()?.toKString()}"
        }
        try {
            block()
        } finally {
            SDL_UnlockAudioStream(stream)
        }
    }

    // master volume control
    fun setMasterVolume(volume: Double) {
        withAudioStreamLock {
            masterVolume = volume.coerceIn(0.0, 1.0)
        }
    }

    fun setConfig(
        enabled: Boolean? = null,
        frequency: Double? = null,
        waveform: Oscillator.Waveform? = null,
        detune: Double? = null,
        volume: Double? = null
    ) {
        for (i in oscillators.indices) {
            setConfig(
                oscillator = i,
                enabled = enabled,
                frequency = frequency,
                waveform = waveform,
                detune = detune,
                volume = volume
            )
        }
    }

    // per-oscillator configuration
    fun setConfig(
        oscillator: Int,
        enabled: Boolean? = null,
        frequency: Double? = null,
        waveform: Oscillator.Waveform? = null,
        detune: Double? = null,
        volume: Double? = null
    ) {
        if (oscillator !in configs.indices) return // ignore invalid oscillator index

        withAudioStreamLock {
            val config = configs[oscillator]
            val osc = oscillators[oscillator]

            enabled?.let {
                if (it && !config.enabled) config.isTriggered = false
                config.enabled = it
            }
            frequency?.let { config.frequency = it.coerceIn(20.0, 20000.0) }
            waveform?.let { config.waveform = it }
            detune?.let { config.detune = it }
            volume?.let { config.volume = it.coerceIn(0.0, 1.0) }

            val detunedFrequency = config.frequency * pow(2.0, config.detune / 1200.0)
            osc.setFrequency(detunedFrequency)
            osc.setWaveform(config.waveform)
        }
    }

    // Individual setter functions for each parameter
    fun setEnabled(index: Int, enabled: Boolean) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            val config = configs[index]
            if (enabled && !config.enabled) config.isTriggered = false
            config.enabled = enabled
        }
    }

    fun setFrequency(index: Int, frequency: Double) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            val config = configs[index]
            config.frequency = frequency.coerceIn(20.0, 20000.0)
            updateOscillator(index)
        }
    }

    fun setWaveform(index: Int, waveform: Oscillator.Waveform) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            configs[index].waveform = waveform
            oscillators[index].setWaveform(waveform)
        }
    }

    fun setDetune(index: Int, detune: Double) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            configs[index].detune = detune
            updateOscillator(index)
        }
    }

    fun setVolume(index: Int, volume: Double) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            configs[index].volume = volume.coerceIn(0.0, 1.0)
        }
    }

    // Update oscillator frequency with detune
    private fun updateOscillator(index: Int) {
        val config = configs[index]
        val detunedFrequency = config.frequency * pow(2.0, config.detune / 1200.0)
        oscillators[index].setFrequency(detunedFrequency)
    }

    fun getConfig(oscillator: Int): OscillatorConfig {
        var snapshot: OscillatorConfig? = null
        withAudioStreamLock {
            snapshot = configs[oscillator].copy()
        }
        return snapshot!!
    }

    /**
     * Kept for source compatibility. Audio is supplied by SDL's audio thread,
     * so callers no longer need to pump samples from their update loop.
     */
    fun update() {
        // No-op. See documentation above.
    }

    fun getOscillatorControl(index: Int): OscillatorControl {
        return oscillators[index]
    }

    fun withOscillator(index: Int, block: Oscillator.() -> Unit) {
        if (index in oscillators.indices) {
            withAudioStreamLock {
                oscillators[index].block()
            }
        }
    }

    fun triggerNote(index: Int) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            oscillators[index].trigger()
            configs[index].isTriggered = true
        }
    }

    fun releaseNote(index: Int) {
        if (index !in configs.indices) return
        withAudioStreamLock {
            oscillators[index].release()
            // Keep this true so the callback does not immediately retrigger it.
            configs[index].isTriggered = true
        }
    }

    fun randomize() {
        withAudioStreamLock {
            configs.forEachIndexed { index, config ->
                config.enabled = (0..1).random() == 1
                config.frequency = (20..20000).random().toDouble()
                config.detune = (-50..50).random().toDouble()
                config.volume = (0..100).random() / 100.0
                config.waveform = Oscillator.Waveform.entries.toTypedArray().random()
                config.isTriggered = false

                updateOscillator(index)
                oscillators[index].setWaveform(config.waveform)
            }
        }
    }

    fun countEnabled(): Int {
        var count = 0
        withAudioStreamLock {
            for (config in configs) {
                if (config.enabled) count++
            }
        }
        return count
    }

    // Pause, resume, clear, and cleanup methods
    fun pause() = SDL_PauseAudioStreamDevice(stream)
    fun resume() = SDL_ResumeAudioStreamDevice(stream)
    fun clear() = SDL_ClearAudioStream(stream)
    fun cleanup() {
        if (isCleanedUp) return
        isCleanedUp = true
        SDL_DestroyAudioStream(stream)
        callbackRef.dispose()
        pinnedBuffer.unpin()
    }
}
