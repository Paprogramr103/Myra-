package com.myra.assistant.security
import kotlin.math.sqrt
internal object VoiceEmbeddingMath {
    fun normalize(vector: FloatArray): FloatArray? {
        if (vector.size !in 16..1024 || vector.any { !it.isFinite() }) return null
        var squared = 0.0
        vector.forEach { squared += it.toDouble() * it.toDouble() }
        if (!squared.isFinite() || squared <= 1e-12) return null
        val norm = sqrt(squared)
        return FloatArray(vector.size) { (vector[it].toDouble() / norm).toFloat() }
    }
    fun cosine(left: FloatArray, right: FloatArray): Float? {
        if (left.size != right.size || left.size !in 16..1024) return null
        if (left.any { !it.isFinite() } || right.any { !it.isFinite() }) return null
        var dot = 0.0; var a2 = 0.0; var b2 = 0.0
        for (i in left.indices) {
            val a = left[i].toDouble(); val b = right[i].toDouble()
            dot += a * b; a2 += a * a; b2 += b * b
        }
        if (a2 <= 1e-12 || b2 <= 1e-12) return null
        val score = dot / sqrt(a2 * b2)
        return if (score.isFinite()) score.coerceIn(-1.0, 1.0).toFloat() else null
    }
    fun centroid(vectors: List<FloatArray>): FloatArray? {
        if (vectors.size < 3) return null
        val normalized = vectors.map { normalize(it) ?: return null }
        val dimension = normalized.first().size
        if (normalized.any { it.size != dimension }) return null
        val mean = FloatArray(dimension)
        normalized.forEach { v -> for (i in mean.indices) mean[i] += v[i] / normalized.size }
        return normalize(mean)
    }
    fun minimumCentroidSimilarity(vectors: List<FloatArray>, center: FloatArray): Float? {
        if (vectors.size < 3) return null
        return vectors.map { cosine(it, center) ?: return null }.minOrNull()
    }
}
