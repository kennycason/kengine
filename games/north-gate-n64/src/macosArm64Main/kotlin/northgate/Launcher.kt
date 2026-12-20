package northgate

import com.kengine.GameLoop
import com.kengine.PortableGameAdapter
import com.kengine.PortableGameRunner
import com.kengine.createGameContext

fun main(args: Array<String>) {
    createGameContext(title = "North Gate II", width = 320, height = 240) {
        if ("--smoke" in args) {
            val adapter = PortableGameAdapter(NorthGate())
            try {
                var presented = false
                GameLoop(frameRate = 60, update = adapter::update, draw = {
                    adapter.draw()
                    check(adapter.droppedRenderCommands == 0)
                    presented = true
                    isRunning = false
                }).start()
                check(presented)
            } finally {
                adapter.cleanup()
            }
        } else {
            PortableGameRunner { NorthGate() }
        }
    }
}
