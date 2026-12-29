package com.kengine.render

/** Four-point star with a tapered vertical axis. Costs two triangles and one rectangle. */
fun RenderContext.drawStar(x: Int, y: Int, radius: Int, color: Int) {
    drawTriangle(x, y - radius, x - 2, y, x + 2, y, color)
    drawTriangle(x - 2, y, x + 2, y, x, y + radius, color)
    fillRect(x - radius, y, radius * 2 + 1, 1, color)
}

/** Thin cross with a vertical ray one pixel longer at each end. Costs two rectangles. */
fun RenderContext.drawSpark(x: Int, y: Int, radius: Int, color: Int) {
    fillRect(x - radius, y, radius * 2 + 1, 1, color)
    fillRect(x, y - radius - 1, 1, radius * 2 + 3, color)
}
