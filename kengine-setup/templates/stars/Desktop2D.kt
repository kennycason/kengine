import com.kengine.GameLoop
import com.kengine.createGameContext
import firstframe.FirstFrame
import kotlin.math.sin

fun main(args: Array<String>) {
    val smoke = "--smoke" in args
    val game = FirstFrame()
    createGameContext(title = "First frame", width = 960, height = 540) {
        val font = font.addFont("hud", "/System/Library/Fonts/Menlo.ttc", 16f, smooth = true)
        GameLoop(60, update = { move(game) }, draw = {
            sdl.fillScreen(0x11182dffu)
            val cx = sdl.screenWidth / 2.0
            val cy = sdl.screenHeight / 2.0
            val scale = minOf(sdl.screenWidth / 320.0, sdl.screenHeight / 180.0)
            fun box(x: Double, y: Double, w: Double, h: Double, color: UInt) {
                geometry.fillRectangle(cx + x * scale, cy + y * scale, w * scale, h * scale, color)
            }
            fun dot(x: Double, y: Double, r: Double, color: UInt) {
                geometry.fillCircle(cx + x * scale, cy + y * scale, (r * scale).toInt(), color)
            }
            box(-131.0, -68.0, 262.0, 136.0, 0x504585ffu)
            box(-130.0, -67.0, 260.0, 134.0, 0x201d43ffu)
            for (i in -6..6) for (j in -3..3) dot(i * 20.0, j * 20.0, 0.5, 0x685d99ffu)
            for (star in game.stars) {
                if (star.found) continue
                val x = star.x.toDouble()
                val y = star.y.toDouble()
                val size = 6 + sin((game.ticks + star.x) * kotlin.math.PI / 45)
                dot(x, y, size + 3, 0x453369ffu)
                box(x - size, y - 1, size * 2, 2.0, 0xffb04dffu)
                box(x - 1, y - size, 2.0, size * 2, 0xffb04dffu)
                dot(x, y, 3.5, 0xffdb68ffu)
                dot(x, y, 1.5, 0xfff6caffu)
            }
            val x = game.x.toDouble()
            val y = game.y.toDouble()
            dot(x, y + 2, 7.0, 0x121327ffu)
            dot(x, y, 7.0, 0x73f5ccffu)
            box(x - 5, y - 2, 10.0, 4.0, 0x131d3affu)
            for (eye in -2..2 step 4) dot(x + eye, y, 0.8, 0xffffffffu)
            val label = if (game.complete) "ALL STARS FOUND!" else "COLLECT THE STARS"
            font.drawText(label, (cx - 130 * scale).toInt(), (cy - 79 * scale).toInt(), 0x84ffd9ffu)
            font.drawText("WASD / ARROWS   MOVE      SPACE   RESET", (cx - 130 * scale).toInt(),
                (cy + 72 * scale).toInt(), 0xcfc5ffffu)
            sdl.flipScreen()
            if (smoke) isRunning = false
        }).start()
    }
    if (smoke) check(game.ticks > 0)
}
