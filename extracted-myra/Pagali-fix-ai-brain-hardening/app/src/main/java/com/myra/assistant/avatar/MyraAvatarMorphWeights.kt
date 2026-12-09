package com.myra.assistant.avatar

/**
 * Converts the controller's expressive frame into the exact 34-target order
 * exported by the bundled MYRA GLB (mesh.extras.targetNames).
 */
internal object MyraAvatarMorphWeights {
    const val TARGET_COUNT = 34

    fun from(frame: MyraAvatarFrame): FloatArray = FloatArray(TARGET_COUNT).apply {
        this[0] = frame.blink
        this[1] = frame.blink
        this[2] = if (frame.browInnerUp > 0f) 0.12f else 0f
        this[3] = if (frame.browInnerUp > 0f) 0.12f else 0f
        this[4] = frame.cheekSquintLeft
        this[5] = frame.cheekSquintRight
        this[8] = frame.browInnerUp
        this[11] = frame.jawOpen
        this[12] = frame.smile
        this[14] = maxOf(frame.mouthFunnel, frame.mouthPucker)
        this[15] = frame.mouthClose
        this[19] = maxOf(frame.mouthUpperUpLeft, frame.mouthUpperUpRight)
        this[20] = frame.mouthClose
        this[21] = frame.mouthUpperUpLeft * 0.7f
        this[22] = frame.mouthUpperUpRight * 0.5f
        this[23] = frame.jawOpen * 0.35f
        this[24] = frame.jawOpen * 0.45f
        this[25] = frame.mouthSmileLeft * 0.25f
        this[26] = frame.mouthSmileRight * 0.25f
        this[27] = frame.jawOpen * 0.25f
        this[28] = frame.mouthFunnel * 0.35f
        this[29] = frame.jawOpen
        this[30] = frame.mouthUpperUpLeft * 0.8f
        this[31] = frame.jawOpen * 0.55f
        this[32] = frame.mouthFunnel * 0.8f
        this[33] = frame.mouthPucker * 0.8f
    }
}

/** Normalized RMS of signed little-endian PCM16 speaker audio (0..1). */
internal object AvatarAudioEnvelope {
    fun pcm16Rms(pcm: ByteArray): Float {
        if (pcm.size < 2) return 0f
        var sumSquares = 0.0
        var samples = 0
        var index = 0
        while (index + 1 < pcm.size) {
            val sample = ((pcm[index + 1].toInt() shl 8) or (pcm[index].toInt() and 0xff)).toShort().toInt()
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            samples++
            index += 2
        }
        if (samples == 0) return 0f
        val rms = kotlin.math.sqrt(sumSquares / samples).toFloat()
        return ((rms - 0.008f) / 0.22f).coerceIn(0f, 1f)
    }
}
