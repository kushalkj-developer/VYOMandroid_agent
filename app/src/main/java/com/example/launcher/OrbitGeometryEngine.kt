package com.example.launcher

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class OrbitPoint(
    val x: Float,
    val y: Float,
)

data class OrbitMetrics(
    val centerX: Float,
    val centerY: Float,
    val radiusX: Float,
    val radiusY: Float,
    val iconSizePx: Float,
    val angleStepDegrees: Float,
)

data class OrbitPerimeterContour(
    val points: List<OrbitPoint>,
    val cumulativeLengths: FloatArray,
    val totalLength: Float,
)

/**
 * Pure geometry & arc-length perimeter engine for the VYOM Orbital Gravity Home loop.
 * - Uses cos/sin for Circle positions and arc-length equal-spacing along Ellipse, Rounded Square,
 *   Diamond, and Hexagon perimeters.
 * - Auto-scales radius between the center orb clearance and safe top/bottom/side margins.
 */
object OrbitGeometryEngine {

    private const val SAMPLE_SEGMENTS = 256

    fun computeMetrics(
        canvasWidth: Float,
        canvasHeight: Float,
        orbDiameterPx: Float,
        baseIconSizePx: Float,
        marginPx: Float,
        appCount: Int,
        shape: OrbitLoopShape,
    ): OrbitMetrics {
        val safeW = canvasWidth.coerceAtLeast(120f)
        val safeH = canvasHeight.coerceAtLeast(120f)
        val count = appCount.coerceIn(1, MAX_ORBIT_APPS)

        // Subtle icon scaling at dense counts (12..15) so icons never crowd each other
        val densityFactor = when {
            count >= 13 -> 0.80f
            count >= 10 -> 0.88f
            else -> 1.0f
        }
        val iconSize = (baseIconSizePx * densityFactor).coerceAtLeast(baseIconSizePx * 0.72f)
        val iconRadius = iconSize * 0.5f

        val centerX = safeW * 0.5f
        val centerY = safeH * 0.5f

        val maxRx = (safeW * 0.5f - iconRadius - marginPx).coerceAtLeast(orbDiameterPx * 0.55f)
        val maxRy = (safeH * 0.5f - iconRadius - marginPx).coerceAtLeast(orbDiameterPx * 0.55f)
        val minCircleR = (orbDiameterPx * 0.5f + iconRadius + marginPx * 1.15f)
            .coerceAtMost(min(maxRx, maxRy))

        val maxCircleR = min(maxRx, maxRy).coerceAtLeast(minCircleR)

        // Minimum radius required so adjacent icons on the circumference maintain clean breathing space
        val minCircumference = count * (iconSize * 1.26f)
        val chordNeededR = (minCircumference / (2f * PI.toFloat()))
        val countProgress = ((count - 1).coerceAtLeast(0) / (MAX_ORBIT_APPS - 1).toFloat()).coerceIn(0f, 1f)
        val targetCircleR = (minCircleR + (maxCircleR - minCircleR) * (0.20f + 0.80f * countProgress))
            .coerceAtLeast(chordNeededR)
            .coerceIn(minCircleR, maxCircleR)

        val (rx, ry) = when (shape) {
            OrbitLoopShape.CIRCLE -> targetCircleR to targetCircleR
            OrbitLoopShape.ELLIPSE -> {
                val eRx = (targetCircleR * 1.18f).coerceIn(minCircleR, maxRx)
                val eRy = (targetCircleR * 0.84f).coerceIn(minCircleR * 0.94f, maxRy)
                eRx to eRy
            }
            OrbitLoopShape.ROUNDED_SQUARE -> {
                val sR = (targetCircleR * 0.98f).coerceIn(minCircleR, min(maxRx, maxRy))
                sR to sR
            }
            OrbitLoopShape.DIAMOND -> {
                val dRx = (targetCircleR * 1.08f).coerceIn(minCircleR, maxRx)
                val dRy = (targetCircleR * 1.06f).coerceIn(minCircleR, maxRy)
                dRx to dRy
            }
            OrbitLoopShape.HEXAGON -> {
                val hRx = (targetCircleR * 1.05f).coerceIn(minCircleR, maxRx)
                val hRy = (targetCircleR * 1.02f).coerceIn(minCircleR, maxRy)
                hRx to hRy
            }
        }

        return OrbitMetrics(
            centerX = centerX,
            centerY = centerY,
            radiusX = rx,
            radiusY = ry,
            iconSizePx = iconSize,
            angleStepDegrees = 360f / count.toFloat(),
        )
    }

