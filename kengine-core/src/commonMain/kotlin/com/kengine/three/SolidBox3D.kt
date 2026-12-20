package com.kengine.three

/** Closed, axis-aligned bounds in world units. Y points up. Reuse for baking and visibility. */
class SolidBox3D(
    val minX: Int, val minY: Int, val minZ: Int,
    val maxX: Int, val maxY: Int, val maxZ: Int
) {
    init {
        require(minX < maxX && minY < maxY && minZ < maxZ)
    }

    /** Exact side contact leaves the character free to slide or fall past an edge. */
    fun overlaps(x: Int, z: Int, radius: Int): Boolean =
        x + radius > minX && x - radius < maxX && z + radius > minZ && z - radius < maxZ
}
