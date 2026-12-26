package com.myra.assistant.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.graphics.Bitmap
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.myra.assistant.ai.WhatsAppSelectors
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

class AccessibilityHelperService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        restoreSavedMacros()
        instance = this
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Captures only after an explicit user action; stores a temporary image in app-private cache. */
    private fun captureScreenToPrivateCache(onComplete: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) { onComplete(null); return }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val buffer = screenshot.hardwareBuffer
                val bitmap = runCatching { Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                buffer.close()
                if (bitmap == null) { onComplete(null); return }
                val target = java.io.File(cacheDir, "myra_screen_" + System.currentTimeMillis() + ".png")
                val saved = runCatching { target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } && target.exists() && target.length() > 0L }.getOrDefault(false)
                bitmap.recycle()
                onComplete(if (saved) target.name else null)
            }
            override fun onFailure(errorCode: Int) { onComplete(null) }
        })
    }

    /** Explicit read-only screen summary; excludes editable/password fields and finance apps. */
    private fun readVisibleTextForUser(): String? {
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || isFinancialOrPaymentPackage(foreground)) return null
        val output = mutableListOf<String>()
        val blocked = listOf("otp", "verification code", "password", "passcode", "cvv", "upi pin", "ओटीपी", "पासवर्ड", "पिन")
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || output.size >= 120) return
            if (node.isPassword || node.isEditable) return
            val candidates = listOf(node.text?.toString()?.trim().orEmpty(), node.contentDescription?.toString()?.trim().orEmpty())
            candidates.forEach { value ->
                if (value.length !in 2..240) return@forEach
                if (blocked.any { value.contains(it, ignoreCase = true) }) return@forEach
                if (Regex(".*[0-9]{4,8}.*").matches(value)) return@forEach
                if (output.none { it.equals(value, ignoreCase = true) }) output += value
            }
            for (index in 0 until minOf(node.childCount, 80)) walk(node.getChild(index), depth + 1)
        }
        walk(root, 0)
        return output.joinToString("\n").take(6000).ifBlank { null }
    }


    private data class MacroStep(val action: String, val value: String = "")

    private val macroHandler = Handler(Looper.getMainLooper())
    private val recordedSteps = mutableListOf<MacroStep>()
    private var recordingMacro = false
    private var replayingMacro = false
    private var macroRunGeneration = 0L
    private var macroFinishedCallback: ((Boolean) -> Unit)? = null
    @Volatile private var whatsappUiEventVersion: Long = 0L
    private var macroName: String = ""
    private var macroPackage: String = ""
    private var pendingMacroName: String? = null
    private val savedMacros = linkedMapOf<String, Pair<String, List<MacroStep>>>()
    private val maxMacroSteps = 30
    private val macroPrefs by lazy { getSharedPreferences(MACRO_PREFS, Context.MODE_PRIVATE) }

    /**
     * Restores only known-safe macro actions from app-private storage. Corrupt or
     * unsupported entries are ignored rather than replayed.
     */
    private fun restoreSavedMacros() {
        savedMacros.clear()
        val raw = macroPrefs.getString(MACRO_ITEMS, "[]").orEmpty()
        runCatching {
            val array = JSONArray(raw)
            for (index in 0 until minOf(array.length(), MAX_SAVED_MACROS)) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name").trim().take(40)
                val targetPackage = item.optString("package").trim()
                val stepsJson = item.optJSONArray("steps") ?: continue
                if (name.isBlank() || targetPackage.isBlank() || stepsJson.length() !in 1..maxMacroSteps) continue
                val steps = mutableListOf<MacroStep>()
                var valid = true
                for (stepIndex in 0 until stepsJson.length()) {
                    val step = stepsJson.optJSONObject(stepIndex)
                    if (step == null) {
                        valid = false
                        break
                    }
                    val action = step.optString("action")
                    val value = step.optString("value").take(120)
                    if (action !in SAFE_MACRO_ACTIONS || (action == "click_text" && value.isBlank())) {
                        valid = false
                        break
                    }
                    steps += MacroStep(action, value)
                }
                if (valid && steps.isNotEmpty()) savedMacros[name] = targetPackage to steps
            }
        }.onFailure {
            _macroStatus.value = "Saved macros could not be read; unsafe/corrupt entries were skipped."
        }
    }

    private fun persistSavedMacros(): Boolean {
        val array = JSONArray()
        savedMacros.entries.toList().takeLast(MAX_SAVED_MACROS).forEach { (name, macro) ->
            val steps = JSONArray()
            macro.second.take(maxMacroSteps).forEach { step ->
                steps.put(JSONObject().put("action", step.action).put("value", step.value.take(120)))
            }
            array.put(
                JSONObject()
                    .put("name", name.take(40))
                    .put("package", macro.first)
                    .put("steps", steps),
            )
        }
        return macroPrefs.edit().putString(MACRO_ITEMS, array.toString()).commit()
    }

    /**
     * Starts an explicit macro recording session for the current app.
     * Text entry is intentionally never recorded to avoid capturing passwords,
     * messages, OTPs, or other private input.
     */
    fun beginMacroRecording(name: String): Boolean {
        val packageName = rootInActiveWindow?.packageName?.toString().orEmpty()
        val safeName = name.trim().take(40)
        if (packageName.isBlank() || safeName.isBlank() || replayingMacro || isFinancialOrPaymentPackage(packageName)) return false
        recordedSteps.clear()
        macroName = safeName
        macroPackage = packageName
        recordingMacro = true
        return true
    }

    /** Stops recording and persists the safe macro in app-private storage. */
    fun stopMacroRecording(): Boolean {
        if (!recordingMacro) return false
        recordingMacro = false
        if (recordedSteps.isEmpty()) return false
        val previousMacro = savedMacros[macroName]
        savedMacros[macroName] = macroPackage to recordedSteps.toList()
        while (savedMacros.size > MAX_SAVED_MACROS) {
            savedMacros.remove(savedMacros.keys.first())
        }
        val persisted = persistSavedMacros()
        if (!persisted) {
            if (previousMacro == null) savedMacros.remove(macroName)
            else savedMacros[macroName] = previousMacro
            _macroStatus.value = "Macro could not be saved to device storage."
            return false
        }
        _macroStatus.value = "Saved macro on this device: $macroName (" + recordedSteps.size + " steps)"
        return true
    }

    fun availableMacroNames(): List<String> = savedMacros.keys.toList()

    /** Returns a human-readable, read-only preview; it never starts playback. */
    fun previewMacroSteps(name: String): List<String> =
        savedMacros[name]?.second?.map { step ->
            when (step.action) {
                "click_text" -> "Tap visible label: ${step.value}"
                "scroll_down" -> "Scroll down"
                "scroll_up" -> "Scroll up"
                "back" -> "Press Back"
                else -> "Unsupported action (will not run)"
            }
        }.orEmpty()

    fun isMacroRecording(): Boolean = recordingMacro

    /** True while a macro is waiting for its target app or actively replaying. */
    fun isMacroPlaying(): Boolean = replayingMacro || pendingMacroName != null

    /** Immediately cancels queued playback and any delayed macro steps. */
    fun cancelMacroPlayback(): Boolean {
        val wasActive = replayingMacro || pendingMacroName != null
        if (!wasActive) return false
        macroRunGeneration++
        macroHandler.removeCallbacksAndMessages(null)
        pendingMacroName = null
        replayingMacro = false
        val callback = macroFinishedCallback
        macroFinishedCallback = null
        _macroStatus.value = "Macro playback cancelled by the user."
        callback?.invoke(false)
        return true
    }

    fun removeMacro(name: String): Boolean {
        val removed = savedMacros.remove(name) != null
        if (removed) {
            persistSavedMacros()
            _macroStatus.value = "Deleted macro: $name"
        }
        return removed
    }

    /**
     * Creates a private copy of an existing macro without changing its original
     * target package or recorded steps. The copy remains subject to the same
     * preview, foreground-app checks, and explicit run confirmation.
     */
    fun duplicateMacro(sourceName: String, requestedName: String): Boolean {
        val source = savedMacros[sourceName] ?: return false
        val safeName = requestedName.trim().take(40)
        if (safeName.isBlank() || savedMacros.containsKey(safeName) ||
            savedMacros.size >= MAX_SAVED_MACROS || recordingMacro || replayingMacro ||
            pendingMacroName != null
        ) return false

        savedMacros[safeName] = source.first to source.second.toList()
        if (!persistSavedMacros()) {
            savedMacros.remove(safeName)
            _macroStatus.value = "Macro copy could not be saved to device storage."
            return false
        }
        _macroStatus.value = "Copied macro: $sourceName → $safeName"
        return true
    }

    fun launchAndReplayMacro(name: String): Boolean {
        val macro = savedMacros[name] ?: return false
        if (recordingMacro || replayingMacro || pendingMacroName != null) return false
        val launchIntent = packageManager.getLaunchIntentForPackage(macro.first) ?: return false
        pendingMacroName = name
        launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { startActivity(launchIntent); _macroStatus.value = "Waiting for target app before playback."; true }.getOrElse { pendingMacroName = null; false }
    }

    /**
     * Replays only a macro recorded for the same foreground app. Each step is
     * revalidated against the live accessibility tree; playback aborts on any
     * mismatch or failed action. The caller must obtain user confirmation first.
     */
    fun replayMacro(name: String, onFinished: (Boolean) -> Unit): Boolean {
        val macro = savedMacros[name] ?: return false
        if (recordingMacro || replayingMacro) return false
        val (expectedPackage, steps) = macro
        if (steps.isEmpty() || steps.size > maxMacroSteps || isFinancialOrPaymentPackage(rootInActiveWindow?.packageName?.toString().orEmpty())) return false
        replayingMacro = true
        val runId = ++macroRunGeneration
        macroFinishedCallback = onFinished
        var index = 0
        fun runNext() {
            if (runId != macroRunGeneration || !replayingMacro) return
            val currentPackage = rootInActiveWindow?.packageName?.toString().orEmpty()
            if (currentPackage != expectedPackage) {
                replayingMacro = false
                macroFinishedCallback = null
                _macroStatus.value = "Playback stopped: target app changed."
                onFinished(false)
                return
            }
            if (index >= steps.size) {
                replayingMacro = false
                macroFinishedCallback = null
                _macroStatus.value = "Macro completed successfully."
                onFinished(true)
                return
            }
            val step = steps[index++]
            val success = when (step.action) {
                "click_text" -> clickOnText(step.value)
                "scroll_down" -> scrollDown()
                "scroll_up" -> scrollUp()
                "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                else -> false
            }
            if (!success) {
                replayingMacro = false
                macroFinishedCallback = null
                _macroStatus.value = "Playback stopped: an action was not verified."
                onFinished(false)
            } else {
                macroHandler.postDelayed({ runNext() }, 450L)
            }
        }
        runNext()
        return true
    }

    private fun recordMacroStep(action: String, value: String = "") {
        if (!recordingMacro || replayingMacro || recordedSteps.size >= maxMacroSteps) return
        if (action == "click_text") {
            val blocked = listOf("send", "call", "delete", "remove", "pay", "purchase", "buy", "transfer", "confirm", "submit", "otp", "password", "logout", "भेज", "कॉल", "हटाएं", "भुगतान", "खरीद", "ओटीपी", "पासवर्ड")
            if (blocked.any { value.contains(it, ignoreCase = true) }) return
        }
        val currentPackage = rootInActiveWindow?.packageName?.toString().orEmpty()
        if (currentPackage.isBlank() || isFinancialOrPaymentPackage(currentPackage)) return
        // Recording may be started from MYRA before opening the target app.
        // Bind the macro to the first app in which a recordable action occurs.
        if (macroPackage == packageName && currentPackage != packageName) {
            macroPackage = currentPackage
        }
        if (currentPackage != macroPackage) return
        recordedSteps += MacroStep(action, value.take(120))
    }



    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.packageName?.toString() in setOf("com.whatsapp", "com.whatsapp.w4b")) {
            whatsappUiEventVersion++
        }
        if (recordingMacro && !replayingMacro) {
            val eventPackage = event.packageName?.toString().orEmpty()
            if (eventPackage.isNotBlank() && eventPackage != packageName) {
                when (event.eventType) {
                    AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                        val label = event.text?.joinToString(" ")?.trim().orEmpty()
                            .ifBlank { event.contentDescription?.toString().orEmpty().trim() }
                        if (label.isNotBlank()) recordMacroStep("click_text", label)
                    }
                    AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                        if (Build.VERSION.SDK_INT >= 28 && event.scrollDeltaY != 0) {
                            recordMacroStep(if (event.scrollDeltaY > 0) "scroll_down" else "scroll_up")
                        }
                    }
                }
            }
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val queuedName = pendingMacroName ?: return
        val foregroundPackage = event.packageName?.toString().orEmpty()
        if (foregroundPackage.isBlank() || foregroundPackage != savedMacros[queuedName]?.first) return
        pendingMacroName = null
        macroHandler.postDelayed({ replayMacro(queuedName) { success -> if (!success) _macroStatus.value = "Macro playback stopped for safety." } }, 900L)
    }

    override fun onInterrupt() {
        // No-op
    }



    fun closeCurrentApp(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun goBack(): Boolean {
        val success = performGlobalAction(GLOBAL_ACTION_BACK)
        if (success) recordMacroStep("back")
        return success
    }

    /**
     * Changes only one explicitly requested system toggle on Android Settings.
     * It refuses unrelated apps, ambiguous controls, and non-toggle actions.
     * Returns null when no unique matching switch is exposed; true means the
     * switch was already in the requested state or the click was accepted.
     */
    fun setVisibleSystemToggle(labels: List<String>, enabled: Boolean): Boolean? {
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground !in setOf(
                "com.android.settings",
                "com.android.systemui",
                "com.google.android.permissioncontroller",
            )
        ) return null

        fun normalize(value: CharSequence?): String =
            value?.toString()?.trim()?.lowercase(java.util.Locale.ROOT)
                ?.replace(Regex("[^\\p{L}\\p{N}]"), "")
                .orEmpty()
        val accepted = labels.map(::normalize).filter { it.isNotBlank() }.toSet()
        val matches = mutableListOf<AccessibilityNodeInfo>()

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val className = node.className?.toString().orEmpty()
            val isToggle = node.isCheckable ||
                className.contains("Switch", ignoreCase = true) ||
                className.contains("CompoundButton", ignoreCase = true)
            if (isToggle && node.isEnabled) {
                val labelParts = mutableListOf<String>()
                node.text?.let { labelParts += normalize(it) }
                node.contentDescription?.let { labelParts += normalize(it) }
                node.parent?.let { parent ->
                    parent.text?.let { labelParts += normalize(it) }
                    parent.contentDescription?.let { labelParts += normalize(it) }
                }
                if (labelParts.any { it in accepted }) matches += node
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { visit(it, depth + 1) }
            }
        }
        visit(root, 0)
        if (matches.size != 1 || rootInActiveWindow?.packageName?.toString() != foreground) return null
        val toggle = matches.single()
        if (!toggle.refresh() || !toggle.isVisibleToUser || !toggle.isEnabled || !toggle.isCheckable) return null
        if (toggle.isChecked == enabled) return true
        return toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Reads the exact same unique visible system switch after an attempted change. */
    fun readVisibleSystemToggle(labels: List<String>): Boolean? {
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground !in setOf(
                "com.android.settings",
                "com.android.systemui",
                "com.google.android.permissioncontroller",
            )
        ) return null

        fun normalize(value: CharSequence?): String =
            value?.toString()?.trim()?.lowercase(java.util.Locale.ROOT)
                ?.replace(Regex("[^\\p{L}\\p{N}]"), "")
                .orEmpty()
        val accepted = labels.map(::normalize).filter { it.isNotBlank() }.toSet()
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val className = node.className?.toString().orEmpty()
            val isToggle = node.isCheckable ||
                className.contains("Switch", ignoreCase = true) ||
                className.contains("CompoundButton", ignoreCase = true)
            if (isToggle) {
                val labelParts = mutableListOf<String>()
                node.text?.let { labelParts += normalize(it) }
                node.contentDescription?.let { labelParts += normalize(it) }
                node.parent?.let { parent ->
                    parent.text?.let { labelParts += normalize(it) }
                    parent.contentDescription?.let { labelParts += normalize(it) }
                }
                if (labelParts.any { it in accepted }) matches += node
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { visit(it, depth + 1) }
            }
        }
        visit(root, 0)
        if (matches.size != 1 || rootInActiveWindow?.packageName?.toString() != foreground) return null
        val toggle = matches.single()
        if (!toggle.refresh() || !toggle.isVisibleToUser || !toggle.isCheckable) return null
        return toggle.isChecked
    }

    /**
     * Privacy-aware snapshot of visible clickable controls. Editable fields are never read.
     * Authentication/OTP screens are refused.
     */
    /**
     * Reads visible, non-editable screen text for user-requested explanations.
     * Financial apps and authentication/secret screens are denied before any
     * node text is inspected. Editable values are never read.
     */
    fun inspectForegroundAppScreen(maxItems: Int = 100): String? {
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName) return null
        if (isFinancialOrPaymentPackage(foreground)) {
            return "ऐप: $foreground\n[बैंकिंग/भुगतान ऐप की स्क्रीन MYRA के लिए ब्लॉक है; कोई सामग्री नहीं पढ़ी गई।]"
        }

        val labels = linkedSetOf<String>()
        val sensitivePatterns = listOf(
            Regex("""(?i)\b(password|passcode|one[- ]?time\s*password|otp|verification\s*code|security\s*code|upi\s*pin|cvv|cvc|card\s*number|account\s*number|ifsc|net\s*banking|debit\s*card|credit\s*card)\b"""),
            Regex("""(?i)(पासवर्ड|पिन|ओटीपी|वन टाइम पासवर्ड|सत्यापन कोड|सुरक्षा कोड|सीवीवी|बैंक खाता|खाता संख्या|डेबिट कार्ड|क्रेडिट कार्ड|यूपीआई)"""),
        )
        var sensitiveScreen = false
        var characters = 0
        val maxCharacters = 12_000
        val itemLimit = maxItems.coerceIn(1, 150)

        fun addCandidate(raw: CharSequence?) {
            if (sensitiveScreen || raw == null) return
            val value = raw.toString().replace(Regex("\\s+"), " ").trim()
            if (value.isBlank()) return
            if (sensitivePatterns.any { it.containsMatchIn(value) }) {
                sensitiveScreen = true
                labels.clear()
                return
            }
            // Never retain strings that look like standalone authentication codes.
            if (Regex("""(?i)^\d{4,8}$""").matches(value)) return
            if (value !in labels && labels.size < itemLimit && characters < maxCharacters) {
                val safe = value.take(240)
                labels.add(safe)
                characters += safe.length
            }
        }

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (sensitiveScreen || depth > 28 || labels.size >= itemLimit ||
                characters >= maxCharacters || !node.isVisibleToUser) return
            if (!node.isEditable) {
                addCandidate(node.text)
                addCandidate(node.contentDescription)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    addCandidate(node.hintText)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    addCandidate(node.stateDescription)
                }
            }
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                visit(child, depth + 1)
                if (sensitiveScreen || labels.size >= itemLimit || characters >= maxCharacters) break
            }
        }

        runCatching { visit(root, 0) }
        if (rootInActiveWindow?.packageName?.toString() != foreground) return null
        if (sensitiveScreen) {
            return "ऐप: $foreground\n[संवेदनशील लॉगिन/प्रमाणीकरण जानकारी का संकेत मिला; पूरी स्क्रीन की सामग्री पढ़ना रोक दिया गया।]"
        }
        val appLabel = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(foreground, android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(foreground, 0)
            }
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(foreground)
        return buildString {
            append("ऐप: ").append(appLabel).append(" (").append(foreground).append(")")
            if (labels.isEmpty()) append("\nइस स्क्रीन का पढ़ने योग्य टेक्स्ट Android ने उपलब्ध नहीं कराया।")
            else labels.forEach { append("\n• ").append(it) }
        }
    }

    /**
     * Reads a foreground screen using on-device ML Kit OCR only when Android's
     * accessibility tree exposes no readable content. Screenshots remain in the
     * app-private cache temporarily and are deleted immediately after OCR.
     * Banking/payment apps, authentication screens, and secure-window capture
     * failures are never bypassed.
     */
    suspend fun inspectForegroundAppScreenWithOcr(): String? {
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName || isFinancialOrPaymentPackage(foreground)) {
            return inspectForegroundAppScreen()
        }
        val accessible = inspectForegroundAppScreen() ?: return null
        if (!accessible.contains("इस स्क्रीन का पढ़ने योग्य टेक्स्ट Android ने उपलब्ध नहीं कराया।")) {
            return accessible
        }
        val screenshotName = suspendCancellableCoroutine<String?> { continuation ->
            captureScreenToPrivateCache { name ->
                if (continuation.isActive) continuation.resume(name)
            }
        } ?: return accessible
        val file = java.io.File(cacheDir, screenshotName)
        if (!file.isFile || file.length() <= 0L) {
            file.delete()
            return accessible
        }
        val recognized = try {
            val image = InputImage.fromFilePath(this, Uri.fromFile(file))
            val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            try {
                val latinText = recognizeWith(latin, image)
                val devanagariText = recognizeWith(devanagari, image)
                listOf(latinText, devanagariText).filter { it.isNotBlank() }.distinct().joinToString("\n")
            } finally {
                latin.close()
                devanagari.close()
            }
        } catch (_: Exception) {
            ""
        } finally {
            runCatching { file.delete() }
        }
        if (rootInActiveWindow?.packageName?.toString() != foreground) return null
        if (recognized.isBlank()) return accessible
        val sensitive = Regex(
            """(?i)(password|passcode|one[- ]?time\s*password|\botp\b|verification\s*code|security\s*code|upi\s*pin|cvv|cvc|card\s*number|account\s*number|ifsc|पासवर्ड|ओटीपी|पिन|सत्यापन कोड|सुरक्षा कोड|सीवीवी|बैंक खाता|यूपीआई)"""
        )
        if (sensitive.containsMatchIn(recognized) || Regex("""(?<!\d)\d{4,8}(?!\d)""").containsMatchIn(recognized)) {
            return "ऐप: $foreground\n[OCR में संवेदनशील लॉगिन/कोड जानकारी का संकेत मिला; स्क्रीन का टेक्स्ट सुरक्षित रखने के लिए नहीं दिखाया गया।]"
        }
        val safeLines = recognized.lines().map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in 2..240 }.distinct().take(100)
        return if (safeLines.isEmpty()) accessible else
            "ऐप: $foreground\n[स्क्रीन टेक्स्ट डिवाइस पर OCR से पढ़ा गया]\n" + safeLines.joinToString("\n") { "• $it" }.take(8000)
    }

    private suspend fun recognizeWith(recognizer: TextRecognizer, image: InputImage): String =
        suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result -> if (continuation.isActive) continuation.resume(result.text) }
                .addOnFailureListener { if (continuation.isActive) continuation.resume("") }
        }

    /**
     * OCR click fallback for a very small allowlist of non-destructive controls.
     * It requires one exact visible text match and taps only that OCR bounding box;
     * it never guesses coordinates or clicks Send/Submit/Pay/Delete/auth controls.
     */
    suspend fun clickUniqueOcrControl(label: String): Boolean {
        fun normalize(value: String) = value.trim().lowercase(java.util.Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        val safeLabels = setOf(
            "ask anything", "message chatgpt", "ask chatgpt", "type a message",
            "describe your image", "create image", "generate", "generate image",
            "download", "download image", "save", "save image",
            "बनाएं", "बनाएँ", "जनरेट करें", "डाउनलोड", "सेव", "सहेजें",
            "तस्वीर बनाएं", "तस्वीर बनाएं", "इमेज बनाएं", "फोटो बनाएं",
        )
        val wanted = normalize(label)
        if (wanted !in safeLabels) return false
        val root = rootInActiveWindow ?: return false
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName || isFinancialOrPaymentPackage(foreground)) return false
        val accessible = inspectForegroundAppScreen().orEmpty()
        if (accessible.contains("संवेदनशील लॉगिन") || accessible.contains("बैंकिंग/भुगतान ऐप")) return false
        val screenshotName = suspendCancellableCoroutine<String?> { continuation ->
            captureScreenToPrivateCache { name -> if (continuation.isActive) continuation.resume(name) }
        } ?: return false
        val file = java.io.File(cacheDir, screenshotName)
        if (!file.isFile || file.length() <= 0L) { file.delete(); return false }
        val bounds = try {
            val image = InputImage.fromFilePath(this, Uri.fromFile(file))
            val recognizers = listOf(
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS),
                TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()),
            )
            try {
                val found = mutableListOf<Rect>()
                recognizers.forEach { recognizer ->
                    val result = recognizeWith(recognizer, image)
                    // A second pass supplies text only; bounding boxes are gathered by
                    // the dedicated recognizer pass below to avoid coordinate inference.
                }
                val latinResult = Tasks.await(recognizers[0].process(image))
                val hindiResult = Tasks.await(recognizers[1].process(image))
                (latinResult.textBlocks + hindiResult.textBlocks).forEach { block ->
                    block.lines.forEach { line ->
                        if (normalize(line.text) == wanted) line.boundingBox?.let(found::add)
                    }
                }
                found
            } finally {
                recognizers.forEach { it.close() }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { file.delete() }
        }
        if (bounds.size != 1 || rootInActiveWindow?.packageName?.toString() != foreground) return false
        val rect = bounds.single()
        val x = rect.centerX().toFloat()
        val y = rect.centerY().toFloat()
        if (x <= 0f || y <= 0f || x >= resources.displayMetrics.widthPixels || y >= resources.displayMetrics.heightPixels) return false
        val path = android.graphics.Path().apply { moveTo(x, y) }
        val gesture = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 80L))
            .build()
        val dispatched = suspendCancellableCoroutine<Boolean> { continuation ->
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    if (continuation.isActive) continuation.resume(true)
                }
                override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    if (continuation.isActive) continuation.resume(false)
                }
            }, mainHandler)
            if (!accepted && continuation.isActive) continuation.resume(false)
        }
        return dispatched && rootInActiveWindow?.packageName?.toString() == foreground
    }

    /** Deny screen inspection and UI automation for known banking/payment apps. */
    private fun isFinancialOrPaymentPackage(packageName: String): Boolean {
        val p = packageName.lowercase(java.util.Locale.ROOT)
        val exact = setOf(
            "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user",
            "in.org.npci.upiapp", "com.sbi.SBIFreedom", "com.sbi.lotusintouch",
            "com.sbi.SBAnywhere", "com.axis.mobile", "com.axis.mobilebanking",
            "com.icicibank.imobile", "com.icici.bank.imobile", "com.hdfcbank.hdfcnow",
            "com.hdfcbank.mobilebanking", "com.kotak811", "com.kotak.bank.mobile",
            "com.bob.bobworld", "com.unionbank.mbanking", "com.pnb.pnbone",
            "com.canara.mobility", "com.idbi.mpassbook", "com.indusind.mobile",
            "com.yesbank.mobile", "com.federalbank.mobile", "com.rblbank.mobank",
            "com.bandhan.bank", "com.payzapp",
        )
        return p in exact.map { it.lowercase(java.util.Locale.ROOT) } || listOf(
            "banking", "mobilebank", "netbank", "upi", "wallet", "payment",
            "paytm", "phonepe", "gpay", "googlepay", "bhim", "cred",
        ).any { p.contains(it) }
    }

    /** Click only one uniquely matching, non-destructive visible control in a third-party app. */
    fun clickUniqueVisibleAppControl(label: String): Boolean {
        val query = label.trim()
        if (query.isBlank() || query.length > 100) return false
        val root = rootInActiveWindow ?: return false
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName ||
            foreground in setOf("com.android.settings", "com.android.systemui", "com.android.permissioncontroller", "com.google.android.permissioncontroller")) return false
        val blocked = listOf("send", "submit", "delete", "remove", "purchase", "buy", "pay", "payment", "transfer", "logout", "log out", "call", "message", "post", "share", "confirm", "otp", "password", "भेज", "हटाएं", "भुगतान", "खरीद", "कॉल", "पासवर्ड", "ओटीपी")
        if (blocked.any { query.contains(it, ignoreCase = true) }) return false
        fun norm(s: CharSequence?) = s?.toString()?.trim()?.lowercase(java.util.Locale.ROOT)?.replace(Regex("\\s+"), " ").orEmpty()
        val wanted = norm(query)
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 22 || !node.isVisibleToUser || !node.isEnabled) return
            val text = norm(node.text).ifBlank { norm(node.contentDescription) }
            if (node.isClickable && text == wanted) matches += node
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        if (matches.size != 1 || rootInActiveWindow?.packageName?.toString() != foreground) return false
        return matches.single().performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Toggle one uniquely labelled switch and return the observed resulting state. */
    fun setUniqueVisibleAppToggle(label: String, enabled: Boolean): Boolean? {
        val query = label.trim()
        if (query.isBlank() || query.length > 100) return null
        val root = rootInActiveWindow ?: return null
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName ||
            foreground in setOf("com.android.settings", "com.android.systemui", "com.android.permissioncontroller", "com.google.android.permissioncontroller")) return null
        fun norm(s: CharSequence?) = s?.toString()?.trim()?.lowercase(java.util.Locale.ROOT)?.replace(Regex("[^\\p{L}\\p{N}]"), "").orEmpty()
        val wanted = norm(query)
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 22 || !node.isVisibleToUser || !node.isEnabled) return
            val cls = node.className?.toString().orEmpty()
            val toggle = node.isCheckable || cls.contains("Switch", true) || cls.contains("CompoundButton", true)
            val parent = node.parent
            val labels = listOf(norm(node.text), norm(node.contentDescription), norm(parent?.text), norm(parent?.contentDescription))
            if (toggle && labels.any { it == wanted }) matches += node
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        if (matches.size != 1 || rootInActiveWindow?.packageName?.toString() != foreground) return null
        val node = matches.single()
        if (!node.refresh() || !node.isCheckable || !node.isEnabled) return null
        if (node.isChecked != enabled && !node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return null
        return node.isChecked.takeIf { rootInActiveWindow?.packageName?.toString() == foreground }
    }

    fun clickOnText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(query)
        for (node in matches) {
            if (clickNodeOrParent(node)) {
                recordMacroStep("click_text", query)
                return true
            }
        }
        return false
    }

    /**
     * Selects a visible YouTube search result only when its title substantially
     * matches the spoken query. It never blindly taps the first unrelated row.
     */
    fun tapMatchingYouTubeResult(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.google.android.youtube") return false
        val stopWords = setOf(
            "youtube", "play", "song", "songs", "video", "music", "gana", "gaana",
            "gane", "gaane", "chalao", "bajao", "lagao", "sunao", "sunna",
            "ka", "ki", "ke", "ko", "par", "mera", "meri", "please",
            "चलाओ", "बजाओ", "गाना", "गाने", "सुनाओ", "पर", "का", "की", "के",
            "प्ले", "करो", "कर", "दो", "मेरा", "मेरी",
        )
        val tokens = query.lowercase(java.util.Locale.ROOT)
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.length > 1 && it !in stopWords }
            .distinct()
        if (tokens.isEmpty()) return false

        data class Candidate(val node: AccessibilityNodeInfo, val score: Int, val length: Int)
        val candidates = mutableListOf<Candidate>()
        fun subtreeText(node: AccessibilityNodeInfo): String {
            val parts = mutableListOf<String>()
            fun collect(current: AccessibilityNodeInfo) {
                if (!current.isVisibleToUser) return
                current.text?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
                current.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
                for (index in 0 until current.childCount) {
                    current.getChild(index)?.let(::collect)
                }
            }
            collect(node)
            return parts.joinToString(" ").lowercase(java.util.Locale.ROOT)
        }
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isClickable && node.isEnabled) {
                val label = subtreeText(node)
                if (label.isNotBlank()) {
                    val score = tokens.count { label.contains(it) }
                    if (score > 0) candidates += Candidate(node, score, label.length)
                }
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::visit)
            }
        }
        visit(root)
        val minimumScore = if (tokens.size == 1) 1 else maxOf(2, kotlin.math.ceil(tokens.size * 0.6).toInt())
        val best = candidates
            .filter { it.score >= minimumScore }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.length })
            .firstOrNull() ?: return false
        return best.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /**
     * On a YouTube watch page, taps Play only when an explicit paused-player
     * control is exposed. If Pause is exposed, playback is already running.
     * It never taps Play on the search-results screen.
     */
    fun startYouTubePlaybackIfPaused(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.google.android.youtube") return false

        val labels = mutableListOf<String>()
        fun collect(node: AccessibilityNodeInfo) {
            listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().map { it.trim().lowercase() }
                .filter { it.isNotBlank() }.forEach(labels::add)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::collect)
            }
        }
        collect(root)

        val hasWatchPage = labels.any { label ->
            label == "comments" || label.contains("comments") ||
                label == "subscribe" || label.contains("subscribe") ||
                label == "description" || label.contains("share") ||
                label.contains("टिप्पण") || label.contains("सदस्यता") ||
                label.contains("विवरण") || label.contains("शेयर") ||
                label.contains("कमेन्ट") || label.contains("कमेंट")
        }
        if (!hasWatchPage) return false
        if (labels.any { it == "pause" || it == "pause video" || it == "pause playback" ||
                it.contains("वीडियो रोक") || it == "रोकें" || it == "रोकिये" || it == "पॉज़" }) return true

        fun findPlayControl(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().joinToString(" ").trim().lowercase()
            val isPlay = label == "play" || label == "play video" ||
                label == "चलाएं" || label == "चलाएँ" || label == "वीडियो चलाएं" ||
                label == "वीडियो चलाएँ" || label == "प्ले" || label == "चलाएं वीडियो" ||
                label == "वीडियो चलाने के लिए टैप करें"
            if (isPlay && node.isVisibleToUser && node.isEnabled) return node
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                findPlayControl(child)?.let { return it }
            }
            return null
        }
        val play = findPlayControl(root) ?: return false
        return clickNodeOrParent(play)
    }
    /**
     * Returns true only when the foreground YouTube watch page exposes a Pause
     * control, which is the accessibility signal that playback is active.
     */
    fun isYouTubePlaybackActive(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.google.android.youtube") return false
        val labels = mutableListOf<String>()
        fun collect(node: AccessibilityNodeInfo) {
            listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().map { it.trim().lowercase() }
                .filter { it.isNotBlank() }.forEach(labels::add)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::collect)
            }
        }
        collect(root)
        val hasWatchPage = labels.any { label ->
            label == "comments" || label.contains("comments") ||
                label == "subscribe" || label.contains("subscribe") ||
                label == "description" || label.contains("share") ||
                label.contains("टिप्पण") || label.contains("सदस्यता") ||
                label.contains("विवरण") || label.contains("शेयर") ||
                label.contains("कमेन्ट") || label.contains("कमेंट")
        }
        if (!hasWatchPage) return false
        return labels.any { label ->
            label == "pause" || label == "pause video" || label == "pause playback" ||
                label.contains("वीडियो रोक") || label == "रोकें" ||
                label == "रोकिये" || label == "पॉज़"
        }
    }

    /**
     * Performs one fail-closed Send tap only after revalidating the exact
     * visible composer, WhatsApp foreground, security gates and unique Send control.
     * A UI event or ambiguous control invalidates the attempt; this method never retries.
     */
    fun tapWhatsAppSendForExactMessage(expectedMessage: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val packageName = root.packageName?.toString().orEmpty()
        if (packageName !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        if (hasWhatsAppUserActionGate()) return false
        val expected = expectedMessage.trim()
        if (expected.isEmpty()) return false
        val startVersion = whatsappUiEventVersion

        fun normalizedMessage(value: CharSequence?): String =
            value?.toString()?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()

        val composers = mutableListOf<AccessibilityNodeInfo>()
        fun collectComposers(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword &&
                normalizedMessage(node.text) == normalizedMessage(expected)
            ) composers += node
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::collectComposers)
            }
        }
        collectComposers(root)
        if (composers.size != 1 || whatsappUiEventVersion != startVersion) return false

        val sendButtons = mutableListOf<AccessibilityNodeInfo>()
        fun collectSendButtons(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isClickable && !node.isEditable) {
                val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                    .filterNotNull().joinToString(" ").trim().lowercase()
                val resourceId = node.viewIdResourceName.orEmpty().substringAfterLast("/")
                val isSendLabel = label in setOf("send", "भेजें", "भेजो") ||
                    label.contains("send message") || label.contains("संदेश भेजें")
                val isSendIcon = resourceId.equals("send", ignoreCase = true) ||
                    resourceId.equals("send_button", ignoreCase = true)
                if (isSendLabel || isSendIcon) sendButtons += node
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::collectSendButtons)
            }
        }
        collectSendButtons(root)
        if (sendButtons.size != 1 || whatsappUiEventVersion != startVersion) return false

        val currentRoot = rootInActiveWindow ?: return false
        if (currentRoot.packageName?.toString() != packageName ||
            whatsappUiEventVersion != startVersion
        ) return false
        val freshComposerCount = mutableListOf<AccessibilityNodeInfo>()
        fun verifyComposer(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword &&
                normalizedMessage(node.text) == normalizedMessage(expected)
            ) freshComposerCount += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(::verifyComposer)
        }
        verifyComposer(currentRoot)
        if (freshComposerCount.size != 1 || whatsappUiEventVersion != startVersion) return false

        val button = sendButtons.single()
        if (!button.refresh() || !button.isVisibleToUser || !button.isEnabled ||
            !button.isClickable || whatsappUiEventVersion != startVersion
        ) return false
        return button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Taps one unambiguous, currently visible WhatsApp voice-call control in the verified chat. */
    fun tapUniqueWhatsAppVoiceCallControl(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b") || hasWhatsAppUserActionGate()) return false
        val startVersion = whatsappUiEventVersion
        val labels = setOf("voice call", "audio call", "वॉइस कॉल", "ऑडियो कॉल")
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().map { it.trim().lowercase(java.util.Locale.ROOT) }
            val id = node.viewIdResourceName.orEmpty().substringAfterLast("/").lowercase(java.util.Locale.ROOT)
            if (node.isEnabled && (label.any { it in labels } || id in setOf("menuitem_voice_call", "voice_call"))) {
                val clickable = if (node.isClickable) node else node.parent?.takeIf { it.isVisibleToUser && it.isEnabled && it.isClickable }
                if (clickable != null) matches += clickable
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        val unique = matches.distinctBy { node ->
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            node.viewIdResourceName.orEmpty() + "|" + node.className + "|" + bounds.toShortString()
        }
        if (unique.size != 1 || whatsappUiEventVersion != startVersion) return false
        val target = unique.single()
        if (!target.refresh() || !target.isVisibleToUser || !target.isEnabled || !target.isClickable) return false
        if (rootInActiveWindow?.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Confirms WhatsApp has switched to a visible in-call screen; a button tap alone is not success. */
    fun isWhatsAppVoiceCallScreenVisible(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val labels = mutableSetOf<String>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser || labels.size > 120) return
            listOf(node.text?.toString(), node.contentDescription?.toString()).filterNotNull()
                .map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotBlank() }.forEach(labels::add)
            for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        val callIndicators = setOf("end call", "hang up", "calling", "ringing", "call in progress", "कॉल समाप्त", "कॉल काटें", "कॉल जारी है")
        return labels.any { it in callIndicators } &&
            rootInActiveWindow?.packageName?.toString() in setOf("com.whatsapp", "com.whatsapp.w4b")
    }
    /** Fresh chat-screen probe; true only when the foreground WhatsApp conversation exposes its compose field. */
    fun isWhatsAppChatOpen(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b") || hasWhatsAppUserActionGate()) return false
        var found = false
        fun visit(node: AccessibilityNodeInfo) {
            if (found) return
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword) {
                val label = listOfNotNull(node.hintText?.toString(), node.contentDescription?.toString()).joinToString(" ").lowercase()
                val id = node.viewIdResourceName.orEmpty().lowercase()
                if (label.contains("message") || label.contains("संदेश") || id.contains("entry") || id.contains("compose")) found = true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        return found && rootInActiveWindow?.packageName?.toString() in setOf("com.whatsapp", "com.whatsapp.w4b")
    }

    /** Focuses the unique visible WhatsApp message composer without reading its current contents. */
    fun focusWhatsAppComposer(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b") || hasWhatsAppUserActionGate()) return false
        val startVersion = whatsappUiEventVersion
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword) {
                val label = listOfNotNull(node.hintText?.toString(), node.contentDescription?.toString()).joinToString(" ").lowercase()
                val id = node.viewIdResourceName.orEmpty().lowercase()
                if (label.contains("message") || label.contains("संदेश") || id.contains("entry") || id.contains("compose")) candidates += node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        val preferred = candidates.filter { node ->
            val id = node.viewIdResourceName.orEmpty().lowercase()
            id.contains("entry") || id.contains("compose")
        }.ifEmpty { candidates }
        val node = preferred.distinctBy { it.viewIdResourceName.orEmpty() + "|" + it.className + "|" + it.hintText }.singleOrNull()
            ?: return false
        if (whatsappUiEventVersion != startVersion || !node.refresh() || !node.isVisibleToUser || !node.isEnabled || node.isPassword) return false
        // Some WhatsApp builds only open the IME after a click; focus alone can report success
        // while leaving the keyboard hidden and the next ACTION_SET_TEXT ineffective.
        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val focused = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val freshRoot = rootInActiveWindow ?: return false
        if (freshRoot.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val freshNode = preferred.firstOrNull { it.refresh() && it.isVisibleToUser && it.isEnabled && !it.isPassword }
        return (clicked || focused) && freshNode?.isFocused == true
    }

    /** Wait-loop probe: confirm only the exact dictated text is in the WhatsApp composer. */
    fun isWhatsAppComposerReadyForExactMessage(expectedMessage: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b") || hasWhatsAppUserActionGate()) return false
        val expected = expectedMessage.replace(Regex("""\s+"""), " ").trim()
        if (expected.isBlank()) return false
        var matches = 0
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword &&
                node.text?.toString()?.replace(Regex("""\s+"""), " ")?.trim() == expected
            ) matches++
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
        return matches == 1 && rootInActiveWindow?.packageName?.toString()?.let { it == "com.whatsapp" || it == "com.whatsapp.w4b" } == true
    }

    /** Confirms the exact text appears as a non-editable chat item after the composer cleared. */
    fun verifyVisibleWhatsAppMessage(expectedMessage: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val expected = expectedMessage.replace(Regex("""\s+"""), " ").trim()
        if (expected.isBlank()) return false
        var composerStillContainsMessage = false
        var visibleMessageBubbleCount = 0
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.replace(Regex("""\s+"""), " ")?.trim()
                if (node.isEditable && !node.isPassword && text == expected) composerStillContainsMessage = true
                if (!node.isEditable && text == expected) visibleMessageBubbleCount++
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
        return !composerStillContainsMessage && visibleMessageBubbleCount == 1 &&
            rootInActiveWindow?.packageName?.toString()?.let { it == "com.whatsapp" || it == "com.whatsapp.w4b" } == true
    }

    /**
     * Reads only text exposed by the currently foreground WhatsApp conversation.
     * It is returned to the caller for immediate speech and is never persisted here.
     */
    fun readVisibleWhatsAppChat(maxMessages: Int = 3): String? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return null
        var hasComposer = false
        fun findComposer(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEditable && !node.isPassword) hasComposer = true
            for (i in 0 until node.childCount) node.getChild(i)?.let(::findComposer)
        }
        findComposer(root)
        if (!hasComposer) return null // Do not read the chat list, search screen, or login screens.
        val lines = linkedSetOf<String>()
        fun collect(node: AccessibilityNodeInfo) {
            if (!node.isVisibleToUser) return
            if (!node.isEditable) {
                node.text?.toString()?.trim()?.takeIf { it.isNotBlank() && it.length <= 1200 }?.let(lines::add)
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::collect)
        }
        collect(root)
        val excluded = setOf(
            "WhatsApp", "More options", "Video call", "Voice call", "Message",
            "Type a message", "Search", "Back", "Attach", "Camera", "Emoji",
        )
        val filtered = lines.filterNot { value ->
            value in excluded || value.startsWith("You are now an admin", true)
        }
        return filtered.takeLast(maxMessages.coerceIn(1, 10)).joinToString("\n").take(2400).ifBlank { null }
    }

    /** Opens the overflow menu only in the foreground WhatsApp app. */
    fun openWhatsAppOverflowMenu(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val startVersion = whatsappUiEventVersion
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun find(node: AccessibilityNodeInfo) {
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().joinToString(" ").trim().lowercase()
            val id = node.viewIdResourceName.orEmpty().substringAfterLast("/")
            if (node.isVisibleToUser && node.isEnabled &&
                (id.contains("menuitem_overflow", true) || id == "overflow" ||
                    label in setOf("more options", "अधिक विकल्प", "और विकल्प"))
            ) matches += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::find)
        }
        find(root)
        val node = matches.singleOrNull() ?: return false
        if (whatsappUiEventVersion != startVersion || !node.refresh() || !node.isVisibleToUser || !node.isEnabled) return false
        return clickNodeOrParent(node)
    }

    /**
     * Clicks a visible WhatsApp menu item only when its label matches the requested
     * action. This deliberately fails closed when the current WhatsApp version uses
     * a different label or does not expose that action on the current screen.
     */
    fun clickVisibleWhatsAppMenuAction(action: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val labels = when (action) {
            "mute" -> setOf("mute notifications", "mute", "सूचनाएं म्यूट करें", "म्यूट करें")
            "unmute" -> setOf("unmute notifications", "unmute", "सूचनाएं अनम्यूट करें", "अनम्यूट करें")
            "mark_read" -> setOf("mark as read", "mark read", "पढ़ा हुआ चिह्नित करें", "पढ़ा हुआ मार्क करें")
            else -> return false
        }
        val startVersion = whatsappUiEventVersion
        val matches = mutableListOf<AccessibilityNodeInfo>()
        fun find(node: AccessibilityNodeInfo) {
            val text = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().joinToString(" ").trim().lowercase()
            if (node.isVisibleToUser && node.isEnabled && labels.any { text == it }) matches += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::find)
        }
        find(root)
        val item = matches.singleOrNull() ?: return false
        if (whatsappUiEventVersion != startVersion || !item.refresh() || !item.isVisibleToUser || !item.isEnabled) return false
        return clickNodeOrParent(item)
    }

    /**
     * Long-presses one exact visible chat row, then lets the caller inspect the
     * resulting menu for a Mark as read action. Ambiguous/partial name matches fail.
     */
    fun hasWhatsAppUserActionGate(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        var blocked = false
        fun inspect(node: AccessibilityNodeInfo) {
            if (blocked) return
            val label = listOf(node.text?.toString(), node.contentDescription?.toString(), node.hintText?.toString())
                .filterNotNull().joinToString(" ").lowercase()
            val warning = listOf(
                "verify your phone number", "enter code", "two-step verification",
                "restore from backup", "report spam", "account may be at risk",
                "verification code", "phone number", "enter your pin",
                "फोन नंबर सत्यापित", "कोड दर्ज", "पिन दर्ज", "बैकअप बहाल",
            ).any { label.contains(it) }
            if (node.isPassword || warning) blocked = true
            for (i in 0 until node.childCount) node.getChild(i)?.let(::inspect)
        }
        inspect(root)
        return blocked
    }

    fun selectExactWhatsAppChatRowForMenu(target: String): Boolean {
        val expected = target.trim().replace(Regex("""\s+"""), " ").lowercase()
        if (expected.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val startVersion = whatsappUiEventVersion
        val rows = linkedMapOf<String, AccessibilityNodeInfo>()
        fun find(node: AccessibilityNodeInfo) {
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().joinToString("\n").trim()
            if (node.isVisibleToUser && WhatsAppSelectors.matchesExactContactLabel(label, target)) {
                var row: AccessibilityNodeInfo? = node
                var depth = 0
                while (row != null && depth < 5 && !(row.isVisibleToUser && row.isEnabled && row.isLongClickable)) {
                    row = row.parent
                    depth++
                }
                if (row != null && row.isVisibleToUser && row.isEnabled && row.isLongClickable) {
                    val bounds = Rect()
                    row.getBoundsInScreen(bounds)
                    val key = "${bounds.left}:${bounds.top}:${bounds.right}:${bounds.bottom}"
                    rows.putIfAbsent(key, row)
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::find)
        }
        find(root)
        if (rows.size != 1 || whatsappUiEventVersion != startVersion) return false
        val row = rows.values.single()
        if (whatsappUiEventVersion != startVersion || !row.refresh() ||
            !row.isVisibleToUser || !row.isEnabled || !row.isLongClickable
        ) return false
        return row.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
    }

    fun focusWhatsAppSearchField(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val startVersion = whatsappUiEventVersion
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled) {
                val label = listOf(node.text?.toString(), node.contentDescription?.toString(), node.hintText?.toString())
                    .filterNotNull().joinToString(" ").lowercase()
                val id = node.viewIdResourceName.orEmpty().substringAfterLast("/")
                if (id.contains("search", true) || label == "search" || label.contains("search chats") ||
                    label == "खोजें" || label.contains("चैट खोजें")) candidates += node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        val editableCandidates = candidates.filter { it.isEditable }
        val preferred = if (editableCandidates.isNotEmpty()) editableCandidates else candidates
        val ranked = preferred.map { node ->
            val rank = when {
                node.viewIdResourceName.orEmpty().contains("search", true) -> 0
                node.isEditable -> 1
                node.isClickable -> 2
                else -> 3
            }
            node to rank
        }
        val bestRank = ranked.minOfOrNull { it.second } ?: return false
        val node = ranked.filter { it.second == bestRank }
            .map { it.first }
            .distinctBy { it.viewIdResourceName.orEmpty() + "|" + it.className + "|" + it.text }
            .singleOrNull() ?: return false
        if (whatsappUiEventVersion != startVersion || !node.refresh() || !node.isVisibleToUser || !node.isEnabled) return false
        return if (node.isEditable) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        else clickNodeOrParent(node)
    }

    /** Called after the search field was focused and the UI had time to settle. */
    fun typeWhatsAppSearchQuery(query: String): Boolean {
        val safeQuery = query.trim().take(100)
        if (safeQuery.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        val packageName = root.packageName?.toString().orEmpty()
        if (packageName !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val startVersion = whatsappUiEventVersion
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isEditable && !node.isPassword) {
                val label = listOfNotNull(node.hintText?.toString(), node.viewIdResourceName)
                    .filter { it.isNotBlank() }.joinToString(" ").lowercase()
                if (label.contains("search") || label.contains("खोज")) candidates += node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        val preferred = candidates.filter { it.viewIdResourceName.orEmpty().contains("search", true) }
            .ifEmpty { candidates }
        val node = preferred.distinctBy { it.viewIdResourceName.orEmpty() + "|" + it.className + "|" + it.hintText }
            .singleOrNull() ?: return false
        if (whatsappUiEventVersion != startVersion || !node.refresh() ||
            !node.isVisibleToUser || !node.isEnabled || !node.isEditable || node.isPassword
        ) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, safeQuery)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        val freshRoot = rootInActiveWindow ?: return false
        if (freshRoot.packageName?.toString() != packageName) return false
        var exactVisibleQueryCount = 0
        fun verify(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEditable && !node.isPassword &&
                node.text?.toString()?.trim() == safeQuery
            ) exactVisibleQueryCount++
            for (i in 0 until node.childCount) node.getChild(i)?.let(::verify)
        }
        verify(freshRoot)
        return exactVisibleQueryCount == 1
    }

    /** Opens only one exact visible result after a fresh tree capture; ambiguity fails closed. */
    fun openExactWhatsAppSearchResult(target: String): Boolean {
        val expected = target.trim().replace(Regex("""\s+"""), " ").lowercase()
        if (expected.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false
        val startVersion = whatsappUiEventVersion
        // Several nested TextView/container nodes may expose the same contact label.
        // Collapse them to their nearest clickable row, but keep distinct rows ambiguous.
        val rows = linkedMapOf<String, AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            val text = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNotNull().joinToString("\n").trim()
            if (node.isVisibleToUser && WhatsAppSelectors.matchesExactContactLabel(text, target)) {
                var row: AccessibilityNodeInfo? = node
                var depth = 0
                while (row != null && depth < 6 && !(row.isVisibleToUser && row.isEnabled && row.isClickable)) {
                    row = row.parent
                    depth++
                }
                if (row != null && row.isVisibleToUser && row.isEnabled && row.isClickable) {
                    val bounds = Rect()
                    row.getBoundsInScreen(bounds)
                    val key = "${bounds.left}:${bounds.top}:${bounds.right}:${bounds.bottom}"
                    rows.putIfAbsent(key, row)
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        if (rows.size != 1 || whatsappUiEventVersion != startVersion) return false
        val row = rows.values.single()
        if (whatsappUiEventVersion != startVersion || !row.refresh() ||
            !row.isVisibleToUser || !row.isEnabled || !row.isClickable
        ) return false
        return row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    fun isWhatsAppForeground(): Boolean =
        rootInActiveWindow?.packageName?.toString() in setOf("com.whatsapp", "com.whatsapp.w4b")

    /**
     * Returns a fresh, bounded snapshot of the currently visible Instagram/Facebook UI.
     * No node references are retained between calls, so navigation cannot reuse stale nodes.
     */
    fun readVisibleSocialScreen(): String? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() !in SOCIAL_MEDIA_PACKAGES) return null
        val lines = linkedSetOf<String>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || lines.size >= 180 || !node.isVisibleToUser) return
            val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
                .map { it.orEmpty().trim() }
                .firstOrNull { it.isNotBlank() }
            if (!label.isNullOrBlank()) lines += label.take(180)
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return lines.joinToString("\n").take(6_000).ifBlank { null }
    }

    /**
     * Performs only a narrowly allow-listed Like action on the current social app screen.
     * It requires one unambiguous visible Like control and refuses login/verification gates.
     * Sending DMs and publishing posts are deliberately not exposed through this primitive.
     */
    fun likeVisibleSocialPost(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in SOCIAL_MEDIA_PACKAGES) return false
        if (hasSocialAuthenticationGate(root)) return false

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
                .map { it.orEmpty().trim().lowercase(java.util.Locale.ROOT) }
                .firstOrNull { it.isNotBlank() }
            if (label in SOCIAL_LIKE_LABELS && node.isEnabled && (node.isClickable || node.parent?.isClickable == true)) {
                candidates += node
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        // Ambiguous screens are a hard stop; never choose the first of several Like buttons.
        if (candidates.size != 1) return false
        val candidate = candidates.single()
        if (!candidate.refresh() || !candidate.isVisibleToUser || !candidate.isEnabled) return false
        // Re-check the foreground package immediately before acting; the tree may have changed.
        if (rootInActiveWindow?.packageName?.toString() != root.packageName?.toString()) return false
        return clickNodeOrParent(candidate)
    }

    /**
     * Re-reads the live foreground social UI after a Like click.
     * true = one explicit Unlike control (liked), false = one explicit Like control (not liked),
     * null = state cannot be established safely. It never guesses from the click result.
     */
    fun verifyVisibleSocialLikeState(): Boolean? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() !in SOCIAL_MEDIA_PACKAGES || hasSocialAuthenticationGate(root)) return null
        val likeCount = mutableListOf<String>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
                .map { it.orEmpty().trim().lowercase(java.util.Locale.ROOT) }
                .firstOrNull { it.isNotBlank() }
            if (node.isEnabled && (node.isClickable || node.parent?.isClickable == true)) {
                when (label) {
                    in SOCIAL_UNLIKE_LABELS -> likeCount += "unlike"
                    in SOCIAL_LIKE_LABELS -> likeCount += "like"
                }
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        if (rootInActiveWindow?.packageName?.toString() != root.packageName?.toString()) return null
        return when {
            likeCount.size != 1 -> null
            likeCount.single() == "unlike" -> true
            else -> false
        }
    }

    private fun hasSocialAuthenticationGate(root: AccessibilityNodeInfo): Boolean {
        var blocked = false
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (blocked || depth > 20 || !node.isVisibleToUser) return
            if (node.isPassword) {
                blocked = true
                return
            }
            val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
                .map { it.orEmpty().lowercase(java.util.Locale.ROOT) }
                .firstOrNull { it.isNotBlank() }.orEmpty()
            if (label in SOCIAL_AUTH_GATE_LABELS) {
                blocked = true
                return
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return blocked
    }

    /**
     * Accepts only one exact recipient label in the current Instagram/Facebook screen.
     * It never searches or selects approximate profile matches.
     */
    fun isExactSocialRecipientVisible(target: String): Boolean {
        val cleanTarget = target.trim()
        if (cleanTarget.isEmpty() || cleanTarget.length > 80) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in SOCIAL_MEDIA_PACKAGES || hasSocialAuthenticationGate(root)) return false
        var exact = 0
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser || exact > 1) return
            val labels = listOf(node.text?.toString(), node.contentDescription?.toString())
            if (labels.any { it?.trim()?.equals(cleanTarget, ignoreCase = true) == true }) exact++
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return exact == 1 && rootInActiveWindow?.packageName?.toString() == root.packageName?.toString()
    }

    /**
     * Types the exact message and taps one unique visible Send control.
     * Caller must not retry if the result is ambiguous.
     */
    fun sendVisibleSocialMessage(target: String, message: String): Boolean {
        val cleanTarget = target.trim()
        if (message.isBlank() || message.length > 2000 || !isExactSocialRecipientVisible(cleanTarget)) return false
        val rootBefore = rootInActiveWindow ?: return false
        var duplicateAlreadyVisible = false
        fun findExisting(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || duplicateAlreadyVisible || !node.isVisibleToUser) return
            if (node.text?.toString()?.trim() == message || node.contentDescription?.toString()?.trim() == message) {
                duplicateAlreadyVisible = true
                return
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                findExisting(child, depth + 1)
            }
        }
        findExisting(rootBefore, 0)
        if (duplicateAlreadyVisible) return false

        val editable = findEditableNode(rootBefore) ?: return false
        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
        }
        if (!editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)) return false

        val freshRoot = rootInActiveWindow ?: return false
        if (freshRoot.packageName?.toString() != rootBefore.packageName?.toString() ||
            !isExactSocialRecipientVisible(cleanTarget)
        ) return false
        val freshEditable = findEditableNode(freshRoot) ?: return false
        if (freshEditable.text?.toString() != message) return false

        val sendLabels = setOf("send", "send message", "भेजें", "भेजो")
        val sendNodes = mutableListOf<AccessibilityNodeInfo>()
        fun collectSend(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser) return
            val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
                .map { it.orEmpty().trim().lowercase(java.util.Locale.ROOT) }
                .firstOrNull { it.isNotBlank() }
            if (label in sendLabels && node.isEnabled && (node.isClickable || node.parent?.isClickable == true)) {
                sendNodes += node
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                collectSend(child, depth + 1)
            }
        }
        collectSend(freshRoot, 0)
        if (sendNodes.size != 1 || rootInActiveWindow?.packageName?.toString() != rootBefore.packageName?.toString()) return false
        val sendNode = sendNodes.single()
        if (!sendNode.refresh() || !sendNode.isVisibleToUser || !sendNode.isEnabled) return false
        return clickNodeOrParent(sendNode)
    }

    fun verifyVisibleSocialMessage(target: String, message: String): Boolean {
        if (!isExactSocialRecipientVisible(target)) return false
        val root = rootInActiveWindow ?: return false
        var matches = 0
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || !node.isVisibleToUser || matches > 1) return
            if (node.text?.toString()?.trim() == message || node.contentDescription?.toString()?.trim() == message) matches++
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return matches == 1 && rootInActiveWindow?.packageName?.toString() == root.packageName?.toString()
    }

    /**
     * Types only user-provided text into the currently focused, non-password field
     * of a non-financial app. It never reads or returns the field's existing value.
     */
    fun typeTextIntoFocusedSafeField(text: String): Boolean {
        if (text.isBlank() || text.length > 1000) return false
        if (Regex("""(?i)\b(password|passcode|otp|one[- ]?time\s*password|verification\s*code|upi\s*pin|cvv|cvc|card\s*number|account\s*number|ifsc)\b""").containsMatchIn(text)) return false
        if (Regex("""(?i)(पासवर्ड|पिन|ओटीपी|सत्यापन कोड|सीवीवी|बैंक खाता|खाता संख्या|यूपीआई)""").containsMatchIn(text)) return false

        val root = rootInActiveWindow ?: return false
        val foreground = root.packageName?.toString().orEmpty()
        if (foreground.isBlank() || foreground == packageName || isFinancialOrPaymentPackage(foreground)) return false

        val sensitiveLabels = listOf(
            Regex("""(?i)\b(password|passcode|otp|verification|security\s*code|upi\s*pin|cvv|cvc|card\s*number|account\s*number|banking)\b"""),
            Regex("""(?i)(पासवर्ड|पिन|ओटीपी|सत्यापन|सुरक्षा कोड|सीवीवी|बैंक खाता|यूपीआई)"""),
        )
        var blockedScreen = false
        var focused: AccessibilityNodeInfo? = null
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || blockedScreen) return
            if (!node.isEditable && node.isVisibleToUser) {
                val labels = listOfNotNull(
                    node.text?.toString(),
                    node.contentDescription?.toString(),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null,
                )
                if (labels.any { value -> sensitiveLabels.any { it.containsMatchIn(value) } }) {
                    blockedScreen = true
                    return
                }
            }
            if (node.isEditable && node.isFocused) {
                focused = node
                return
            }
            for (index in 0 until node.childCount) {
                val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                visit(child, depth + 1)
                if (focused != null || blockedScreen) return
            }
        }
        visit(root, 0)
        if (blockedScreen || focused == null) return false
        val editable = focused ?: return false
        if (!editable.isVisibleToUser || !editable.isEnabled || !editable.isEditable || editable.isPassword) return false
        val fieldLabels = listOfNotNull(
            editable.contentDescription?.toString(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) editable.hintText?.toString() else null,
        )
        if (fieldLabels.any { value -> sensitiveLabels.any { it.containsMatchIn(value) } }) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) &&
            rootInActiveWindow?.packageName?.toString() == foreground
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val editable = findEditableNode(root) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollDown(): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollables = findScrollableNodes(root)
        val actionWorked = scrollables.asReversed().any {
            runCatching { it.refresh() && it.isVisibleToUser && it.isEnabled &&
                it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }.getOrDefault(false)
        }
        val success = actionWorked || dispatchDirectionalSwipe("up")
        if (success) recordMacroStep("scroll_down")
        return success
    }

    fun scrollUp(): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollables = findScrollableNodes(root)
        val actionWorked = scrollables.asReversed().any {
            runCatching { it.refresh() && it.isVisibleToUser && it.isEnabled &&
                it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) }.getOrDefault(false)
        }
        val success = actionWorked || dispatchDirectionalSwipe("down")
        if (success) recordMacroStep("scroll_up")
        return success
    }

    fun swipeLeft(): Boolean {
        val success = dispatchDirectionalSwipe("left")
        if (success) recordMacroStep("swipe_left")
        return success
    }

    fun swipeRight(): Boolean {
        val success = dispatchDirectionalSwipe("right")
        if (success) recordMacroStep("swipe_right")
        return success
    }

    /** Dispatches a real touch gesture through Android AccessibilityService. */
    private fun dispatchDirectionalSwipe(direction: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        if (width < 2f || height < 2f) return false
        val centerX = width * 0.5f
        val centerY = height * 0.52f
        val insetX = width * 0.18f
        val insetY = height * 0.18f
        val startX: Float
        val startY: Float
        val endX: Float
        val endY: Float
        when (direction) {
            "up" -> { startX = centerX; startY = height * 0.78f; endX = centerX; endY = height * 0.28f }
            "down" -> { startX = centerX; startY = height * 0.28f; endX = centerX; endY = height * 0.78f }
            "left" -> { startX = width - insetX; startY = centerY; endX = insetX; endY = centerY }
            "right" -> { startX = insetX; startY = centerY; endX = width - insetX; endY = centerY }
            else -> return false
        }
        val path = android.graphics.Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 360L))
            .build()
        return runCatching { dispatchGesture(gesture, null, Handler(Looper.getMainLooper())) }.getOrDefault(false)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun findEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableNode(child)
            if (found != null) return found
        }
        if (node.isEditable) return node
        return null
    }

    private fun findScrollableNodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        fun visit(current: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || found.size >= 80) return
            if (current.isVisibleToUser && current.isEnabled && current.isScrollable) found += current
            for (index in 0 until minOf(current.childCount, 80)) {
                current.getChild(index)?.let { visit(it, depth + 1) }
            }
        }
        visit(node, 0)
        return found
    }

    companion object {
        @Volatile private var activeInstance: AccessibilityHelperService? = null
        fun readCurrentScreenText(): String? = runCatching { activeInstance?.readVisibleTextForUser() }.getOrNull()
        fun captureCurrentScreen(onComplete: (String?) -> Unit) {
            val service = activeInstance
            if (service == null) onComplete(null) else service.captureScreenToPrivateCache(onComplete)
        }

        private val SOCIAL_MEDIA_PACKAGES = setOf("com.instagram.android", "com.facebook.katana")
        private val SOCIAL_LIKE_LABELS = setOf("like")
        private val SOCIAL_UNLIKE_LABELS = setOf("unlike", "unlike post")
        private val SOCIAL_AUTH_GATE_LABELS = setOf(
            "log in", "login", "sign in", "password", "two-factor authentication",
            "enter security code", "confirm your identity", "verify your account",
            "captcha", "लॉग इन", "पासवर्ड", "सत्यापन कोड", "अपनी पहचान की पुष्टि करें",
        )
        private const val MACRO_PREFS = "myra_macro_automation_v1"
        private const val MACRO_ITEMS = "saved_macros"
        private const val MAX_SAVED_MACROS = 10
        private val SAFE_MACRO_ACTIONS = setOf("click_text", "scroll_down", "scroll_up", "back")
        private val _macroStatus = MutableStateFlow("Macro automation is idle.")
        val macroStatus: StateFlow<String> = _macroStatus

        @Volatile
        var instance: AccessibilityHelperService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val expected = ComponentName(context, AccessibilityHelperService::class.java).flattenToString()
            val shortExpected = ComponentName(context, AccessibilityHelperService::class.java).flattenToShortString()
            return enabledServices.split(':').any {
                it.equals(expected, ignoreCase = true) || it.equals(shortExpected, ignoreCase = true)
            }
        }
    }
}
