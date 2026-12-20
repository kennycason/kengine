package firstframe

// One unit is one pixel in a 320 x 180 world. Positive Y points south.
class FirstFrame {
    val stars = listOf(Star(-99, -39), Star(-69, 42), Star(0, -39), Star(69, 42), Star(99, -39))
    var x = 0
        private set
    var y = 21
        private set
    var ticks = 0
        private set
    val complete get() = stars.all { it.found }

    class Star(val x: Int, val y: Int) {
        var found = false
            internal set
    }

    fun update(dx: Int, dy: Int, reset: Boolean) {
        if (reset) {
            x = 0
            y = 21
            ticks = 0
            for (star in stars) star.found = false
            return
        }
        ticks = (ticks + 1) % 360
        val speed = if (dx != 0 && dy != 0) 2 else 3
        x = (x + dx * speed).coerceIn(-120, 120)
        y = (y + dy * speed).coerceIn(-57, 57)
        for (star in stars) {
            val a = x - star.x
            val b = y - star.y
            if (a * a + b * b <= 11 * 11) star.found = true
        }
    }
}
