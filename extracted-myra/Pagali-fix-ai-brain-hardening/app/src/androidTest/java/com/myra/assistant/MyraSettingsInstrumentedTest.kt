package com.myra.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.ui.screens.SettingsScreen
import com.myra.assistant.ui.theme.MyraTheme
import com.myra.assistant.viewmodel.MainUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the complete Settings composable on Android. The normal CI workflow
 * previously built and linted this screen but did not render it on an Android
 * runtime, so composition-time crashes could escape verification.
 */
@RunWith(AndroidJUnit4::class)
class MyraSettingsInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsScreenComposesAndShowsPrimarySections() {
        composeRule.setContent {
            MyraTheme {
                SettingsScreen(
                    settings = MyraSettings(),
                    uiState = MainUiState(),
                    wakeWordStatusNote = "",
                    isEncryptedStorage = true,
                    memories = emptyList(),
                    emotionalMemories = emptyList(),
                    pendingMemories = emptyList(),
                    recentActionAudit = emptyList(),
                    onApproveMemory = {},
                    onRejectMemory = {},
                    onUpdateMemory = { _, _ -> },
                    onUpdateEmotionalMemory = { _, _, _ -> },
                    onDeleteMemory = {},
                    onDeleteEmotionalMemory = {},
                    onClearMemories = {},
                    onClearEmotionalMemories = {},
                    onBack = {},
                    onSave = { _, _, _, _, _, _, _, _, _ -> },
                    onClearCredentials = {},
                    onAddPrimeContact = { _, _ -> },
                    onRemovePrimeContact = {},
                    onToggleWakeWord = {},
                    onToggleOverlay = {},
                    onToggleEdgeLighting = {},
                    onToggleCallMonitor = {},
                    onOpenAccessibilitySettings = {},
                    onOpenOverlaySettings = {},
                    onOpenNotificationListenerSettings = {},
                    onClearChat = {},
                    onExportBackup = {},
                    onImportBackup = {},
                )
            }
        }

        composeRule.onNodeWithText("MYRA SETTINGS").assertIsDisplayed()
        composeRule.onNodeWithText("GEMINI LIVE & IDENTITY").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed()
    }
}
