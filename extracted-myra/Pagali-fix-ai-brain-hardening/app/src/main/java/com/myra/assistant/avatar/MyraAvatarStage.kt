package com.myra.assistant.avatar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import com.myra.assistant.model.OrbState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.model.setMorphWeights
import kotlinx.coroutines.delay

/** Allows UI tests to render the stable fallback without initializing Filament. */
val LocalMyraAvatarRendererEnabled = staticCompositionLocalOf { true }

/**
 * GLB avatar stage. Skeletal clips provide full-body idle/talk/wave motion;
 * facial morph targets are updated from the actual 24 kHz output PCM envelope.
 * PCM envelope drives jaw openness (audio-synchronised mouth motion), not
 * phoneme-perfect visemes because Gemini Live does not expose timed phoneme data.
 */
@Composable
fun MyraAvatarStage(
    orbState: OrbState,
    speechStrength: Float = 0f,
    speechViseme: MyraViseme = MyraViseme.REST,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (LocalMyraAvatarRendererEnabled.current) {
            RenderedMyraAvatar(orbState = orbState, speechStrength = speechStrength, speechViseme = speechViseme, fallback = fallback)
        } else {
            fallback()
        }
    }
}

@Composable
private fun RenderedMyraAvatar(
    orbState: OrbState,
    speechStrength: Float,
    speechViseme: MyraViseme,
    fallback: @Composable () -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/myra_avatar.glb")
    var greetingWave by remember { mutableStateOf(false) }
    var hasPlayedGreetingWave by remember { mutableStateOf(false) }
    val currentOrbState by rememberUpdatedState(orbState)
    val currentSpeechStrength by rememberUpdatedState(speechStrength)
    val currentSpeechViseme by rememberUpdatedState(speechViseme)
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isResumed = true
            if (event == Lifecycle.Event.ON_PAUSE) isResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(orbState) {
        if (orbState == OrbState.LISTENING && !hasPlayedGreetingWave) {
            hasPlayedGreetingWave = true
            greetingWave = true
            delay(1900L)
            greetingWave = false
        }
    }

    val clip = if (greetingWave) MyraAvatarClipSelector.WAVE else MyraAvatarClipSelector.forState(orbState)
    if (model == null) {
        fallback()
    } else {
        // The GLB contains 34 named morph targets. Keep the order in sync with
        // mesh.extras.targetNames in assets/models/myra_avatar.glb.
        LaunchedEffect(model, isResumed) {
            if (isResumed) {
                val start = System.nanoTime()
                while (true) {
                    withFrameNanos { frameTime ->
                        val speaking = currentOrbState == OrbState.SPEAKING
                        val strength = if (speaking) currentSpeechStrength.coerceIn(0f, 1f) else 0f
                        val motionState = when (currentOrbState) {
                            OrbState.SPEAKING -> MyraAvatarState.SPEAKING
                            OrbState.LISTENING -> MyraAvatarState.LISTENING
                            OrbState.THINKING -> MyraAvatarState.THINKING
                            OrbState.IDLE -> MyraAvatarState.IDLE
                        }
                        val frame = MyraAvatarMotionController.frameAt(
                            state = motionState,
                            elapsedSeconds = (frameTime - start).coerceAtLeast(0L) / 1_000_000_000f,
                            viseme = if (strength > 0.035f) currentSpeechViseme else MyraViseme.REST,
                            speechStrength = strength,
                        )
                        val weights = MyraAvatarMorphWeights.from(frame)
                        // Explicit offset=0 avoids the old SceneView wrapper default bug.
                        model.setMorphWeights(weights, 0)
                    }
                    // Facial motion at ~30 fps is sufficient and reduces per-frame work.
                    delay(33L)
                }
            }
        }

        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
        ) {
            ModelNode(
                modelInstance = model,
                scaleToUnits = 1.55f,
                centerOrigin = Position(0f, -1f, 0f),
                autoAnimate = false,
                animationName = clip,
                animationLoop = true,
            )
        }
    }
}
