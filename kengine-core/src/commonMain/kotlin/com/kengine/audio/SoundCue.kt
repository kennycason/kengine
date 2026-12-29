package com.kengine.audio

/** Reusable one-shot definition. Cues in the same group share a cooldown within a slot. */
class SoundCue(
    val assetId: Int,
    val volume: Int = AudioContext.MAX_VOLUME,
    val priority: Int = 0,
    val group: Int = -1,
    val cooldownTicks: Int = 0
) {
    init {
        require(assetId != 0)
        require(group >= -1 && cooldownTicks >= 0)
        require(group >= 0 || cooldownTicks == 0)
    }
}

/** Selects one sound per tick. Use separate slots for effects that can play together. */
class SoundCueSlot(cooldownGroups: Int = 0) {
    private val waits = IntArray(cooldownGroups)
    private var pending: SoundCue? = null

    fun reset() {
        pending = null
        waits.fill(0)
    }

    fun beginTick() {
        pending = null
        for (i in waits.indices) if (waits[i] > 0) waits[i]--
    }

    /**
     * Higher priority wins, with the latest eligible cue breaking ties.
     * A cooldown starts on acceptance, even when a later cue replaces this one.
     */
    fun offer(cue: SoundCue): Boolean {
        val group = cue.group
        require(group < waits.size)
        if (group >= 0 && waits[group] > 0) return false
        val previous = pending
        if (previous != null && previous.priority > cue.priority) return false
        if (group >= 0) waits[group] = cue.cooldownTicks
        pending = cue
        return true
    }

    /** Consume the selection at the end of the tick, even when muted. */
    fun play(audio: AudioContext, muted: Boolean = false) {
        val cue = pending ?: return
        pending = null
        if (!muted) audio.playSound(cue.assetId, cue.volume)
    }
}
