package com.myra.assistant.avatar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.myra.assistant.model.OrbState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.math.Position

/** Allows UI tests to render the stable fallback without initializing Filament. */
val LocalMyraAvatarRendererEnabled = staticCompositionLocalOf { true }

/**
 * Renders MYRA's bundled humanoid GLB with its authored skeletal clips.
 *
 * The original orb remains the safe fallback while the GLB is loading or if
 * Filament cannot create the model instance. No voice settings or audio routing
 * are changed here.
 */
@Composable
fun MyraAvatarStage(
    orbState: OrbState,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (LocalMyraAvatarRendererEnabled.current) {
            RenderedMyraAvatar(orbState = orbState, fallback = fallback)
        } else {
            fallback()
        }
    }
}

@Composable
private fun RenderedMyraAvatar(
    orbState: OrbState,
    fallback: @Composable () -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/myra_avatar.glb")
    // glTF animation names are case-sensitive. The bundled asset exports
    // "Idle", "Wave", and "Talk" (not lowercase variants).
    val clip = MyraAvatarClipSelector.forState(orbState)
    if (model == null) {
        fallback()
    } else {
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
