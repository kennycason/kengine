package com.kengine.audio

/**
 * Owns the host's single looping music channel. Call [sustain] once per audio tick.
 * A new asset fades the old one by [fadeStep] volume units per tick, then leaves it
 * at zero for [silentTicks] ticks to give a buffered mixer time to hear the fade.
 */
class MusicLoop(private val fadeStep: Int, private val silentTicks: Int) {
    init {
        require(fadeStep in 1..AudioContext.MAX_VOLUME && silentTicks > 0)
    }

    private var playing = 0
    private var level = 0
    private var quiet = 0

    /** The latest request wins, including a return to the original loop during a fade. */
    fun sustain(audio: AudioContext, assetId: Int, volume: Int = AudioContext.MAX_VOLUME) {
        if (assetId == 0) return
        val fading = playing != 0 && playing != assetId && quiet < silentTicks
        val next = if (fading) playing else assetId
        val gain = if (fading) maxOf(0, level - fadeStep) else volume.coerceIn(0, AudioContext.MAX_VOLUME)
        if (playing != next || level != gain) {
            val before = audio.commandCount
            audio.loopMusic(next, gain)
            // A full buffer leaves the mixer unchanged. Retry on the next tick.
            if (audio.commandCount == before) return
            playing = next
            level = gain
        }
        if (level > 0) quiet = 0 else if (quiet < silentTicks) quiet++
    }

    fun stop(audio: AudioContext) {
        if (playing == 0) return
        val before = audio.commandCount
        audio.stopMusic(playing)
        if (audio.commandCount == before) return
        playing = 0
        level = 0
        quiet = 0
    }
}
