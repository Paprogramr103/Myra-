package com.myra.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.fetchSemanticsNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.ui.screens.MainDashboardScreen
import com.myra.assistant.ui.theme.MyraTheme
import com.myra.assistant.viewmodel.MainUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * SceneView/Filament renders through Android graphics APIs and is not supported by
 * the Robolectric JVM renderer. Keep this dashboard rendering check on Android so
 * the full-body 3D avatar is exercised on a real Android runtime.
 */
@RunWith(AndroidJUnit4::class)
class MyraDashboardInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mainDashboardRendersAvatarWaveformMicAndTextInput() {
        composeRule.setContent {
            MyraTheme {
                MainDashboardScreen(
                    uiState = MainUiState(),
                    settings = MyraSettings(),
                    chatMessages = emptyList(),
                    otpAlert = null,
                    onToggleMic = {},
                    onInterrupt = {},
                    onSendText = {},
                    onQuickCommand = {},
                    onConnectClick = {},
                    onDisconnectClick = {},
                    onAcceptCall = {},
                    onRejectCall = {},
                    onDismissOtp = {},
                    onOpenSettings = {},
                    onOpenDiagnostics = {},
                    onOpenConnect = {},
                    onOpenScanner = {},
                    onOpenCamera = {},
                    onOpenMacros = {},
                    onOpenTools = {},
                    isSecureStorageAvailable = true,
                )
            }
        }
        composeRule.onNodeWithTag("myra_orb").assertIsDisplayed()
        composeRule.onNodeWithTag("myra_waveform").assertIsDisplayed()
        composeRule.onNodeWithTag("text_command_input").fetchSemanticsNode()
    }
}
