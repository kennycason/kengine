import com.kengine.GameLoop
import com.kengine.PortableGameAdapter
import com.kengine.PortableGameRunner
import com.kengine.createGameContext
import firstframe.FirstFrame

fun main(args: Array<String>) {
    val smoke = "--smoke" in args
    createGameContext(title = "First frame", width = 320, height = 240) {
        if (smoke) {
            // Drive the adapter directly so failures propagate to the test process.
            val adapter = PortableGameAdapter(FirstFrame())
            var presented = false
            try {
                GameLoop(
                    frameRate = 60,
                    update = adapter::update,
                    draw = {
                        adapter.draw()
                        presented = true
                        isRunning = false
                    }
                ).start()
                check(presented) { "The loop exited before drawing a frame" }
            } finally {
                adapter.cleanup()
            }
        } else {
            PortableGameRunner { FirstFrame() }
        }
    }
    if (smoke) println("First frame submitted")
}