    fun buildContour(
        centerX: Float,
        centerY: Float,
        radiusX: Float,
        radiusY: Float,
        shape: OrbitLoopShape,
    ): OrbitPerimeterContour {
        val rawPoints = when (shape) {
            OrbitLoopShape.CIRCLE -> List(SAMPLE_SEGMENTS) { i ->
                val theta = (i.toFloat() / SAMPLE_SEGMENTS.toFloat()) * (2f * PI.toFloat()) - (PI.toFloat() * 0.5f)
                OrbitPoint(
                    x = centerX + radiusX * cos(theta),
                    y = centerY + radiusX * sin(theta),
                )
            }
            OrbitLoopShape.ELLIPSE -> List(SAMPLE_SEGMENTS) { i ->
                val theta = (i.toFloat() / SAMPLE_SEGMENTS.toFloat()) * (2f * PI.toFloat()) - (PI.toFloat() * 0.5f)
                OrbitPoint(
                    x = centerX + radiusX * cos(theta),
                    y = centerY + radiusY * sin(theta),
                )
            }
            OrbitLoopShape.ROUNDED_SQUARE -> sampleRoundedPolygon(
                vertices = listOf(
                    OrbitPoint(centerX, centerY - radiusY),
                    OrbitPoint(centerX + radiusX, centerY - radiusY),
                    OrbitPoint(centerX + radiusX, centerY + radiusY),
                    OrbitPoint(centerX - radiusX, centerY + radiusY),
                    OrbitPoint(centerX - radiusX, centerY - radiusY),
                ).let {
                    listOf(
                        OrbitPoint(centerX - radiusX, centerY - radiusY),
                        OrbitPoint(centerX + radiusX, centerY - radiusY),
                        OrbitPoint(centerX + radiusX, centerY + radiusY),
                        OrbitPoint(centerX - radiusX, centerY + radiusY),
                    )
                },
                cornerFactor = 0.28f,
                startAtTopMid = true,
                centerX = centerX,
                centerY = centerY,
            )
            OrbitLoopShape.DIAMOND -> sampleRoundedPolygon(
                vertices = listOf(
                    OrbitPoint(centerX, centerY - radiusY),
                    OrbitPoint(centerX + radiusX, centerY),
                    OrbitPoint(centerX, centerY + radiusY),
                    OrbitPoint(centerX - radiusX, centerY),
                ),
                cornerFactor = 0.16f,
                startAtTopMid = false,
                centerX = centerX,
                centerY = centerY,
            )
            OrbitLoopShape.HEXAGON -> {
                val verts = List(6) { idx ->
                    val angle = (idx * 60.0 - 90.0) * PI / 180.0
                    OrbitPoint(
                        x = centerX + (radiusX * cos(angle)).toFloat(),
                        y = centerY + (radiusY * sin(angle)).toFloat(),
                    )
                }
                sampleRoundedPolygon(
                    vertices = verts,
                    cornerFactor = 0.14f,
                    startAtTopMid = false,
                    centerX = centerX,
                    centerY = centerY,
                )
            }
        }

        val cum = FloatArray(rawPoints.size + 1)
        var acc = 0f
        for (i in rawPoints.indices) {
            val a = rawPoints[i]
            val b = rawPoints[(i + 1) % rawPoints.size]
            acc += hypot(b.x - a.x, b.y - a.y)
            cum[i + 1] = acc
        }
        return OrbitPerimeterContour(
            points = rawPoints,
            cumulativeLengths = cum,
            totalLength = acc.coerceAtLeast(1f),
        )
    }

