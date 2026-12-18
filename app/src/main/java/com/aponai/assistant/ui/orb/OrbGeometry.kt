package com.aponai.assistant.ui.orb

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Precomputed zero-allocation 3D meshes used by Neural Constellation & Crystal Cyber Prism Orbs.
 */
object OrbGeometry {

    const val CONSTELLATION_NODE_COUNT = 34

    data class Vec3(val x: Float, val y: Float, val z: Float)
    data class Edge(val a: Int, val b: Int)

    val constellationNodes: List<Vec3> = buildList(CONSTELLATION_NODE_COUNT) {
        val golden = PI * (3.0 - sqrt(5.0))
        for (i in 0 until CONSTELLATION_NODE_COUNT) {
            val y = 1.0 - (i.toDouble() / (CONSTELLATION_NODE_COUNT - 1)) * 2.0
            val r = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            val th = golden * i
            add(Vec3((cos(th) * r).toFloat(), y.toFloat(), (sin(th) * r).toFloat()))
        }
    }

    val constellationEdges: List<Edge> = buildList {
        for (i in constellationNodes.indices) {
            for (j in i + 1 until constellationNodes.size) {
                val dx = constellationNodes[i].x - constellationNodes[j].x
                val dy = constellationNodes[i].y - constellationNodes[j].y
                val dz = constellationNodes[i].z - constellationNodes[j].z
                if (dx * dx + dy * dy + dz * dz < 0.72f) {
                    add(Edge(i, j))
                }
            }
        }
    }

    val prismVertices: List<Vec3> = listOf(
        Vec3(0f, -1.15f, 0f),
        Vec3(0f, 1.15f, 0f),
        Vec3(0.95f, 0f, 0f),
        Vec3(-0.95f, 0f, 0f),
        Vec3(0f, 0f, 0.95f),
        Vec3(0f, 0f, -0.95f),
        Vec3(0.64f, -0.58f, 0.64f),
        Vec3(-0.64f, -0.58f, 0.64f),
        Vec3(0.64f, -0.58f, -0.64f),
        Vec3(-0.64f, -0.58f, -0.64f),
        Vec3(0.64f, 0.58f, 0.64f),
        Vec3(-0.64f, 0.58f, 0.64f),
        Vec3(0.64f, 0.58f, -0.64f),
        Vec3(-0.64f, 0.58f, -0.64f)
    )

    val prismEdges: List<Edge> = listOf(
        Edge(0, 6), Edge(0, 7), Edge(0, 8), Edge(0, 9),
        Edge(1, 10), Edge(1, 11), Edge(1, 12), Edge(1, 13),
        Edge(6, 2), Edge(6, 4), Edge(7, 3), Edge(7, 4),
        Edge(8, 2), Edge(8, 5), Edge(9, 3), Edge(9, 5),
        Edge(10, 2), Edge(10, 4), Edge(11, 3), Edge(11, 4),
        Edge(12, 2), Edge(12, 5), Edge(13, 3), Edge(13, 5),
        Edge(2, 4), Edge(4, 3), Edge(3, 5), Edge(5, 2)
    )

    fun projectIntoArrays(
        nodes: List<Vec3>,
        cx: Float,
        cy: Float,
        scale: Float,
        cosY: Float,
        sinY: Float,
        cosX: Float,
        sinX: Float,
        outX: FloatArray,
        outY: FloatArray,
        outZ: FloatArray
    ) {
        for (i in nodes.indices) {
            val v = nodes[i]
            val x1 = v.x * cosY - v.z * sinY
            val z1 = v.x * sinY + v.z * cosY
            val y2 = v.y * cosX - z1 * sinX
            val z2 = v.y * sinX + z1 * cosX
            val p = 2.85f / (2.85f - z2 * 0.55f)
            outX[i] = cx + x1 * scale * p
            outY[i] = cy + y2 * scale * p
            outZ[i] = z2
        }
    }
}
