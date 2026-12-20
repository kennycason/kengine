import com.kengine.GameContext
import firstframe.FirstFrame

fun GameContext.move(game: FirstFrame) {
    val keys = keyboard.keyboard
    if (keys.isEscapePressed()) isRunning = false
    val right = keys.isRightPressed() || keys.isDPressed()
    val left = keys.isLeftPressed() || keys.isAPressed()
    val down = keys.isDownPressed() || keys.isSPressed()
    val up = keys.isUpPressed() || keys.isWPressed()
    game.update(right.compareTo(left), down.compareTo(up), keys.isSpacePressed())
}
