package northgate

import com.kengine.PortableGame
import com.kengine.input.InputButton
import com.kengine.input.InputState
import com.kengine.render.RenderContext
import com.kengine.three.CharacterAnimation3D
import com.kengine.three.CharacterAnimation3D.Motion
import com.kengine.three.CharacterControls3D
import com.kengine.three.MovingPlatform3D
import com.kengine.three.PortableThirdPersonCamera
import kotlin.math.abs

class NorthGate : PortableGame {
    private val court = Chamber.court.motor()
    private val cave = Chamber.cave.motor()
    internal var room = Chamber.court
        private set
    internal val body get() = if (room.id == Chamber.COURT) court else cave
    private val controls = CharacterControls3D()
    private val animation = CharacterAnimation3D(runSpeed = 4, stepLength = 40)
    private val camera = PortableThirdPersonCamera(350, 275, -82)
    private val lift = MovingPlatform3D(Chamber.LIFT_HALF, Chamber.LIFT_HALF)
    private val decks = arrayOf(lift)
    private var previous = 0
    private var spin = 0
    private var flightTick = 0
    private var phase = 0
    internal var found = 0
        private set
    internal var home = false
        private set

    init {
        enter(Chamber.court, 240)
    }

    private fun enter(next: Chamber, z: Int) {
        room = next
        body.reset(0, z)
        animation.reset()
        camera.yaw = 512
        camera.snap(0, body.y, z)
        phase = 0
        lift.moveTo(0, 0, Chamber.LIFT_Z)
    }

    override fun update(input: InputState) {
        val pressed = input.mask and previous.inv()
        previous = input.mask
        if (pressed and InputState.bitFor(InputButton.START) != 0) {
            found = 0
            home = false
            spin = 0
            flightTick = 0
            enter(Chamber.court, 240)
            return
        }
        spin = (spin + 6) and 1023
        flightTick = (flightTick + 1) % Art.FLIGHT.durationTicks
        val inside = room.id == Chamber.CAVE
        if (inside) {
            // Dwell for 48 ticks at each end. Walk aboard at the bottom.
            phase = (phase + 1) % 240
            val top = ((120 - abs(120 - phase)) * 2 - 48).coerceIn(0, Chamber.SUMMIT)
            lift.moveTo(0, top, Chamber.LIFT_Z)
        }
        val turn = input.axis(InputButton.L, InputButton.R) + input.axis(InputButton.C_LEFT, InputButton.C_RIGHT)
        camera.yaw = if (input.isPressed(InputButton.B)) 512
            else (camera.yaw - turn.coerceIn(-1, 1) * 4).coerceIn(384, 640)
        controls.read(input, camera)
        val jump = pressed and InputState.bitFor(InputButton.A) != 0
        val player = body
        player.step(controls.dx, controls.dz, jump, if (inside) decks else null)
        animation.update(player)
        // Follow the deck on a ride and limit vertical camera travel on jumps.
        val focusY = if (player.grounded) player.y else maxOf(player.floorY, player.y - 56)
        camera.follow(player.x, focusY, player.z)

        for (i in room.suns.indices) {
            val sun = room.suns[i]
            if (abs(player.x) <= 34 && abs(player.z - sun.z) <= 34 && abs(player.y - sun.y) <= 32) {
                found = found or sun.bit
            }
        }
        if (abs(player.x) > Chamber.GATE - Chamber.RADIUS || !player.grounded) return
        val edge = Chamber.HALF - Chamber.RADIUS
        if (inside && player.z == edge && controls.dz > 0) {
            enter(Chamber.court, -280)
        } else if (!inside && player.z == -edge && controls.dz < 0) {
            enter(Chamber.cave, 270)
        } else if (!inside && found == 15 && player.z >= 240) {
            home = true
        }
    }

    internal val pose get() = when (animation.motion) {
        Motion.IDLE -> Art.IDLE
        Motion.WALK, Motion.RUN -> when (animation.stride) {
            -1 -> Art.LEFT
            1 -> Art.RIGHT
            else -> Art.IDLE
        }
        Motion.RISE -> Art.RISE
        Motion.FALL -> Art.FALL
        Motion.LAND -> Art.LAND
    }

    private val hint get() = when {
        home -> "GATE RESTORED"
        found == 15 -> "RETURN SOUTH"
        room.id == Chamber.CAVE && found and 4 == 0 -> "UNDER THE ARCH"
        room.id == Chamber.CAVE && found and 8 != 0 -> "BACK SOUTH"
        room.id == Chamber.CAVE && body.support != null && body.y >= 100 -> "JUMP NORTH"
        room.id == Chamber.CAVE -> "RIDE THE LIFT"
        found and 1 == 0 -> "UNDER BRIDGE"
        found and 2 == 0 -> "CLIMB VIA SIDES"
        else -> "ENTER NORTH GATE"
    }

