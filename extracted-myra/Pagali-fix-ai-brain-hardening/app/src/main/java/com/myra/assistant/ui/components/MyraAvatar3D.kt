package com.myra.assistant.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.myra.assistant.model.OrbState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.model.engine

/**
 * MYRA's native full-body 3D avatar.
 *
 * The GLB is generated reproducibly in CI from the CC0 Ara/MakeHuman character data.
 * Its Idle and Talk clips animate the rig; jawOpen is additionally driven by the actual
 * playback amplitude supplied by MainUiState. This is audio-envelope lip movement, not
 * phoneme-perfect viseme timing.
 */
@Composable
fun MyraAvatar3D(
    orbState: OrbState,
    amplitude: Float,
    avatarHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val isSpeaking = orbState == OrbState.SPEAKING
    val mouthTarget = if (isSpeaking) (amplitude * 7f).coerceIn(0f, 0.9f) else 0f
    val mouthOpen by animateFloatAsState(
        targetValue = mouthTarget,
        animationSpec = tween(durationMillis = 75),
        label = "myra_avatar_jaw",
    )

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(
        modifier = modifier.height(avatarHeight).fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        autoCenterContent = true,
        autoFitContent = true,
        // Keep the avatar facing the user; avoid accidental camera movement on touch.
        cameraManipulator = null,
    ) {
        val instance = rememberModelInstance(modelLoader, "models/myra_avatar.glb")
        instance?.let { avatar ->
            ModelNode(
                modelInstance = avatar,
                autoAnimate = false,
                animationName = if (isSpeaking) "Talk" else "Idle",
                // Keep the rig still during idle/listening/thinking. Continuous GLB
                // animation wastes GPU time on lower-end phones; animate only for speech.
                animationLoop = isSpeaking,
                animationSpeed = if (isSpeaking) 1f else 0f,
                // Keep the complete head-to-toe model inside the portrait stage.
                // A smaller world-space target leaves room for the full rig and feet.
                scaleToUnits = 1.0f,
            )

            // Cache only renderables that actually contain the jawOpen morph target.
            // Updating a single morph index preserves the model's blink/expression weights.
            val jawTargets = remember<List<Pair<Int, Int>>>(avatar) {
                val manager = avatar.engine.renderableManager
                buildList<Pair<Int, Int>> {
                    for (entity: Int in avatar.entities) {
                        if (manager.hasComponent(entity)) {
                            val names = avatar.asset.getMorphTargetNames(entity).toList()
                            val jawIndex = names.indexOf("jawOpen")
                            if (jawIndex >= 0) {
                                add(manager.getInstance(entity) to jawIndex)
                            }
                        }
                    }
                }
            }

            LaunchedEffect(avatar, mouthOpen, jawTargets) {
                val manager = avatar.engine.renderableManager
                jawTargets.forEach { (renderable, jawIndex) ->
                    manager.setMorphWeights(renderable, floatArrayOf(mouthOpen), jawIndex)
                }
            }
        }
    }
}
