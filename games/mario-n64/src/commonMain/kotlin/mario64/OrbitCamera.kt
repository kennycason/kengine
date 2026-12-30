package mario64

/** Keep the requested orbit separate from temporary terrain corrections. */
internal class OrbitCamera {
    private var yaw = 128
    var viewYaw = yaw
        private set
    var pitch = -48
        private set
    var distance = Mario64Game.CAMERA_DISTANCE
        private set
    var x = 0
        private set
    var y = 0
        private set
    var z = 0
        private set
    private var requestedPitch = pitch

    fun reset() {
        yaw = 128
        viewYaw = yaw
        requestedPitch = -48
        pitch = requestedPitch
        distance = Mario64Game.CAMERA_DISTANCE
    }

    fun orbit(horizontal: Int, vertical: Int) {
        yaw = wrapAngle(yaw + horizontal * 18)
        requestedPitch = clampInt(requestedPitch + vertical * 9, -250, 250)
    }

    fun follow(grid: StaticTriangleGrid3D, tx: Int, ty: Int, tz: Int) {
        var targetY = ty + Mario64Game.CAMERA_TARGET_HEIGHT
        viewYaw = yaw
        // Retract immediately. Ease outward again once the sight line opens.
        val candidate = pitch + clampInt(requestedPitch - pitch, -9, 9)
        var available = clearance(grid, tx, targetY, tz, candidate)
        if (available >= 230) {
            pitch = candidate
        } else {
            // Try the previous angle first so a stationary camera never
            // oscillates between a blocked orbit and the overhead fallback.
            var angle = pitch
            pitch = candidate
            while (available < 230) {
                if (angle != candidate) {
                    val room = clearance(grid, tx, targetY, tz, angle)
                    if (room > available) {
                        available = room
                        pitch = angle
                    }
                }
                if (angle == -250) break
                angle = maxOf(-250, angle - 48)
            }
        }
        // A bridge can block every upward ray. Look along the passage first,
        // then down toward the deck if the target is jumping under the roof.
        var attempt = 0
        while (available < 190 && attempt < 5) {
            val turn = when (attempt) {
                2 -> 256
                3 -> -256
                4 -> 512
                else -> 0
            }
            val angle = if (attempt == 1) 64 else 0
            val room = clearance(grid, tx, targetY, tz, angle, yaw + turn)
            if (room > available) {
                pitch = angle
                viewYaw = wrapAngle(yaw + turn)
                available = room
            }
            attempt++
        }
        // Passing through a deck can put the torso inside its collision
        // surface. Only in that case try looking at the head instead.
        var direction = 0
        while (available < 120 && direction < 5) {
            val heading = if (direction == 0) yaw else (direction - 1) * 256
            val angle = if (direction == 0) -250 else 0
            val room = clearance(grid, tx, ty + 180, tz, angle, heading)
            if (room > available) {
                targetY = ty + 180
                viewYaw = heading
                pitch = angle
                available = room
            }
            direction++
        }
        distance = minOf(distance + 20, available)
        val horizontal = trigMul(distance, cosAngle(pitch))
        x = tx - trigMul(horizontal, sinAngle(viewYaw))
        y = targetY - trigMul(distance, sinAngle(pitch))
        z = tz - trigMul(horizontal, cosAngle(viewYaw))
    }

    private fun clearance(grid: StaticTriangleGrid3D, x: Int, y: Int, z: Int, angle: Int, heading: Int = yaw): Int {
        val arm = Mario64Game.CAMERA_DISTANCE
        val horizontal = trigMul(arm, cosAngle(angle))
        // The GL near plane is 20 units away and has a 22-unit half diagonal.
        val fraction = grid.clearFraction(x, y, z,
            -trigMul(horizontal, sinAngle(heading)), -trigMul(arm, sinAngle(angle)),
            -trigMul(horizontal, cosAngle(heading)), 30)
        return arm * fraction / StaticTriangleGrid3D.NORMAL_SCALE
    }
}
