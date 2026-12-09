package com.myra.assistant.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.myra.assistant.model.NotificationSummary
import com.myra.assistant.model.OtpAlert
import com.myra.assistant.security.OtpSanitizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Notification Listener with strict local-only OTP detection.
 * OTP/password/PIN and financial-app notifications are discarded before being exposed to MYRA UI or storage.
 */
class MyraNotificationListenerService : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _ephemeralOtpAlert.value = null
        instance = this
        _isConnected.value = true
        // Notifications may already be active when Android rebinds the listener.
        // Seed the volatile WhatsApp preview cache without opening WhatsApp.
        runCatching { activeNotifications?.forEach(::processNotification) }
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        if (instance === this) instance = null
        // Notification previews are deliberately volatile. Drop them as soon as Android
        // disconnects the listener so stale message text is not retained in process memory.
        _ephemeralOtpAlert.value = null
        _recentNotifications.value = emptyList()
        _whatsappUnreadPreviews.value = emptyList()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        processNotification(sbn)
    }

    private fun activeNotificationSnapshot(): List<StatusBarNotification> =
        runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())

    private fun processNotification(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val combined = listOf(title, bigText.ifEmpty { text }).filter { it.isNotEmpty() }.joinToString(" — ")
        if (combined.isBlank()) return

        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(sbn.packageName)

        // Never expose OTP, password, PIN, CVV, or financial-app notifications.
        if (isFinancialOrPaymentPackage(sbn.packageName) || containsSecretNotification(combined)) {
            _ephemeralOtpAlert.value = null
            _recentNotifications.value = _recentNotifications.value.filterNot { it.key == sbn.key }
            _whatsappUnreadPreviews.value = _whatsappUnreadPreviews.value.filterNot { it.notificationKey == sbn.key }
            return
        }

        val summary = NotificationSummary(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = appLabel,
            title = title,
            text = text.ifEmpty { bigText },
            timestamp = sbn.postTime,
        )
        val current = _recentNotifications.value.filterNot { it.key == summary.key }
        _recentNotifications.value = (listOf(summary) + current).take(20)

        if (WhatsAppNotificationReader.supports(sbn.packageName)) {
            WhatsAppNotificationReader.fromNotification(sbn, summary)?.let { preview ->
                val existing = _whatsappUnreadPreviews.value.filterNot { it.notificationKey == preview.notificationKey }
                _whatsappUnreadPreviews.value = (listOf(preview) + existing).take(50)
            }
        }
    }

    private fun hasOneReplyAction(notification: Notification): Boolean =
        notification.actions.orEmpty().count { it.actionIntent != null && !it.remoteInputs.isNullOrEmpty() } == 1

    private fun containsSecretNotification(text: String): Boolean {
        val secretTerms = Regex(
            """(?i)\b(otp|one[- ]?time\s*password|verification\s*code|security\s*code|passcode|password|pin|upi\s*pin|cvv|cvc|mpin|authentication\s*code|login\s*code|account\s*number|card\s*number|ifsc)\b|ओटीपी|पासवर्ड|पासकोड|पिन|सीवीवी|सत्यापन कोड|सुरक्षा कोड|खाता संख्या|डेबिट कार्ड|क्रेडिट कार्ड|यूपीआई""",
        )
        return secretTerms.containsMatchIn(text) ||
            com.myra.assistant.security.OtpSanitizer.containsOtp(text)
    }

    private fun isFinancialOrPaymentPackage(packageName: String): Boolean {
        val p = packageName.lowercase(java.util.Locale.ROOT)
        return listOf(
            "bank", "banking", "mobilebank", "netbank", "upi", "wallet", "payment",
            "paytm", "phonepe", "gpay", "googlepay", "bhim", "cred",
        ).any { p.contains(it) } || p in setOf(
            "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user",
            "in.org.npci.upiapp", "com.sbi.SBIFreedom", "com.axis.mobile",
            "com.icicibank.imobile", "com.hdfcbank.hdfcnow", "com.kotak811",
            "com.bob.bobworld", "com.unionbank.mbanking", "com.pnb.pnbone",
            "com.canara.mobility", "com.idbi.mpassbook", "com.indusind.mobile",
            "com.yesbank.mobile", "com.federalbank.mobile", "com.rblbank.mobank",
            "com.bandhan.bank", "com.payzapp",
        ).map { it.lowercase(java.util.Locale.ROOT) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        _recentNotifications.value = _recentNotifications.value.filterNot { it.key == sbn.key }
        _whatsappUnreadPreviews.value = _whatsappUnreadPreviews.value.filterNot { it.notificationKey == sbn.key }
    }

    companion object {
        private const val OTP_TTL_MS = 60_000L

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _ephemeralOtpAlert = MutableStateFlow<OtpAlert?>(null)
        val ephemeralOtpAlert: StateFlow<OtpAlert?> = _ephemeralOtpAlert.asStateFlow()

        @Volatile private var instance: MyraNotificationListenerService? = null

        fun findReplyTarget(target: String): NotificationSummary? {
            val clean = target.trim()
            if (clean.isBlank()) return null
            val service = instance ?: return null
            val active = service.activeNotificationSnapshot()
            val matches = active.mapNotNull { sbn ->
                if (sbn.packageName == service.packageName || service.isFinancialOrPaymentPackage(sbn.packageName)) return@mapNotNull null
                val summary = _recentNotifications.value.firstOrNull { it.key == sbn.key } ?: return@mapNotNull null
                if (service.containsSecretNotification(listOf(summary.title, summary.text).joinToString(" ")) ||
                    !service.hasOneReplyAction(sbn.notification)
                ) return@mapNotNull null
                if (clean.equals(summary.appLabel, true) || clean.equals(summary.title, true)) summary else null
            }
            return matches.singleOrNull()
        }

        fun sendConfirmedReply(notificationKey: String, expectedPackage: String, expectedTitle: String, expectedTimestamp: Long, message: String): Boolean {
            val clean = message.trim()
            if (notificationKey.isBlank() || clean.isBlank() || clean.length > 1000) return false
            val service = instance ?: return false
            val sbn = service.activeNotificationSnapshot().firstOrNull { it.key == notificationKey } ?: return false
            if (sbn.packageName == service.packageName || service.isFinancialOrPaymentPackage(sbn.packageName)) return false
            val summary = _recentNotifications.value.firstOrNull { it.key == notificationKey } ?: return false
            if (summary.packageName != expectedPackage || summary.title != expectedTitle || summary.timestamp != expectedTimestamp) return false
            if (service.containsSecretNotification(listOf(summary.title, summary.text, clean).joinToString(" "))) return false
            val actions = sbn.notification.actions.orEmpty().filter { action ->
                action.actionIntent != null && !action.remoteInputs.isNullOrEmpty()
            }
            if (actions.size != 1) return false
            val action = actions.single()
            val remoteInputs = action.remoteInputs ?: return false
            if (remoteInputs.isEmpty() || remoteInputs.any { it.resultKey.isBlank() }) return false
            return runCatching {
                val results = Bundle().apply { remoteInputs.forEach { putCharSequence(it.resultKey, clean) } }
                val fillInIntent = Intent()
                RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, results)
                action.actionIntent.send(service, 0, fillInIntent)
                true
            }.getOrDefault(false)
        }

        private val _recentNotifications = MutableStateFlow<List<NotificationSummary>>(emptyList())
        val recentNotifications: StateFlow<List<NotificationSummary>> = _recentNotifications.asStateFlow()

        private val _whatsappUnreadPreviews = MutableStateFlow<List<WhatsAppUnreadPreview>>(emptyList())
        val whatsappUnreadPreviews: StateFlow<List<WhatsAppUnreadPreview>> = _whatsappUnreadPreviews.asStateFlow()

        fun clearWhatsAppConversation(conversation: String) {
            val key = conversation.trim()
            if (key.isBlank()) return
            _whatsappUnreadPreviews.value = _whatsappUnreadPreviews.value.filterNot { it.conversation.equals(key, true) }
        }

        /** Snapshot of visible WhatsApp notification previews only; never persisted. */
        fun whatsappUnreadNotifications(): List<NotificationSummary> = _recentNotifications.value
            .filter { it.packageName == "com.whatsapp" || it.packageName == "com.whatsapp.w4b" }
            .sortedByDescending { it.timestamp }

        fun whatsappUnreadPreviews(): List<WhatsAppUnreadPreview> = _whatsappUnreadPreviews.value.sortedByDescending { it.timestamp }

        fun dismissOtpAlert() {
            _ephemeralOtpAlert.value = null
        }
    }
}
