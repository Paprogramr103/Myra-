package com.myra.assistant
import com.myra.assistant.security.VoiceEmbeddingMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
class VoiceEmbeddingMathTest {
    @Test fun identicalVectorsHaveCosineOne() {
        val v = FloatArray(192) { if (it % 2 == 0) 1f else -1f }
        assertEquals(1f, VoiceEmbeddingMath.cosine(v, v)!!, 0.0001f)
    }
    @Test fun oppositeVectorsHaveCosineMinusOne() {
        val v = FloatArray(192) { 1f }
        assertEquals(-1f, VoiceEmbeddingMath.cosine(v, FloatArray(192) { -1f })!!, 0.0001f)
    }
    @Test fun invalidVectorsAreRejected() {
        assertNull(VoiceEmbeddingMath.cosine(FloatArray(10), FloatArray(10)))
        assertNull(VoiceEmbeddingMath.normalize(FloatArray(192) { Float.NaN }))
        assertNull(VoiceEmbeddingMath.normalize(FloatArray(192)))
    }
    @Test fun centroidRequiresThreeSamplesAndNormalizes() {
        val samples = List(3) { FloatArray(192) { if (it == 0) 1f else 0.01f } }
        val center = VoiceEmbeddingMath.centroid(samples)
        assertNotNull(center)
        assertEquals(1f, VoiceEmbeddingMath.minimumCentroidSimilarity(samples, center!!)!!, 0.0001f)
    }
    @Test fun centroidRejectsDifferentDimensions() {
        assertNull(VoiceEmbeddingMath.centroid(listOf(FloatArray(192) { 1f }, FloatArray(192) { 1f }, FloatArray(128) { 1f })))
    }
}
