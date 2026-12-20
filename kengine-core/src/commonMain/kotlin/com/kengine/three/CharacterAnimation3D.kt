package com.kengine.three

import kotlin.math.abs

/** Fixed-tick locomotion for a +Z-facing character. The game maps poses to meshes or sprites. */
class CharacterAnimation3D(
    private val runSpeed: Int,
    private val stepLength: Int,
    private val landingTicks: Int = 3
) {
    enum class Motion { IDLE, WALK, RUN, RISE, FALL, LAND }

    var motion = Motion.IDLE
        private set
    /** Zero on the first tick of the current motion. */
    var ticks = 0
        private set
    /** Eight directions in the same 1024-unit turn used by drawMesh3D. */
    var yaw = 0
        private set
    private var distance = 0

    /** Leading foot (-1 or +1), with a neutral passing pose (0) between steps. */
    val stride: Int get() = when {
        distance < stepLength / 2 -> 0
        distance < stepLength -> -1
        distance < stepLength + stepLength / 2 -> 0
        else -> 1
    }

    init {
        require(runSpeed > 0 && stepLength in 2..Int.MAX_VALUE / 2 && landingTicks >= 0)
    }

    fun reset(yaw: Int = 0) {
        motion = Motion.IDLE
        ticks = 0
        distance = 0
        this.yaw = yaw and 1023
    }

    /** Call once after each motor step. Rendering can sample the same pose any number of times. */
    fun update(body: CharacterMotor3D) {
        val dx = body.travelX
        val dz = body.travelZ
        val ax = abs(dx)
        val az = abs(dz)
        // Integer approximation of distance, including diagonal movement.
        val speed = maxOf(ax, az) + minOf(ax, az) / 2
        if (speed > 0) {
            yaw = when {
                ax * 2 < az -> if (dz > 0) 0 else 512
                az * 2 < ax -> if (dx > 0) 256 else 768
                dz > 0 -> if (dx > 0) 128 else 896
                else -> if (dx > 0) 384 else 640
            }
        }
        val airborne = motion == Motion.RISE || motion == Motion.FALL
        val next = when {
            !body.grounded -> if (body.rising) Motion.RISE else Motion.FALL
            airborne && landingTicks > 0 -> Motion.LAND
            motion == Motion.LAND && ticks + 1 < landingTicks -> Motion.LAND
            speed >= runSpeed -> Motion.RUN
            speed > 0 -> Motion.WALK
            else -> Motion.IDLE
        }
        distance = if (next == Motion.WALK || next == Motion.RUN) {
            (distance + speed) % (stepLength * 2)
        } else 0
        ticks = if (motion == next) ticks + 1 else 0
        motion = next
    }
}