    fun pointAt(
        metrics: OrbitMetrics,
        shape: OrbitLoopShape,
        contour: OrbitPerimeterContour,
        fraction: Float,
    ): OrbitPoint {
        val f = ((fraction % 1f) + 1f) % 1f
        if (shape == OrbitLoopShape.CIRCLE) {
            val angle = f * (2f * PI.toFloat()) - (PI.toFloat() * 0.5f)
            return OrbitPoint(
                x = metrics.centerX + metrics.radiusX * cos(angle),
                y = metrics.centerY + metrics.radiusX * sin(angle),
            )
        }
        val targetDist = f * contour.totalLength
        val cum = contour.cumulativeLengths
        val pts = contour.points
        if (pts.isEmpty()) return OrbitPoint(metrics.centerX, metrics.centerY)

        var lo = 0
        var hi = pts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (cum[mid] <= targetDist) lo = mid else hi = mid - 1
        }
        val segLen = (cum[lo + 1] - cum[lo]).coerceAtLeast(1e-4f)
        val localT = ((targetDist - cum[lo]) / segLen).coerceIn(0f, 1f)
        val a = pts[lo]
        val b = pts[(lo + 1) % pts.size]
        return OrbitPoint(
            x = a.x + (b.x - a.x) * localT,
            y = a.y + (b.y - a.y) * localT,
        )
    }

    /**
     * Converts a drag pointer position around the center orb into an index [0..count-1]
     * accounting for the live [rotationFraction] offset so dragging snaps intuitively to slots.
     */
    fun nearestSlotForPointer(
        pointerX: Float,
        pointerY: Float,
        centerX: Float,
        centerY: Float,
        rotationFraction: Float,
        appCount: Int,
    ): Int {
        if (appCount <= 1) return 0
        val rawRad = atan2((pointerY - centerY).toDouble(), (pointerX - centerX).toDouble())
        // Convert from +X=0 to top(-90°)=0 clockwise in [0, 1)
        val topClockwise = (((rawRad + PI / 2.0) / (2.0 * PI)) % 1.0 + 1.0) % 1.0
        val relative = ((topClockwise - rotationFraction) % 1.0 + 1.0) % 1.0
        return kotlin.math.round(relative * appCount).toInt() % appCount
    }

    private fun sampleRoundedPolygon(
        vertices: List<OrbitPoint>,
        cornerFactor: Float,
        startAtTopMid: Boolean,
        centerX: Float,
        centerY: Float,
    ): List<OrbitPoint> {
        val n = vertices.size
        val pieces = ArrayList<OrbitPoint>(SAMPLE_SEGMENTS)
        val stepsPerEdge = (SAMPLE_SEGMENTS / n).coerceAtLeast(16)

        // Build corner-beveled quadratic bezier segments
        for (i in 0 until n) {
            val prev = vertices[(i - 1 + n) % n]
            val curr = vertices[i]
            val next = vertices[(i + 1) % n]

            val entry = OrbitPoint(
                x = curr.x + (prev.x - curr.x) * cornerFactor,
                y = curr.y + (prev.y - curr.y) * cornerFactor,
            )
            val exit = OrbitPoint(
                x = curr.x + (next.x - curr.x) * cornerFactor,
                y = curr.y + (next.y - curr.y) * cornerFactor,
            )
            val nextPrev = curr
            val nextEntry = OrbitPoint(
                x = next.x + (nextPrev.x - next.x) * cornerFactor,
                y = next.y + (nextPrev.y - next.y) * cornerFactor,
            )

            // Corner arc (quadratic bezier from entry -> curr -> exit)
            val arcSteps = (stepsPerEdge / 2).coerceAtLeast(6)
            for (s in 0 until arcSteps) {
                val t = s.toFloat() / arcSteps.toFloat()
                val mt = 1f - t
                pieces.add(
                    OrbitPoint(
                        x = mt * mt * entry.x + 2f * mt * t * curr.x + t * t * exit.x,
                        y = mt * mt * entry.y + 2f * mt * t * curr.y + t * t * exit.y,
                    ),
                )
            }
            // Straight edge from exit -> nextEntry
            val edgeSteps = (stepsPerEdge - arcSteps).coerceAtLeast(6)
            for (s in 0 until edgeSteps) {
                val t = s.toFloat() / edgeSteps.toFloat()
                pieces.add(
                    OrbitPoint(
                        x = exit.x + (nextEntry.x - exit.x) * t,
                        y = exit.y + (nextEntry.y - exit.y) * t,
                    ),
                )
            }
        }

        if (!startAtTopMid || pieces.isEmpty()) return pieces
        // Rotate list so index 0 is closest to 12 o'clock (top center)
        val topIdx = pieces.indices.minByOrNull { idx ->
            val p = pieces[idx]
            val dx = p.x - centerX
            val dy = p.y - centerY
            if (dy < 0f) kotlin.math.abs(dx) else Float.MAX_VALUE
        } ?: 0
        return pieces.drop(topIdx) + pieces.take(topIdx)
    }
}
