package com.myra.assistant.security

import kotlin.math.sqrt

/**
 * Isolates the most recent speech burst from a bounded PCM16 mono rolling buffer.
 * A segment with too little speech energy is rejected instead of reusing an older
 * voice sample. This is VAD-style trimming, not a liveness detector.
 */
internal object VoiceAudioSegmenter {
    private const val FRAME_BYTES = 640 // 20 ms at 16 kHz, mono, PCM16
    private const val SILENCE_GAP_FRAMES = 15 // 300 ms
    private const val PRE_ROLL_FRAMES = 5 // 100 ms
    private const val POST_ROLL_FRAMES = 5 // 100 ms
    private const val MIN_ACTIVE_FRAMES = 20 // 400 ms
    private const val RMS_THRESHOLD = 0.004

    fun latestSpeechSegment(pcm: ByteArray): ByteArray? {
        if (pcm.size < FRAME_BYTES * (MIN_ACTIVE_FRAMES + PRE_ROLL_FRAMES)) return null
        val frameCount = pcm.size / FRAME_BYTES
        val active = BooleanArray(frameCount)
        var activeCount = 0
        for (frame in 0 until frameCount) {
            val rms = frameRms(pcm, frame * FRAME_BYTES, FRAME_BYTES)
            active[frame] = rms >= RMS_THRESHOLD
            if (active[frame]) activeCount++
        }
        if (activeCount < MIN_ACTIVE_FRAMES) return null

        val lastActive = active.indexOfLast { it }
        if (lastActive < 0) return null

        var startSearch = lastActive
        var silenceRun = 0
        while (startSearch >= 0) {
            if (active[startSearch]) {
                silenceRun = 0
            } else {
                silenceRun++
                if (silenceRun >= SILENCE_GAP_FRAMES) break
            }
            startSearch--
        }
        val segmentStartFrame = (startSearch + silenceRun.coerceAtMost(SILENCE_GAP_FRAMES) - PRE_ROLL_FRAMES)
            .coerceAtLeast(0)
        val segmentEndFrame = (lastActive + 1 + POST_ROLL_FRAMES).coerceAtMost(frameCount)
        val segmentStart = segmentStartFrame * FRAME_BYTES
        val segmentEnd = minOf(segmentEndFrame * FRAME_BYTES, pcm.size - (pcm.size % 2))
        if (segmentEnd <= segmentStart) return null

        var segmentActiveFrames = 0
        for (frame in segmentStartFrame until minOf(lastActive + 1, frameCount)) {
            if (active[frame]) segmentActiveFrames++
        }
        if (segmentActiveFrames < MIN_ACTIVE_FRAMES) return null
        return pcm.copyOfRange(segmentStart, segmentEnd)
    }

    private fun frameRms(bytes: ByteArray, offset: Int, length: Int): Double {
        var energy = 0.0
        var count = 0
        var i = offset
        val end = minOf(offset + length, bytes.size)
        while (i + 1 < end) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xff)).toShort().toInt()
            energy += sample.toDouble() * sample.toDouble()
            count++
            i += 2
        }
        return if (count == 0) 0.0 else sqrt(energy / count) / 32768.0
    }
}
