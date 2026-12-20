import com.kengine.GameLoop
import com.kengine.createGameContext
import com.kengine.graphics.Color
import com.kengine.hooks.context.useContext
import com.kengine.math.Vec3
import com.kengine.sdl.RenderBackend
import com.kengine.three.*
import firstframe.FirstFrame
import kotlin.math.PI
import kotlin.math.sin

fun main(args: Array<String>) {
    val smoke = "--smoke" in args
    val game = FirstFrame()
    var frames = 0
    createGameContext(title = "First frame", width = 960, height = 540,
        renderBackend = RenderBackend.SDL_GPU_3D) {
        useContext(GpuContext.create(sdl), cleanup = true) {
            val scope = GpuResourceScope3D()
            try {
                val renderer = scope.track(MeshRenderer3D(this)) { it.cleanup() }
                fun cube(top: String, front: String, side: String): GpuMesh {
                    val a = Color.fromHex(top)
                    val b = Color.fromHex(front)
                    val c = Color.fromHex(side)
                    return scope.track(GpuMesh.cube(this, CubeFaceColors(b, b, c, c, a, c))) { it.cleanup() }
                }
                val base = cube("5b539b", "423a7b", "302866")
                val tile = cube("393666", "302953", "231e47")
                val mint = cube("b3ffe2", "55efbd", "28af9d")
                val glass = cube("231e47", "151431", "0c0b27")
                val light = cube("ffffff", "cefff7", "bdf5ea")
                val gold = cube("fff7b8", "ffcb55", "fa783c")
                val camera = OrbitCamera3D(target = Vec3(0.0, 0.0, 0.0), distance = 10.5,
                    yawRadians = 0.18f, pitchRadians = 0.86f, fovDegrees = 43f)
                GameLoop(60, update = { move(game) }, draw = {
                    render(0.045f, 0.055f, 0.14f, enableDepth = true) { frame ->
                        fun block(mesh: GpuMesh, x: Double, y: Double, z: Double,
                                  w: Double, h: Double, d: Double, rotation: Vec3 = Vec3(0.0, 0.0, 0.0)) {
                            renderer.draw(frame, mesh, Transform3D(Vec3(x, y, z), rotation, Vec3(w, h, d)), camera)
                        }
                        block(base, 0.0, -0.46, 0.0, 10.25, 0.62, 5.45)
                        block(if (game.complete) gold else mint, 0.0, -0.49, 0.0, 10.28, 0.08, 5.48)
                        for (i in -6..6) for (j in -3..3) {
                            block(tile, i / 1.3, -0.08, j / 1.3, 0.745, 0.16, 0.745)
                        }
                        val angle = game.ticks * PI / 90
                        for (star in game.stars) {
                            val x = star.x / 26.0
                            val z = star.y / 26.0
                            block(if (star.found) mint else base, x, 0.015, z, 0.58, 0.03, 0.58)
                            if (!star.found) block(gold, x, 0.48 + 0.08 * sin(angle + x), z,
                                0.36, 0.36, 0.36, Vec3(0.62, angle, PI / 4))
                        }
                        val x = game.x / 26.0
                        val z = game.y / 26.0
                        block(glass, x, 0.06, z, 0.44, 0.12, 0.38)
                        block(mint, x, 0.39, z, 0.6, 0.58, 0.51)
                        block(glass, x, 0.42, z + 0.26, 0.46, 0.21, 0.03)
                        for (eye in -1..1 step 2) block(light, x + eye * 0.11, 0.42, z + 0.28, 0.05, 0.12, 0.02)
                        block(gold, x, 0.72, z, 0.12, 0.08, 0.12)
                        frames++
                    }
                    if (smoke && frames > 0) isRunning = false
                }).start()
            } finally {
                scope.cleanup()
            }
        }
    }
    if (smoke) check(frames > 0)
}
