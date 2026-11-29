package com.myra.assistant.service

import android.app.Notification
import android.service.notification.StatusBarNotification
import com.myra.assistant.model.NotificationSummary

/** Volatile, read-only view of WhatsApp notification previews. Never writes message text to disk/logs. */
data class WhatsAppUnreadPreview(
    val notificationKey: String,
    val conversation: String,
    val preview: String?,
    val timestamp: Long,
    val isGroup: Boolean = false,
)

object WhatsAppNotificationReader {
    private val supportedPackages = setOf("com.whatsapp", "com.whatsapp.w4b")

    fun supports(packageName: String): Boolean = packageName in supportedPackages

    fun fromNotification(sbn: StatusBarNotification, summary: NotificationSummary): WhatsAppUnreadPreview? {
        if (!supports(sbn.packageName)) return null
        val extras = sbn.notification.extras ?: return null
        val title = summary.title.trim().take(100)
        val rawPreview = summary.text.trim()
        val preview = rawPreview.takeIf { it.isNotBlank() && !it.equals("1 new message", true) }?.take(500)
        val conversation = title.ifBlank { "WhatsApp conversation" }
        val isGroup = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.contains("group", true) == true ||
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.contains("group", true) == true
        return WhatsAppUnreadPreview(sbn.key, conversation, preview, sbn.postTime, isGroup)
    }

    fun speakableSummary(previews: List<WhatsAppUnreadPreview>): String {
        if (previews.isEmpty()) return "अभी कोई सक्रिय WhatsApp notification preview उपलब्ध नहीं है। इससे कुल unread messages शून्य होना साबित नहीं होता।"
        val lines = previews.sortedByDescending { it.timestamp }.take(10).map { item ->
            val who = if (item.isGroup) "ग्रुप ${item.conversation}" else item.conversation
            val text = item.preview ?: "message preview छिपा है या उपलब्ध नहीं है"
            "$who: $text"
        }
        return "मुझे ${previews.size} सक्रिय WhatsApp notification preview मिली हैं; यह WhatsApp का कुल unread count नहीं है। " + lines.joinToString("। ")
    }
}
