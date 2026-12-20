package com.kengine.three

/**
 * Consecutive baked mesh IDs sampled by simulation tick. Define once in common
 * code and pass the same clip to the offline baker and the game. Tick zero
 * starts the first frame. A one-shot holds the final pose after playback.
 */
class MeshClip3D(
    val firstMeshId: Int,
    val frameCount: Int,
    val ticksPerFrame: Int,
    val loop: Boolean = true
) {
    init {
        require(frameCount > 0 && ticksPerFrame > 0 && frameCount <= Int.MAX_VALUE / ticksPerFrame)
        require(firstMeshId > 0 && firstMeshId <= Int.MAX_VALUE - (frameCount - 1))
    }

    val durationTicks = frameCount * ticksPerFrame

    fun meshAt(tick: Int): Int {
        val frame = maxOf(0, tick) / ticksPerFrame
        return firstMeshId + if (loop) frame % frameCount else minOf(frame, frameCount - 1)
    }
}
