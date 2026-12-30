package mario64

/**
 * Allocation-free floor, wall and segment queries for a static triangle mesh.
 * This starts game-local while the API is proven, but contains no Mario or N64
 * assumptions and is intended to move into a reusable engine module. Asset
 * generation must validate that coordinate-difference cross-products fit Int.
 */
class StaticTriangleGrid3D(
    val vertices: IntArray,
    val triangles: IntArray,
    val cellOffsets: IntArray,
    val cellTriangleIndices: IntArray,
    private val metadata: IntArray
) {
    val minX: Int
        get() = metadata[METADATA_MIN_X]

    val minY: Int
        get() = metadata[METADATA_MIN_Y]

    val minZ: Int
        get() = metadata[METADATA_MIN_Z]

    val maxX: Int
        get() = metadata[METADATA_MAX_X]

    val maxY: Int
        get() = metadata[METADATA_MAX_Y]

    val maxZ: Int
        get() = metadata[METADATA_MAX_Z]

    val gridWidth: Int
        get() = metadata[METADATA_GRID_WIDTH]

    val gridDepth: Int
        get() = metadata[METADATA_GRID_DEPTH]

    val cellSize: Int
        get() = metadata[METADATA_CELL_SIZE]

    var lastCandidateCount: Int = 0
        private set

    var lastSupportTriangle: Int = NO_TRIANGLE
        private set

    var lastResolvedX: Int = 0
        private set

    var lastResolvedZ: Int = 0
        private set

    var lastWallTriangle: Int = NO_TRIANGLE
        private set

    var lastWallCandidateCount: Int = 0
        private set

    var lastWallCollisionCount: Int = 0
        private set

    val vertexCount: Int
        get() = vertices.size / VERTEX_STRIDE

    val triangleCount: Int
        get() = triangles.size / TRIANGLE_STRIDE

    /** Raw two-sided height query. Character support uses upward faces only. */
    fun groundHeightAt(x: Int, z: Int, maximumY: Int = Int.MAX_VALUE): Int =
        findSurface(x, z, maximumY, twoSided = true)

    private fun findSurface(
        x: Int, z: Int, maximumY: Int, ceilingAbove: Int = NO_GROUND, twoSided: Boolean = false
    ): Int {
        lastCandidateCount = 0
        lastSupportTriangle = NO_TRIANGLE
        if (x < minX || x > maxX || z < minZ || z > maxZ) return NO_GROUND

        var cellX = (x - minX) / cellSize
        var cellZ = (z - minZ) / cellSize
        if (cellX >= gridWidth) cellX = gridWidth - 1
        if (cellZ >= gridDepth) cellZ = gridDepth - 1
        val cellIndex = cellZ * gridWidth + cellX
        val referenceStart = cellOffsets[cellIndex]
        val referenceEnd = cellOffsets[cellIndex + 1]
        lastCandidateCount = referenceEnd - referenceStart
        val ceiling = ceilingAbove != NO_GROUND

        var bestHeight = NO_GROUND
        var referenceIndex = referenceStart
        while (referenceIndex < referenceEnd) {
            val triangleIndex = cellTriangleIndices[referenceIndex]
            val triangleBase = triangleIndex * TRIANGLE_STRIDE
            if ((triangles[triangleBase + TRIANGLE_FLAGS] and FLAG_FLOOR) != 0 &&
                (twoSided || (triangles[triangleBase + TRIANGLE_NORMAL_Y] < 0) == ceiling)
            ) {
                val aBase = triangles[triangleBase] * VERTEX_STRIDE
                val bBase = triangles[triangleBase + 1] * VERTEX_STRIDE
                val cBase = triangles[triangleBase + 2] * VERTEX_STRIDE
                val ax = vertices[aBase]
                val ay = vertices[aBase + 1]
                val az = vertices[aBase + 2]
                val bx = vertices[bBase]
                val by = vertices[bBase + 1]
                val bz = vertices[bBase + 2]
                val cx = vertices[cBase]
                val cy = vertices[cBase + 1]
                val cz = vertices[cBase + 2]

                var area = edge(ax, az, bx, bz, cx, cz)
                var weightA = edge(bx, bz, cx, cz, x, z)
                var weightB = edge(cx, cz, ax, az, x, z)
                var weightC = edge(ax, az, bx, bz, x, z)
                if (area < 0) {
                    area = -area
                    weightA = -weightA
                    weightB = -weightB
                    weightC = -weightC
                }

                if (area > 0 && weightA >= 0 && weightB >= 0 && weightC >= 0) {
                    val height = interpolateHeight(
                        area = area,
                        weightB = weightB,
                        weightC = weightC,
                        ay = ay,
                        by = by,
                        cy = cy
                    )
                    val nearer = if (ceiling) {
                        height > ceilingAbove && (bestHeight == NO_GROUND || height < bestHeight)
                    } else {
                        height > bestHeight
                    }
                    if (nearer && height <= maximumY) {
                        bestHeight = height
                        lastSupportTriangle = triangleIndex
                    }
                }
            }
            referenceIndex += 1
        }
        return bestHeight
    }

    // A slope can rise faster than the feet even during a jump. At a crease
    // the previous point may be on a steeper face. Accept that transition
    // only if the two faces share an edge and the step started above it.
    private fun crossedSlope(
        fromX: Int, fromY: Int, fromZ: Int, x: Int, height: Int, z: Int
    ): Boolean {
        val triangle = lastSupportTriangle
        val base = triangle * TRIANGLE_STRIDE
        val climb = triangles[base + TRIANGLE_NORMAL_X] * (fromX - x) +
            triangles[base + TRIANGLE_NORMAL_Z] * (fromZ - z)
        if (climb <= 0) return false
        if (climb >= (height - fromY - 1) * triangles[base + TRIANGLE_NORMAL_Y]) return true

        val start = findSurface(fromX, fromZ, fromY)
        if (start == NO_GROUND || start < height - MAX_SLOPE_RISE) return false
        val previous = lastSupportTriangle * TRIANGLE_STRIDE
        var shared = 0
        var i = base
        while (i < base + 3) {
            val vertex = triangles[i++]
            if (vertex == triangles[previous] || vertex == triangles[previous + 1] ||
                vertex == triangles[previous + 2]
            ) shared++
        }
        lastSupportTriangle = triangle
        return shared == 2
    }

    /** Clamp an ascending body to the underside of a deck or tunnel roof. */
    fun limitAscent(x: Int, y: Int, z: Int, nextY: Int, height: Int): Int {
        val ceiling = findSurface(x, z, nextY + height, ceilingAbove = y)
        return if (ceiling == NO_GROUND) nextY else maxOf(y, ceiling - height)
    }

    /** Floor crossed by the feet during this tick, or [NO_GROUND] while still airborne. */
    fun landingHeight(fromX: Int, fromY: Int, fromZ: Int, x: Int, nextY: Int, z: Int, radius: Int): Int {
        var height = findSurface(x, z, fromY + MAX_SLOPE_RISE)
        if (height > fromY && !crossedSlope(fromX, fromY, fromZ, x, height, z)) {
            height = findSurface(x, z, fromY)
        }
        if (height >= nextY) return height
        // A probe uphill of a nearby center hit would land the body in midair.
        if (nextY > fromY || height >= nextY - GROUND_SNAP_DISTANCE) return NO_GROUND
        val support = probeGround(x, z, fromY, radius, height)
        return if (support >= nextY) support else NO_GROUND
    }

    /**
     * Probe upward-facing surfaces when the center misses the current layer. A floor
     * far below a bridge must not mask support on the neighboring triangle.
     */
    fun groundHeightNear(
        x: Int,
        z: Int,
        maximumY: Int = Int.MAX_VALUE,
        probeDistance: Int = DEFAULT_GROUND_PROBE_DISTANCE,
        minimumSupportY: Int = NO_GROUND + 1
    ): Int {
        val centerHeight = findSurface(x, z, maximumY)
        if (centerHeight >= minimumSupportY || probeDistance <= 0) return centerHeight

        return probeGround(x, z, maximumY, probeDistance, centerHeight)
    }

    private fun probeGround(x: Int, z: Int, maximumY: Int, probeDistance: Int, centerHeight: Int): Int {
        var candidateTotal = lastCandidateCount
        var bestHeight = centerHeight
        var bestTriangle = lastSupportTriangle
        var probeIndex = 0
        while (probeIndex < 4) {
            val probeX = when (probeIndex) {
                0 -> x - probeDistance
                1 -> x + probeDistance
                else -> x
            }
            val probeZ = when (probeIndex) {
                2 -> z - probeDistance
                3 -> z + probeDistance
                else -> z
            }
            val height = findSurface(probeX, probeZ, maximumY)
            candidateTotal += lastCandidateCount
            if (height != NO_GROUND && (bestHeight == NO_GROUND || height > bestHeight)) {
                bestHeight = height
                bestTriangle = lastSupportTriangle
            }
            probeIndex += 1
        }

        lastCandidateCount = candidateTotal
        lastSupportTriangle = bestTriangle
        return bestHeight
    }

    // Closest contact for one iteration, in eighths of a world unit. A shared
    // triangle edge can appear in several cells. Never push once per reference.
    private var nearestSquared = 0
    private var nearestOnFace = false
    private var nearestX = 0
    private var nearestZ = 0

    /**
     * Resolve a horizontal circle against finite wall segments. The optional
     * upper sample catches walls starting above the waist, e.g. bridge sides.
     * Pass the previous sample position to preserve the approach side at a lip.
     * Read [lastResolvedX] and [lastResolvedZ] before the next query.
     */
    fun resolveWalls(
        x: Int,
        sampleY: Int,
        z: Int,
        radius: Int,
        maximumIterations: Int = DEFAULT_WALL_ITERATIONS,
        upperY: Int = sampleY,
        fromX: Int = x,
        fromY: Int = sampleY,
        fromZ: Int = z
    ): Boolean {
        lastResolvedX = x
        lastResolvedZ = z
        lastWallTriangle = NO_TRIANGLE
        lastWallCandidateCount = 0
        lastWallCollisionCount = 0
        if (radius <= 0 || maximumIterations <= 0) return false
        if (x + radius < minX || x - radius > maxX || z + radius < minZ || z - radius > maxZ) {
            return false
        }

        val reach = radius * CONTACT_SCALE
        while (lastWallCollisionCount < maximumIterations) {
            val left = gridCoordinate(lastResolvedX - radius, minX, gridWidth)
            val right = gridCoordinate(lastResolvedX + radius, minX, gridWidth)
            val front = gridCoordinate(lastResolvedZ - radius, minZ, gridDepth)
            val back = gridCoordinate(lastResolvedZ + radius, minZ, gridDepth)
            nearestSquared = reach * reach
            var row = front
            while (row <= back) {
                var ref = cellOffsets[row * gridWidth + left]
                val end = cellOffsets[row * gridWidth + right + 1]
                lastWallCandidateCount += end - ref
                while (ref < end) {
                    val index = cellTriangleIndices[ref++]
                    val base = index * TRIANGLE_STRIDE
                    if ((triangles[base + TRIANGLE_FLAGS] and FLAG_FLOOR) == 0) {
                        considerWall(base, sampleY, upperY, radius)
                    }
                }
                row++
            }
            if (nearestSquared == reach * reach) break
            lastWallCollisionCount++
            val distance = integerRoot(nearestSquared, reach)
            // The feet can descend past a lip before the next horizontal
            // step. Keep the approach side for a face crossing. An endpoint
            // still pushes radially, even when we round the end of a wall.
            var crossed = false
            var side = 1
            if (lastWallCollisionCount == 1 && (nearestOnFace || distance == 0)) {
                val base = lastWallTriangle * TRIANGLE_STRIDE
                val nx = triangles[base + TRIANGLE_NORMAL_X]
                val ny = triangles[base + TRIANGLE_NORMAL_Y]
                val nz = triangles[base + TRIANGLE_NORMAL_Z]
                val offset = nx * nearestX + nz * nearestZ
                val before = offset + CONTACT_SCALE * (
                    nx * (fromX - x) + ny * (fromY - sampleY) + nz * (fromZ - z))
                // A slice can truncate one eighth of a unit at a shared edge.
                if (before < -NORMAL_SCALE) side = -1
                crossed = (offset < 0) != (side < 0)
            }
            if (distance == 0) {
                val base = lastWallTriangle * TRIANGLE_STRIDE
                lastResolvedX += roundedDivide(triangles[base + TRIANGLE_NORMAL_X] * radius * side, NORMAL_SCALE)
                lastResolvedZ += roundedDivide(triangles[base + TRIANGLE_NORMAL_Z] * radius * side, NORMAL_SCALE)
            } else {
                val push = if (crossed) -(reach + distance) else reach - distance
                val divisor = distance * CONTACT_SCALE
                var dx = roundedDivide(nearestX * push, divisor)
                var dz = roundedDivide(nearestZ * push, divisor)
                if (dx == 0 && dz == 0) {
                    if (absInt(nearestX) >= absInt(nearestZ)) dx = nearestX.compareTo(0)
                    else dz = nearestZ.compareTo(0)
                }
                lastResolvedX += dx
                lastResolvedZ += dz
            }
        }
        return lastWallCollisionCount > 0
    }

    private fun integerRoot(square: Int, upper: Int): Int {
        var low = 0
        var high = upper
        while (high - low > 1) {
            val mid = (low + high) / 2
            if (mid * mid <= square) low = mid else high = mid
        }
        return low
    }

    private fun considerWall(base: Int, sampleY: Int, upperY: Int, radius: Int) {
        var a = triangles[base] * VERTEX_STRIDE
        var b = triangles[base + 1] * VERTEX_STRIDE
        var c = triangles[base + 2] * VERTEX_STRIDE
        // Sort by height so the cut always crosses AC and either AB or BC.
        if (vertices[a + 1] > vertices[b + 1]) {
            val tmp = a
            a = b
            b = tmp
        }
        if (vertices[b + 1] > vertices[c + 1]) {
            val tmp = b
            b = c
            c = tmp
        }
        if (vertices[a + 1] > vertices[b + 1]) {
            val tmp = a
            a = b
            b = tmp
        }
        val y = maxOf(sampleY, vertices[a + 1])
        if (y > upperY || y > vertices[c + 1]) return
        val nx = triangles[base + TRIANGLE_NORMAL_X]
        val nz = triangles[base + TRIANGLE_NORMAL_Z]
        val plane = nx * lastResolvedX + triangles[base + TRIANGLE_NORMAL_Y] * y +
            nz * lastResolvedZ + triangles[base + TRIANGLE_ORIGIN_OFFSET]
        // Leave room for Q10 normal quantization over long edges.
        if (absInt(plane) > (radius + 10) * NORMAL_SCALE) return

        val other = if (y < vertices[b + 1]) a else c
        val ax = lastResolvedX * CONTACT_SCALE - slice(a, c, y, 0)
        val az = lastResolvedZ * CONTACT_SCALE - slice(a, c, y, 2)
        val bx = lastResolvedX * CONTACT_SCALE - slice(b, other, y, 0)
        val bz = lastResolvedZ * CONTACT_SCALE - slice(b, other, y, 2)
        // Project onto the wall tangent. Outside the segment the nearest
        // endpoint gives a round corner, including at a post's pointed tip.
        val alongA = ax * nz - az * nx
        val alongB = bx * nz - bz * nx
        val dx: Int
        val dz: Int
        val onFace = (alongA < 0) != (alongB < 0)
        if (onFace) {
            val lengthSquared = (nx * nx + nz * nz) / NORMAL_SCALE
            if (lengthSquared == 0) return
            val dot = roundedDivide(ax * nx + az * nz, NORMAL_SCALE)
            dx = roundedDivide(nx * dot, lengthSquared)
            dz = roundedDivide(nz * dot, lengthSquared)
        } else if (absInt(alongA) < absInt(alongB)) {
            dx = ax
            dz = az
        } else {
            dx = bx
            dz = bz
        }
        val reach = radius * CONTACT_SCALE
        if (absInt(dx) >= reach || absInt(dz) >= reach) return
        val squared = dx * dx + dz * dz
        if (squared < nearestSquared) {
            nearestOnFace = onFace
            nearestSquared = squared
            nearestX = dx
            nearestZ = dz
            lastWallTriangle = base / TRIANGLE_STRIDE
        }
    }

    private fun slice(a: Int, b: Int, y: Int, axis: Int): Int {
        val start = vertices[a + axis] * CONTACT_SCALE
        val offset = y - vertices[a + 1]
        if (offset == 0) return start
        val height = vertices[b + 1] - vertices[a + 1]
        return start + (vertices[b + axis] - vertices[a + axis]) * CONTACT_SCALE * offset / height
    }

    /**
     * First two-sided surface along a segment, as a fraction of [NORMAL_SCALE].
     * Each displacement component and the clearance are limited to 1024 units.
     * A clear segment returns NORMAL_SCALE. Expand the plane and projected edges by
     * [padding] for a conservative camera clearance, including floors and ceilings.
     * Like wall resolution this leaves the support query untouched.
     */
    fun clearFraction(
        x: Int, y: Int, z: Int, dx: Int, dy: Int, dz: Int, padding: Int
    ): Int {
        require(padding in 0..1024 && dx in -1024..1024 && dy in -1024..1024 && dz in -1024..1024)
        val left = gridCoordinate(minOf(x, x + dx) - padding, minX, gridWidth)
        val right = gridCoordinate(maxOf(x, x + dx) + padding, minX, gridWidth)
        val front = gridCoordinate(minOf(z, z + dz) - padding, minZ, gridDepth)
        val back = gridCoordinate(maxOf(z, z + dz) + padding, minZ, gridDepth)
        var best = NORMAL_SCALE
        var row = front
        while (row <= back) {
            var ref = cellOffsets[row * gridWidth + left]
            val end = cellOffsets[row * gridWidth + right + 1]
            while (ref < end) {
                val base = cellTriangleIndices[ref++] * TRIANGLE_STRIDE
                val nx = triangles[base + TRIANGLE_NORMAL_X]
                val ny = triangles[base + TRIANGLE_NORMAL_Y]
                val nz = triangles[base + TRIANGLE_NORMAL_Z]
                val start = nx * x + ny * y + nz * z + triangles[base + TRIANGLE_ORIGIN_OFFSET]
                val change = nx * dx + ny * dy + nz * dz
                if (change == 0 || (start < 0) == (change < 0)) continue
                val gap = absInt(start) - padding * NORMAL_SCALE
                val travel = absInt(change)
                if (gap >= travel) continue
                // Only multiply after rejecting distant planes. The camera arm
                // is under 1024 units, so both Q10 factors fit in a signed Int.
                var t = maxOf(0, gap) * NORMAL_SCALE / travel
                if (t >= best) continue
                // At grazing angles the padded plane can start at the target
                // even though the finite triangle is far along the arm. Clip
                // to its bounds before projecting away the dominant axis.
                if (padding > 0) {
                    t = maxOf(t, boundsEntry(base, 0, x, dx, padding))
                    if (t >= best) continue
                    t = maxOf(t, boundsEntry(base, 1, y, dy, padding))
                    if (t >= best) continue
                    t = maxOf(t, boundsEntry(base, 2, z, dz, padding))
                    if (t >= best || t * travel / NORMAL_SCALE > absInt(start) + padding * NORMAL_SCALE) continue
                }
                if (containsHit(base, x + dx * t / NORMAL_SCALE, y + dy * t / NORMAL_SCALE,
                        z + dz * t / NORMAL_SCALE, padding)
                ) {
                    best = t
                } else if (padding > 0 && absInt(start) <= travel && t * travel < absInt(start) * NORMAL_SCALE) {
                    // A grazing ray may enter the triangle after it enters the
                    // padded plane. Check the actual crossing before discarding.
                    val crossing = absInt(start) * NORMAL_SCALE / travel
                    if (containsHit(base, x + dx * crossing / NORMAL_SCALE, y + dy * crossing / NORMAL_SCALE,
                            z + dz * crossing / NORMAL_SCALE, padding)
                    ) best = t
                }
            }
            row++
        }
        return best
    }

    private fun boundsEntry(base: Int, axis: Int, start: Int, delta: Int, padding: Int): Int {
        val a = vertices[triangles[base] * VERTEX_STRIDE + axis]
        val b = vertices[triangles[base + 1] * VERTEX_STRIDE + axis]
        val c = vertices[triangles[base + 2] * VERTEX_STRIDE + axis]
        val low = minOf(a, b, c) - padding
        val high = maxOf(a, b, c) + padding
        return when {
            start < low -> if (delta > 0) (low - start) * NORMAL_SCALE / delta else NORMAL_SCALE
            start > high -> if (delta < 0) (high - start) * NORMAL_SCALE / delta else NORMAL_SCALE
            else -> 0
        }
    }

    private fun containsHit(base: Int, x: Int, y: Int, z: Int, padding: Int): Boolean {
        val nx = triangles[base + TRIANGLE_NORMAL_X]
        val ny = triangles[base + TRIANGLE_NORMAL_Y]
        val nz = triangles[base + TRIANGLE_NORMAL_Z]
        val ax = absInt(nx)
        val ay = absInt(ny)
        val az = absInt(nz)
        return when {
            ay >= ax && ay >= az -> boundsEntry(base, 1, y, 0, padding + 2) == 0 &&
                projectedHit(base, 2, 0, z, x, padding)
            ax >= az -> boundsEntry(base, 0, x, 0, padding + 2) == 0 &&
                projectedHit(base, 1, 2, y, z, padding)
            else -> boundsEntry(base, 2, z, 0, padding + 2) == 0 &&
                projectedHit(base, 0, 1, x, y, padding)
        }
    }

    private fun projectedHit(base: Int, u: Int, v: Int, x: Int, y: Int, padding: Int): Boolean {
        val first = triangles[base] * VERTEX_STRIDE
        val second = triangles[base + 1] * VERTEX_STRIDE
        var a = triangles[base + 2] * VERTEX_STRIDE
        val normal = edge(vertices[first + u], vertices[first + v], vertices[second + u], vertices[second + v],
            vertices[a + u], vertices[a + v])
        var i = base
        var left = vertices[a + u]
        var right = left
        var bottom = vertices[a + v]
        var top = bottom
        // Expanded half planes alone can extend far past a sharp corner.
        val margin = padding + 2
        while (i < base + 3) {
            val b = triangles[i++] * VERTEX_STRIDE
            val bx = vertices[b + u]
            val by = vertices[b + v]
            val dx = bx - vertices[a + u]
            val dy = by - vertices[a + v]
            val side = dx * (y - by) - dy * (x - bx)
            if ((if (normal < 0) side else -side) > margin * (absInt(dx) + absInt(dy))) return false
            left = minOf(left, bx)
            right = maxOf(right, bx)
            bottom = minOf(bottom, by)
            top = maxOf(top, by)
            a = b
        }
        return x >= left - margin && x <= right + margin && y >= bottom - margin && y <= top + margin
    }

    private fun gridCoordinate(value: Int, minimum: Int, size: Int): Int {
        val coordinate = (value - minimum) / cellSize
        return when {
            coordinate < 0 -> 0
            coordinate >= size -> size - 1
            else -> coordinate
        }
    }

    private fun edge(
        ax: Int,
        az: Int,
        bx: Int,
        bz: Int,
        px: Int,
        pz: Int
    ): Int {
        return (bx - ax) * (pz - az) - (bz - az) * (px - ax)
    }

    /**
     * Interpolates relative to A so the large absolute Y component never
     * enters the numerator. The weights and denominator are scaled together
     * only when needed to keep both products inside signed 32-bit range.
     * World coordinates are limited to the generated mesh bounds, so the
     * edge products themselves are also safe signed Int values.
     */
    private fun interpolateHeight(
        area: Int,
        weightB: Int,
        weightC: Int,
        ay: Int,
        by: Int,
        cy: Int
    ): Int {
        val deltaB = by - ay
        val deltaC = cy - ay
        val maximumDelta = maxOf(absInt(deltaB), absInt(deltaC))
        if (maximumDelta == 0) return ay

        val safeAreaLimit = Int.MAX_VALUE / maximumDelta / 2
        var scaledArea = area
        var scaledWeightB = weightB
        var scaledWeightC = weightC
        while (scaledArea > safeAreaLimit) {
            scaledArea = (scaledArea + 1) / 2
            scaledWeightB = (scaledWeightB + 1) / 2
            scaledWeightC = (scaledWeightC + 1) / 2
        }

        val heightNumerator = scaledWeightB * deltaB + scaledWeightC * deltaC
        return ay + roundedDivide(heightNumerator, scaledArea)
    }

    private fun absInt(value: Int): Int = if (value < 0) -value else value

    private fun roundedDivide(numerator: Int, denominator: Int): Int {
        return if (numerator >= 0) {
            (numerator + denominator / 2) / denominator
        } else {
            (numerator - denominator / 2) / denominator
        }
    }

    companion object {
        const val METADATA_FIELD_COUNT = 9
        const val METADATA_MIN_X = 0
        const val METADATA_MIN_Y = 1
        const val METADATA_MIN_Z = 2
        const val METADATA_MAX_X = 3
        const val METADATA_MAX_Y = 4
        const val METADATA_MAX_Z = 5
        const val METADATA_GRID_WIDTH = 6
        const val METADATA_GRID_DEPTH = 7
        const val METADATA_CELL_SIZE = 8
        const val VERTEX_STRIDE = 3
        const val TRIANGLE_STRIDE = 8
        const val TRIANGLE_FLAGS = 3
        const val TRIANGLE_NORMAL_X = 4
        const val TRIANGLE_NORMAL_Y = 5
        const val TRIANGLE_NORMAL_Z = 6
        const val TRIANGLE_ORIGIN_OFFSET = 7
        const val FLAG_FLOOR = 1
        const val NO_GROUND = Int.MIN_VALUE
        const val NO_TRIANGLE = -1
        const val NORMAL_SCALE = 1024
        private const val DEFAULT_GROUND_PROBE_DISTANCE = 8
        private const val MAX_SLOPE_RISE = 64
        internal const val GROUND_SNAP_DISTANCE = 40
        private const val CONTACT_SCALE = 8
        private const val DEFAULT_WALL_ITERATIONS = 4
    }
}
