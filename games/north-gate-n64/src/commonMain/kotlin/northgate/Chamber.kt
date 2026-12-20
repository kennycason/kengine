package northgate

import com.kengine.math.IntRect
import com.kengine.three.CharacterMotor3D
import com.kengine.three.HeightField3D
import com.kengine.three.MeshClip3D
import com.kengine.three.SolidBox3D

internal object Art {
    const val IDLE = 3
    const val LEFT = 4
    const val RIGHT = 5
    const val RISE = 6
    const val FALL = 7
    const val LAND = 8
    const val SUN = 9
    const val LIFT = 10
    const val SHADOW = 11
    val FLIGHT = MeshClip3D(firstMeshId = 40, frameCount = 8, ticksPerFrame = 2)
}

// The JVM baker and portable game both read these coordinates.
internal class Sun(val bit: Int, val y: Int, val z: Int)

internal class Chamber(
    val id: Int,
    val meshBase: Int,
    val blocks: Array<SolidBox3D>,
    val suns: Array<Sun>
) : HeightField3D {
    override fun heightAt(x: Int, z: Int) = if (id == COURT) (240 - z).coerceIn(0, 120) / 5 else 0

    fun motor() = CharacterMotor3D(
        radius = RADIUS, height = 52, jumpSpeed = 12,
        bounds = IntRect(-HALF, -HALF, HALF * 2, HALF * 2),
        ground = this, walls = emptyArray(), solids = blocks,
        maxGroundChange = 2, stepHeight = 6
    )

    companion object {
        const val HALF = 360
        const val RADIUS = 16
        const val GATE = 65
        const val COURT = 1
        const val CAVE = 2
        const val LIFT_HALF = 52
        const val LIFT_Z = -70
        const val SUMMIT = 144

        val court = Chamber(COURT, 20, arrayOf(
            // Three spans let the camera see through just the obstructing section.
            SolidBox3D(-250, 104, -60, -90, 124, 60),
            SolidBox3D(-90, 104, -60, 90, 124, 60),
            SolidBox3D(90, 104, -60, 250, 124, 60),
            SolidBox3D(-236, 24, -58, -152, 104, 58),
            SolidBox3D(152, 24, -58, 236, 104, 58),
            SolidBox3D(-250, 0, 95, -140, 78, 185),
            SolidBox3D(140, 0, 95, 250, 78, 185)
        ), arrayOf(Sun(1, 24, 0), Sun(2, 124, 0)))

        val cave = Chamber(CAVE, 30, arrayOf(
            SolidBox3D(-150, 72, 30, 150, 96, 150),
            SolidBox3D(-150, 0, 30, -88, 72, 150),
            SolidBox3D(88, 0, 30, 150, 72, 150),
            SolidBox3D(-130, 0, -360, 130, SUMMIT, -164)
        ), arrayOf(Sun(4, 0, 90), Sun(8, SUMMIT, -246)))
    }
}
