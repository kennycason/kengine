package mario64

import kotlin.math.abs

/** Collision-constrained orbit. The requested heading survives temporary obstructions. */
internal class OrbitCamera(
    private val arm: Int = 650,
    private val targetHeight: Int = 90
) {
    private var yaw = 128
    private var orbitStep = 0
    private var requestedPitch = -48
    private var lastGrid: StaticTriangleGrid3D? = null
    private var lastX = 0
    private var lastY = 0
    private var lastZ = 0
    private var settled = false
    var viewYaw = yaw
        private set
    var pitch = requestedPitch
        private set
    var distance = arm
        private set
    var x = 0
        private set
    var y = 0
        private set
    var z = 0
        private set

    fun reset() {
        lastGrid = null
        settled = false
        orbitStep = 0
        yaw = 128
        viewYaw = yaw
        requestedPitch = -48
        pitch = requestedPitch
        distance = arm
    }

    fun orbit(horizontal: Int, vertical: Int) {
        if (horizontal != 0 || vertical != 0) settled = false
        orbitStep = horizontal * 18
        yaw = wrapAngle(yaw + orbitStep)
        requestedPitch = clampInt(requestedPitch + vertical * 9, -250, 250)
    }

    fun follow(grid: StaticTriangleGrid3D, tx: Int, ty: Int, tz: Int) {
        var targetY = ty + targetHeight
        val dx = tx - lastX
        val dz = tz - lastZ
        val continuous = grid === lastGrid && abs(dx) <= 64 && abs(dz) <= 64
        val stationary = continuous && dx == 0 && dz == 0 && ty == lastY && orbitStep == 0
        if (stationary && settled) return
        lastY = ty
        lastGrid = grid
        lastX = tx
        lastZ = tz
        val turn = clampInt(wrapAngle(yaw - viewYaw + 512) - 512, -24, 24)
        var heading = if (continuous) wrapAngle(viewYaw + turn) else yaw
        var angle = if (continuous) pitch + clampInt(requestedPitch - pitch, -9, 9) else requestedPitch
        var available = clearance(grid, tx, targetY, tz, angle, heading)

        // With an unmoving target, only relax toward the requested orbit.
        // If that would hit the same obstruction, keep the known good view.
        if (stationary && available < MIN_VIEW) {
            settled = true
            return
        }
        if (stationary && available < distance - 60) {
            // Shorten the current arm first, then resume the requested orbit.
            val held = clearance(grid, tx, targetY, tz, pitch, viewYaw)
            if (held >= distance) {
                heading = viewYaw
                angle = pitch
                available = distance - 60
            }
        }

        // Anticipate the next few steps around a corner. Predictions only
        // guide the orbit. The actual arm must still pass a current-frame cast.
        if (continuous && !stationary) {
            val lift = if (distance > 430) 22 else 32
            val raised = maxOf(-250, pitch - lift)
            var ahead = arm
            if (dx != 0 || dz != 0 || orbitStep != 0) {
                ahead = clearance(grid, tx + dx * 4, targetY, tz + dz * 4, angle, heading + orbitStep * 4)
            }
            // Returning toward the requested pitch needs more clearance than
            // staying at the current one. Otherwise the view hunts at a lip.
            if (angle != pitch && (available < MIN_VIEW + 30 || available < distance - 60)) {
                val held = clearance(grid, tx, targetY, tz, pitch, heading)
                if (held >= MIN_VIEW && held > available) {
                    available = held
                    angle = pitch
                }
            }
            if (available < MIN_VIEW || ahead < MIN_VIEW || available < distance - 85) {
                val room = clearance(grid, tx, targetY, tz, raised, heading)
                if (room >= available || room >= distance - 60) {
                    available = room
                    angle = raised
                }
                // Slide along the obstruction before resorting to a steep
                // overhead view. Never interpolate an eye through geometry.
                if (available < distance - 85) {
                    val center = heading
                    val step = if (turn == 0) 18 else -turn
                    var i = 0
                    while (i < 2 && available < distance - 85) {
                        val side = wrapAngle(center + if (i == 0) step else -step)
                        val sideRoom = clearance(grid, tx, targetY, tz, raised, side)
                        if (sideRoom > available + 40) {
                            available = sideRoom
                            angle = raised
                            heading = side
                        }
                        i++
                    }
                }
            }
            if (ahead < distance - 85) available = minOf(available, maxOf(300, distance - 70))
        }

        // Walls and decks can meet above the player. Try the less steep
        // direction too before committing to a nearly vertical view.
        if (continuous && available < 160 && pitch < 0) {
            val flatter = minOf(0, pitch + 28)
            val room = clearance(grid, tx, targetY, tz, flatter, viewYaw)
            if (room >= MIN_VIEW) {
                angle = flatter
                heading = viewYaw
                available = room
            }
        }
        var probe = angle
        while (available < MIN_VIEW && probe > -250) {
            probe = maxOf(-250, probe - 32)
            val room = clearance(grid, tx, targetY, tz, probe, heading)
            if (room > available) {
                angle = probe
                available = room
            }
        }

        // Under a deck retain the last clear view before trying the passage
        // axes. A target embedded in a surface may need to move to the head.
        var attempt = 0
        while (available < 190 && attempt < 10) {
            val direction = when (attempt) {
                0 -> viewYaw
                3 -> viewYaw + 48
                4 -> viewYaw - 48
                5 -> viewYaw + 128
                6 -> viewYaw - 128
                7 -> yaw + 256
                8 -> yaw - 256
                9 -> yaw + 512
                else -> yaw
            }
            val slope = when (attempt) {
                0 -> pitch
                2 -> 64
                else -> 0
            }
            val room = clearance(grid, tx, targetY, tz, slope, direction)
            if (room > available) {
                angle = slope
                heading = wrapAngle(direction)
                available = room
            }
            attempt++
        }
        var direction = 0
        while (available < 120 && direction < 5) {
            val side = if (direction == 0) yaw else (direction - 1) * 256
            val slope = if (direction == 0) -250 else 0
            val room = clearance(grid, tx, ty + targetHeight * 2, tz, slope, side)
            if (room > available) {
                targetY = ty + targetHeight * 2
                heading = side
                angle = slope
                available = room
            }
            direction++
        }
        settled = stationary && heading == yaw && angle == requestedPitch && distance == available
        orbitStep = 0
        viewYaw = heading
        pitch = angle
        distance = minOf(distance + 20, available)
        val horizontal = trigMul(distance, cosAngle(pitch))
        x = tx - trigMul(horizontal, sinAngle(viewYaw))
        y = targetY - trigMul(distance, sinAngle(pitch))
        z = tz - trigMul(horizontal, cosAngle(viewYaw))
    }

    private fun clearance(grid: StaticTriangleGrid3D, x: Int, y: Int, z: Int, angle: Int, heading: Int): Int {
        val horizontal = trigMul(arm, cosAngle(angle))
        // The GL near plane is 20 units away and has a 22-unit half diagonal.
        val fraction = grid.clearFraction(x, y, z,
            -trigMul(horizontal, sinAngle(heading)), -trigMul(arm, sinAngle(angle)),
            -trigMul(horizontal, cosAngle(heading)), 30)
        return arm * fraction / StaticTriangleGrid3D.NORMAL_SCALE
    }

    private companion object {
        const val MIN_VIEW = 230
    }
}
