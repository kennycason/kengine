package mario64

import com.kengine.render.RenderAssetId
import com.kengine.render.RenderContext
import kotlin.math.abs

/** One reusable actor per spawn. Only nearby actors query the collision grid. */
internal class BattlefieldEnemy(private val homeX: Int, private val homeZ: Int, val boss: Boolean = false) {
    var x = homeX
        private set
    var y = 0
        private set
    var z = homeZ
        private set
    var health = 0
        private set
    private var direction = 1
    private var yaw = 0
    private var tick = 0
    private var cooldown = 0
    private val meshId = if (boss) RenderAssetId.mesh("bowser") else RenderAssetId.mesh("goomba")
    val height = if (boss) 225 else 96
    private val radius = if (boss) 125 else 46

    fun reset(grid: StaticTriangleGrid3D) {
        x = homeX
        z = homeZ
        y = grid.groundHeightAt(x, z)
        health = if (boss) 3 else 1
        direction = 1
        yaw = 256
        tick = 0
        cooldown = 0
    }

    fun near(px: Int, py: Int, pz: Int): Boolean {
        val dx = px - x
        val dz = pz - z
        return health > 0 && abs(py - y) < 900 && dx * dx + dz * dz < 1800 * 1800
    }

    fun step(grid: StaticTriangleGrid3D, px: Int, pz: Int) {
        if (cooldown > 0) {
            cooldown--
            return
        }
        tick++
        var dx = direction * 4
        var dz = 0
        if (boss) {
            // Turn toward the player, wind up, then commit to a straight charge.
            val phase = tick % 90
            val returning = abs(x - homeX) > 430 || abs(z - homeZ) > 430
            if (returning || phase < 65) {
                yaw = if (returning) yawForDirection(homeX - x, homeZ - z)
                else yawForDirection(px - x, pz - z)
            }
            val speed = when {
                returning -> 8
                phase < 50 -> 4
                phase < 65 -> 0
                else -> 16
            }
            dx = trigMul(speed, sinAngle(yaw))
            dz = trigMul(speed, cosAngle(yaw))
        } else {
            if (abs(x + dx - homeX) > 160) {
                direction = -direction
                dx = -dx
            }
            yaw = if (dx > 0) 256 else 768
        }
        if (dx == 0 && dz == 0) return
        val nextY = grid.groundHeightAt(x + dx, z + dz, y + 24)
        if (nextY < y - 24 || grid.resolveWalls(x + dx, y + 50, z + dz, radius)) {
            direction = -direction
            return
        }
        x += dx
        z += dz
        y = nextY
    }

    fun contact(grid: StaticTriangleGrid3D, px: Int, py: Int, pz: Int, previousY: Int): Boolean {
        if (health == 0 || cooldown > 0 || py > y + height || py + 150 <= y) return false
        val dx = px - x
        val dz = pz - z
        val reach = radius + 44
        if (dx * dx + dz * dz > reach * reach) return false
        val sample = minOf(y + height, maxOf(py, previousY) + 48)
        return grid.clearFraction(x, sample, z, dx, 0, dz, 0) == StaticTriangleGrid3D.NORMAL_SCALE
    }

    fun stomp(pound: Boolean) {
        health = maxOf(0, health - if (pound) 2 else 1)
        // Allow a deliberate ground pound on the way down from a rebound.
        cooldown = 9
        tick = 0
    }

    fun draw(render: RenderContext) {
        val windingUp = boss && tick % 90 in 50..64
        val scale = when {
            cooldown > 0 -> 820
            windingUp -> 900
            else -> 1000
        }
        // The boss faces +X in its source mesh. The smaller patrols waddle.
        val facing = if (boss) yaw - 256 else yaw + trigMul(24, sinAngle(tick * 48))
        val bob = if (boss || tick == 0) 0 else abs(trigMul(6, sinAngle(tick * 48)))
        render.drawMesh3D(meshId, x, y + bob, z, wrapAngle(facing), scale = scale)
    }
}
