package com.kengine.input

/**
 * Button and stick transitions for one player. Call [update] once at the start
 * of each simulation tick, including menu and catch-up ticks. Both samples
 * are owned by this tracker because hosts reuse their input object.
 */
class InputEdges {
    private val previous = InputState()
    private val current = InputState()

    fun update(input: InputState) {
        previous.copyFrom(current)
        current.copyFrom(input)
    }

    fun reset() {
        previous.reset()
        current.reset()
    }

    fun isHeld(button: InputButton): Boolean = current.isPressed(button)

    fun justPressed(button: InputButton): Boolean =
        current.isPressed(button) && !previous.isPressed(button)

    fun justReleased(button: InputButton): Boolean =
        !current.isPressed(button) && previous.isPressed(button)

    /** Detect a stick crossing independently of any digital direction supplied by the host. */
    fun justTilted(direction: InputButton, threshold: Int): Boolean =
        current.stickBeyond(direction, threshold) && !previous.stickBeyond(direction, threshold)
}
