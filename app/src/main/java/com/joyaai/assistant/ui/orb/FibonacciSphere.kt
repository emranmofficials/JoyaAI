package com.joyaai.assistant.ui.orb

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates 700 evenly distributed unit-sphere points via the golden angle
 * and projects rotated 3D coordinates onto 2D space.
 */
object FibonacciSphere {

    const val POINT_COUNT = 700

    data class Point3D(val x: Float, val y: Float, val z: Float, val index: Int)

    data class ProjectedPoint(
        val x: Float,
        val y: Float,
        val depth: Float,
        val perspective: Float
    )

    val unitPoints: List<Point3D> = buildList(POINT_COUNT) {
        val goldenAngle = PI * (3.0 - sqrt(5.0))
        for (i in 0 until POINT_COUNT) {
            val y = 1.0 - (i.toDouble() / (POINT_COUNT - 1)) * 2.0
            val radius = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            val theta = goldenAngle * i
            val x = cos(theta) * radius
            val z = sin(theta) * radius
            add(Point3D(x.toFloat(), y.toFloat(), z.toFloat(), i))
        }
    }

    fun project(
        point: Point3D,
        rotY: Float,
        rotX: Float,
        radialScale: Float
    ): ProjectedPoint {
        val out = FloatArray(4)
        projectInto(
            point = point,
            cosY = cos(rotY),
            sinY = sin(rotY),
            cosX = cos(rotX),
            sinX = sin(rotX),
            radialScale = radialScale,
            out = out
        )
        return ProjectedPoint(
            x = out[0],
            y = out[1],
            depth = out[2],
            perspective = out[3]
        )
    }

    /**
     * Zero-allocation projection using frame-cached sin/cos values for 700-dot Canvas rendering.
     * `out` holds [x, y, depth, perspective].
     */
    fun projectInto(
        point: Point3D,
        cosY: Float,
        sinY: Float,
        cosX: Float,
        sinX: Float,
        radialScale: Float,
        out: FloatArray
    ) {
        val px = point.x * radialScale
        val py = point.y * radialScale
        val pz = point.z * radialScale

        // Rotate around Y axis
        val x1 = px * cosY - pz * sinY
        val z1 = px * sinY + pz * cosY

        // Rotate around X axis
        val y2 = py * cosX - z1 * sinX
        val z2 = py * sinX + z1 * cosX

        val perspective = 2.8f / (2.8f - z2 * 0.6f)
        out[0] = x1 * perspective
        out[1] = y2 * perspective
        out[2] = z2
        out[3] = perspective
    }
}
