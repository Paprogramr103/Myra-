package com.myra.assistant.avatar

import kotlin.math.PI
import kotlin.math.sin

/**
 * Device-independent animation values for MYRA's future skinned GLB avatar.
 *
 * The renderer must apply these values to a validated humanoid rig's named clips
 * and ARKit-compatible facial morph targets. This class does not fabricate a model
 * or claim phoneme timing: callers must supply visemes from timed speech metadata.
 */
enum class MyraAvatarState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

enum class MyraViseme {
    REST, AA, EE, IH, OH, OU, MBP, FV, L, WQ, TH
}

data class MyraAvatarFrame(
    val breath: Float,
    val headYaw: Float,
    val headPitch: Float,
    val eyeLookX: Float,
    val eyeLookY: Float,
    val blink: Float,
    val smile: Float,
    val browInnerUp: Float,
    val jawOpen: Float,
    val mouthClose: Float,
    val mouthFunnel: Float,
    val mouthPucker: Float,
    val mouthSmileLeft: Float,
    val mouthSmileRight: Float,
    val mouthUpperUpLeft: Float,
    val mouthUpperUpRight: Float,
    val cheekSquintLeft: Float,
    val cheekSquintRight: Float,
)

object MyraAvatarMotionController {
    private const val TWO_PI = (2.0 * PI).toFloat()

    /**
     * @param elapsedSeconds monotonic time since the current animation session began.
     * @param viseme current timed speech viseme; only meaningful while SPEAKING.
     * @param speechStrength normalized speech intensity (0..1), not raw microphone amplitude.
     */
    fun frameAt(
        state: MyraAvatarState,
        elapsedSeconds: Float,
        viseme: MyraViseme = MyraViseme.REST,
        speechStrength: Float = 0f,
    ): MyraAvatarFrame {
        val t = elapsedSeconds.coerceAtLeast(0f)
        val strength = speechStrength.coerceIn(0f, 1f)
        val breath = 0.5f + 0.5f * sin(TWO_PI * t / 4.2f)
        val blinkPhase = (t % 4.7f) / 4.7f
        val blinkDistance = minOf(blinkPhase, 1f - blinkPhase)
        val blink = (1f - blinkDistance / 0.045f).coerceIn(0f, 1f)

        val stateYaw = when (state) {
            MyraAvatarState.IDLE -> sin(TWO_PI * t / 7.5f) * 0.035f
            MyraAvatarState.LISTENING -> sin(TWO_PI * t / 3.8f) * 0.018f
            MyraAvatarState.THINKING -> 0.10f + sin(TWO_PI * t / 5.2f) * 0.025f
            MyraAvatarState.SPEAKING -> sin(TWO_PI * t / 2.8f) * 0.012f
            MyraAvatarState.ERROR -> 0f
        }
        val statePitch = when (state) {
            MyraAvatarState.IDLE -> sin(TWO_PI * t / 6.3f) * 0.012f
            MyraAvatarState.LISTENING -> -0.025f
            MyraAvatarState.THINKING -> 0.075f
            MyraAvatarState.SPEAKING -> sin(TWO_PI * t / 1.9f) * 0.012f
            MyraAvatarState.ERROR -> 0.045f
        }
        val eyeX = if (state == MyraAvatarState.THINKING) 0.18f else sin(TWO_PI * t / 8.1f) * 0.08f
        val eyeY = if (state == MyraAvatarState.THINKING) 0.12f else sin(TWO_PI * t / 6.7f) * 0.035f

        val expressionSmile = when (state) {
            MyraAvatarState.IDLE -> 0.12f
            MyraAvatarState.LISTENING -> 0.08f
            MyraAvatarState.THINKING -> 0.015f
            MyraAvatarState.SPEAKING -> 0.10f
            MyraAvatarState.ERROR -> 0f
        }
        val mouth = if (state == MyraAvatarState.SPEAKING) visemeWeights(viseme, strength) else MouthWeights.ZERO

        return MyraAvatarFrame(
            breath = breath,
            headYaw = stateYaw,
            headPitch = statePitch,
            eyeLookX = eyeX,
            eyeLookY = eyeY,
            blink = blink,
            smile = expressionSmile,
            browInnerUp = if (state == MyraAvatarState.LISTENING) 0.12f else if (state == MyraAvatarState.THINKING) 0.08f else 0f,
            jawOpen = mouth.jaw,
            mouthClose = mouth.close,
            mouthFunnel = mouth.funnel,
            mouthPucker = mouth.pucker,
            mouthSmileLeft = expressionSmile,
            mouthSmileRight = expressionSmile,
            mouthUpperUpLeft = mouth.upperLip,
            mouthUpperUpRight = mouth.upperLip,
            cheekSquintLeft = expressionSmile * 0.35f,
            cheekSquintRight = expressionSmile * 0.35f,
        )
    }

    private fun visemeWeights(viseme: MyraViseme, strength: Float): MouthWeights {
        val s = strength.coerceIn(0f, 1f)
        return when (viseme) {
            MyraViseme.REST -> MouthWeights.ZERO
            MyraViseme.AA -> MouthWeights(jaw = 0.72f * s, upperLip = 0.12f * s)
            MyraViseme.EE -> MouthWeights(jaw = 0.22f * s, upperLip = 0.28f * s)
            MyraViseme.IH -> MouthWeights(jaw = 0.30f * s, upperLip = 0.16f * s)
            MyraViseme.OH -> MouthWeights(jaw = 0.34f * s, funnel = 0.70f * s)
            MyraViseme.OU -> MouthWeights(jaw = 0.18f * s, pucker = 0.78f * s)
            MyraViseme.MBP -> MouthWeights(close = 0.95f * s)
            MyraViseme.FV -> MouthWeights(jaw = 0.12f * s, upperLip = 0.35f * s)
            MyraViseme.L -> MouthWeights(jaw = 0.28f * s, upperLip = 0.10f * s)
            MyraViseme.WQ -> MouthWeights(jaw = 0.16f * s, pucker = 0.55f * s)
            MyraViseme.TH -> MouthWeights(jaw = 0.24f * s, upperLip = 0.18f * s)
        }
    }

    private data class MouthWeights(
        val jaw: Float = 0f,
        val close: Float = 0f,
        val funnel: Float = 0f,
        val pucker: Float = 0f,
        val upperLip: Float = 0f,
    ) {
        companion object { val ZERO = MouthWeights() }
    }
}