    override fun draw(render: RenderContext) {
        render.clear(if (room.id == Chamber.COURT) 0xffab705c.toInt() else 0xff32152b.toInt())
        if (render.supportsWorld3D) drawScene(render) else drawMap(render)
        val ink = 0xff321c1a.toInt()
        val gold = 0xff60dcff.toInt()
        render.fillRect(0, 208, 320, 32, ink)
        render.drawText(hint, 9, 218, if (home) gold else -1, 2)
        for (i in 0..3) {
            val x = 214 + i * 14
            val color = if (found and (1 shl i) != 0) gold else 0xff876750.toInt()
            render.drawTriangle(x, 216, x - 5, 224, x + 5, 224, color)
            render.drawTriangle(x, 232, x - 5, 224, x + 5, 224, color)
        }
        val nx = 292 - camera.worldX(0, 10)
        val ny = 230 + camera.worldZ(0, 10)
        render.drawLine(292, 230, nx, ny, -1)
        render.drawText("N", nx - 2, ny - 8, gold, 1)
    }

    private fun drawScene(render: RenderContext) {
        val x = body.x
        val y = body.y
        val z = body.z
        render.drawWorld3D(room.id, camera.x, camera.y, camera.z, camera.yaw, camera.pitch, 340)
        render.drawMesh3D(pose, x, y, z, animation.yaw)
        // Hover above the south path. The wings and body motion come from the GLB.
        val drift = (abs(spin - 512) - 256) / 12
        val bob = abs((spin and 511) - 256) / 16
        render.drawMesh3D(Art.FLIGHT.meshAt(flightTick), -96 + drift, 78 + bob, 235, drift)
        for (i in room.blocks.indices) {
            val box = room.blocks[i]
            if (!camera.obstructed(x, y + 4, z, box, targetHeight = 46)) {
                render.drawMesh3D(room.meshBase + i, 0, 0, 0)
            }
        }
        var shadow = body.floorY
        if (room.id == Chamber.CAVE) {
            val r = lift.halfWidth
            if (!camera.obstructed(x, y + 4, z, -r, lift.y - 8, lift.z - r, r, lift.y, lift.z + r, 46)) {
                render.drawMesh3D(Art.LIFT, 0, lift.y, lift.z)
            }
            if (abs(x) <= r && abs(z - lift.z) <= r && y >= lift.y) shadow = maxOf(shadow, lift.y)
        }
        if (y > shadow + 4) render.drawMesh3D(Art.SHADOW, x, shadow + 5, z)
        for (i in room.suns.indices) {
            val sun = room.suns[i]
            if (found and sun.bit != 0) continue
            // A cutaway bridge should reveal only the pickup on the player's level.
            if (room.id == Chamber.COURT && abs(z) <= 90 && abs(x) < 90 &&
                (sun.y > 80) != (y > 80)) continue
            render.drawMesh3D(Art.SUN, 0, sun.y + 32, sun.z, spin)
        }
    }

    private fun drawMap(render: RenderContext) {
        render.fillRect(70, 14, 180, 180, 0xff916435.toInt())
        for (i in room.blocks.indices) {
            val b = room.blocks[i]
            val color = if (body.y >= b.maxY) 0xff83b078.toInt() else 0xff594531.toInt()
            render.fillRect(160 + b.minX / 4, 104 + b.minZ / 4,
                (b.maxX - b.minX) / 4, (b.maxZ - b.minZ) / 4, color)
        }
        if (room.id == Chamber.CAVE) {
            render.fillRect(147, 104 + lift.z / 4 - 13, 26, 26, 0xff5378eb.toInt())
            render.fillRect(264, 160 - lift.y / 2, 20, 3, -1)
        }
        for (i in room.suns.indices) {
            val sun = room.suns[i]
            if (found and sun.bit == 0) render.fillRect(157 + i * 6, 101 + sun.z / 4, 5, 6, 0xff60dcff.toInt())
        }
        val x = 160 + body.x / 4
        val z = 104 + body.z / 4
        render.drawLine(x, z, x + camera.worldX(0, 12), z + camera.worldZ(0, 12), -1)
        render.fillRect(x - 4, z - 4, 8, 8, -1)
        render.fillRect(270, 152 - body.y / 2, 8, 8, 0xff60dcff.toInt())
    }

    override fun cleanup() {}
}
