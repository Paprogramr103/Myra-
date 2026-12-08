package com.myra.assistant.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.myra.assistant.model.OrbState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

/**
 * Uses the existing orb until a properly rigged MYRA GLB is bundled.
 *
 * Expected asset: app/src/main/assets/models/myra_avatar.glb
 * The model must contain a humanoid rig and authored animation clips.
 * A static mesh is deliberately not presented as an animated avatar.
 */
@Composable
fun MyraAvatarStage(
    uiState: com.myra.assistant.viewmodel.MainUiState,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val hasAvatarAsset = remember(context) {
        runCatching {
            context.assets.list("models")?.contains("myra_avatar.glb") == true
        }.getOrDefault(false)
    }

    if (hasAvatarAsset) {
        SceneView(modifier = modifier) {
            rememberModelInstance(modelLoader, "models/myra_avatar.glb")?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.7f,
                    autoAnimate = true,
                )
            }
        }
    } else {
        fallback()
    }
}
