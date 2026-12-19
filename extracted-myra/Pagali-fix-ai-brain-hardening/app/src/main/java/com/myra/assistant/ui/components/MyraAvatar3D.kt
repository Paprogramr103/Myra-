package com.myra.assistant.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.myra.assistant.model.OrbState

/**
 * 3D avatar renderer intentionally disabled.
 *
 * Keep this API-compatible no-op so existing dashboard call sites continue to compile
 * while MYRA uses its lightweight 2D/voice UI. No SceneView, GLB loading, render loop,
 * morph-target updates, or avatar animation is created.
 */
@Composable
fun MyraAvatar3D(
    orbState: OrbState,
    amplitude: Float,
    avatarHeight: Dp,
    modifier: Modifier = Modifier,
) {
    // Intentionally empty: 3D character removed to reduce GPU and memory load.
}
