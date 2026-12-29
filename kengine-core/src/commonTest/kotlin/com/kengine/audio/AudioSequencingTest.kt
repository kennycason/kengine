package com.kengine.audio

import kotlin.test.*

class AudioSequencingTest {
    private val audio = AudioContext(1)

    @Test fun stepTimingWrapsAndChangesOnTheFirstTick() {
        val clock = StepSequencer()
        val first = StepPattern(3, 7, 2)
        repeat(87) { tick ->
            clock.tick(first)
            assertEquals(tick / 21 % 2, clock.bar)
            assertEquals(tick / 3 % 7, clock.step)
            assertEquals(tick % 21, clock.tickInBar)
            assertEquals(tick % 3 == 0, clock.onStep)
        }
        val second = StepPattern(3, 7, 2)
        clock.tick(second)
        assertEquals(0, clock.tickInBar)
        assertTrue(clock.onStep)
        clock.tick(second)
        assertFalse(clock.onStep)
        clock.reset()
        clock.tick(second)
        assertTrue(clock.onStep)
        assertEquals(0, clock.tickInBar)
        val single = StepPattern(1, 1, 2)
        repeat(5) {
            clock.tick(single)
            assertEquals(it % 2, clock.bar)
            assertTrue(clock.onStep)
        }
    }

    @Test fun invalidTimingFailsBeforePlayback() {
        assertFailsWith<IllegalArgumentException> { StepPattern(0, 4, 1) }
        assertFailsWith<IllegalArgumentException> { StepPattern(1, -1, 1) }
        assertFailsWith<IllegalArgumentException> { StepPattern(1, 4, 0) }
        assertFailsWith<IllegalArgumentException> { StepPattern(Int.MAX_VALUE, 2, 1) }
        assertFailsWith<IllegalArgumentException> { MusicLoop(0, 6) }
        assertFailsWith<IllegalArgumentException> { MusicLoop(1, 0) }
    }

    private fun command(type: Int, id: Int, volume: Int) {
        assertEquals(1, audio.commandCount)
        assertEquals(type, audio.commandField(0, 0))
        assertEquals(id, audio.commandField(0, 1))
        assertEquals(volume, audio.commandField(0, 2))
        audio.beginFrame()
    }

    @Test fun loopFadesThenHoldsSilenceAndTakesTheLatestRequest() {
        val music = MusicLoop(fadeStep = 35, silentTicks = 6)
        music.sustain(audio, -3, 63)
        command(AudioCommandType.LOOP_MUSIC, -3, 63)
        music.sustain(audio, -3, 63)
        assertEquals(0, audio.commandCount)
        music.sustain(audio, 4, 80)
        command(AudioCommandType.LOOP_MUSIC, -3, 28)
        music.sustain(audio, 4, 80)
        command(AudioCommandType.LOOP_MUSIC, -3, 0)
        repeat(5) {
            music.sustain(audio, 5, 90)
            assertEquals(0, audio.commandCount)
        }
        music.sustain(audio, 5, 90)
        command(AudioCommandType.LOOP_MUSIC, 5, 90)
        music.sustain(audio, 6, 60)
        command(AudioCommandType.LOOP_MUSIC, 5, 55)
        music.sustain(audio, 5, 90)
        command(AudioCommandType.LOOP_MUSIC, 5, 90)
    }

    @Test fun rejectedMusicChangesAreRetriedAndStopAllowsRestart() {
        val music = MusicLoop(35, 2)
        audio.playSound(1)
        music.sustain(audio, 8, 30)
        command(AudioCommandType.PLAY_SOUND, 1, 255)
        music.sustain(audio, 8, 30)
        command(AudioCommandType.LOOP_MUSIC, 8, 30)
        audio.playSound(1)
        music.sustain(audio, 9)
        audio.beginFrame()
        music.sustain(audio, 9)
        command(AudioCommandType.LOOP_MUSIC, 8, 0)
        music.sustain(audio, 9)
        assertEquals(0, audio.commandCount)
        music.sustain(audio, 9)
        command(AudioCommandType.LOOP_MUSIC, 9, 255)
        audio.playSound(1)
        music.stop(audio)
        audio.beginFrame()
        music.stop(audio)
        command(AudioCommandType.STOP_MUSIC, 9, 0)
        music.stop(audio)
        assertEquals(0, audio.commandCount)
        music.sustain(audio, 9)
        command(AudioCommandType.LOOP_MUSIC, 9, 255)
        assertEquals(3, audio.budget.totalDropped)
    }

    @Test fun acceptedCuesShareCooldownsEvenWhenReplacedOrMuted() {
        val slot = SoundCueSlot(cooldownGroups = 2)
        val light = SoundCue(1, group = 0, cooldownTicks = 3)
        val heavy = SoundCue(2, group = 0, cooldownTicks = 3)
        val call = SoundCue(3, priority = 1, group = 1, cooldownTicks = 5)
        val alarm = SoundCue(4, 100, priority = 1)
        slot.beginTick()
        assertTrue(slot.offer(light))
        assertFalse(slot.offer(heavy))
        assertTrue(slot.offer(call))
        assertTrue(slot.offer(alarm))
        slot.play(audio)
        command(AudioCommandType.PLAY_SOUND, 4, 100)
        slot.play(audio)
        assertEquals(0, audio.commandCount)
        repeat(2) {
            slot.beginTick()
            assertFalse(slot.offer(heavy))
        }
        slot.beginTick()
        assertFalse(slot.offer(call))
        assertTrue(slot.offer(heavy))
        slot.play(audio, muted = true)
        slot.play(audio)
        assertEquals(0, audio.commandCount)
        slot.beginTick()
        assertFalse(slot.offer(heavy))
        slot.beginTick()
        assertTrue(slot.offer(call))
        slot.reset()
        slot.play(audio)
        assertEquals(0, audio.commandCount)
        assertTrue(slot.offer(alarm))
        assertFalse(slot.offer(light))
        slot.beginTick()
        assertTrue(slot.offer(light))
        slot.play(audio)
        command(AudioCommandType.PLAY_SOUND, 1, 255)
    }
}
