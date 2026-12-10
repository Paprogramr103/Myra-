package com.myra.assistant.system

import com.myra.assistant.ai.PlanningResearchEngine
import com.myra.assistant.ai.WhatsAppSelectors
import com.myra.assistant.security.AuthorizedNetworkScope

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.location.Geocoder
import android.media.AudioManager
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.myra.assistant.data.preferences.SecureSettingsRepository
import com.myra.assistant.data.repository.MyraRepository
import com.myra.assistant.model.AppCommand
import com.myra.assistant.service.AccessibilityHelperService
import com.myra.assistant.service.ReminderScheduler
import com.myra.assistant.service.MyraNotificationListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

data class ToolExecutionResult(
    val success: Boolean,
    val message: String,
    val navigateRoute: String? = null,
    val torchStateChanged: Boolean? = null,
    val forwardToPcPayload: String? = null,
)

class AndroidToolsExecutor(
    private val context: Context,
    private val settingsRepo: SecureSettingsRepository,
    private val myraRepo: MyraRepository,
    private val telemetry: DeviceTelemetryHelper,
) {
    private var torchEnabled = false
    private val webResearch = WebResearchService()

    suspend fun execute(command: AppCommand): ToolExecutionResult = withContext(Dispatchers.IO) {
        when (command.type) {
            AppCommand.OPEN_APP -> openApp(command.params["app_name"].orEmpty())
            AppCommand.YOUTUBE_SEARCH_PLAY -> searchYouTube(command.params["query"].orEmpty())
            AppCommand.MEDIA_CONTROL -> controlMedia(command.params["action"].orEmpty())
            AppCommand.CLOSE_APP -> closeCurrentApp()
            AppCommand.GO_BACK -> goBack()
            AppCommand.CLICK_TEXT -> clickText(command.params["text"].orEmpty())
            AppCommand.TYPE_TEXT -> typeText(command.params["text"].orEmpty())
            AppCommand.SCROLL_DOWN -> scroll(forward = true)
            AppCommand.SCROLL_UP -> scroll(forward = false)
            AppCommand.LOOKUP_CONTACT -> lookupContact(command.params["target"].orEmpty())
            AppCommand.READ_MISSED_CALLS -> readMissedCalls()
            AppCommand.CALL -> makeCall(command.params["target"].orEmpty(), command.params["sim_slot"])
            AppCommand.ANSWER_CALL -> acceptRingingCall()
            AppCommand.REJECT_INCOMING_CALL -> rejectCall()
            AppCommand.PRIME_CALL -> callPrimeContact(command.params["index"]?.toIntOrNull() ?: 0)
            AppCommand.SMS -> draftSms(
                target = command.params["target"].orEmpty(),
                message = command.params["message"].orEmpty(),
            )
            AppCommand.PRIME_MSG -> messagePrimeContact(
                index = command.params["index"]?.toIntOrNull() ?: 0,
                message = command.params["message"].orEmpty(),
            )
            AppCommand.WHATSAPP_MSG -> {
                val taskId = command.params["taskId"].orEmpty()
                val confirmedTaskId = command.params["confirmedTaskId"].orEmpty()
                if (taskId.isNotBlank() && taskId == confirmedTaskId) {
                    openWhatsApp(
                        target = command.params["target"].orEmpty(),
                        message = command.params["message"].orEmpty(),
                    )
                } else {
                    ToolExecutionResult(false, "WhatsApp send blocked: confirmation is not bound to this exact task.")
                }
            }
            AppCommand.SOCIAL_SCROLL_FEED -> {
                val service = AccessibilityHelperService.instance
                if (service == null || !AccessibilityHelperService.isEnabled(context)) {
                    ToolExecutionResult(false, "MYRA Accessibility Service चालू नहीं है। पहले Instagram या Facebook का intended screen खोलें।")
                } else {
                    val direction = command.params["direction"].orEmpty().lowercase()
                    val steps = (command.params["steps"]?.toIntOrNull() ?: 1).coerceIn(1, 3)
                    var completed = 0
                    for (index in 0 until steps) {
                        val moved = withContext(Dispatchers.Main) { service.scrollVisibleSocialFeed(direction) }
                        if (!moved) break
                        completed++
                        if (index < steps - 1) delay(350L)
                    }
                    ToolExecutionResult(
                        completed > 0,
                        if (completed > 0) "$completed bounded scroll action(s) were accepted on the visible social screen. Please check the current feed position."
                        else "No unique scrollable Instagram/Facebook screen was verified; no scroll was performed.",
                    )
                }
            }
            AppCommand.SOCIAL_PREPARE_POST -> {
                val caption = command.params["caption"].orEmpty()
                val service = AccessibilityHelperService.instance
                if (service == null || !AccessibilityHelperService.isEnabled(context)) {
                    ToolExecutionResult(false, "MYRA Accessibility Service बंद है। कोई post text नहीं डाला गया।")
                } else {
                    val staged = withContext(Dispatchers.Main) { service.prepareVisibleSocialPost(caption) }
                    ToolExecutionResult(
                        staged,
                        if (staged) "Exact caption text is staged in the unique visible social composer. MYRA ने Post/Share नहीं दबाया; review करके स्वयं publish करें."
                        else "Instagram/Facebook में एक unique visible post composer verify नहीं हुआ। कोई post publish नहीं हुई और text नहीं डाला गया।",
                    )
                }
            }
            AppCommand.SOCIAL_SEND_MESSAGE -> {
                val taskId = command.params["taskId"].orEmpty()
                val confirmedTaskId = command.params["confirmedTaskId"].orEmpty()
                val target = command.params["target"].orEmpty()
                val message = command.params["message"].orEmpty()
                if (taskId.isBlank() || taskId != confirmedTaskId) {
                    ToolExecutionResult(false, "Social DM blocked: confirmation is not bound to this exact message.")
                } else {
                    val service = AccessibilityHelperService.instance
                    if (service == null || !AccessibilityHelperService.isEnabled(context)) {
                        ToolExecutionResult(false, "MYRA Accessibility Service is OFF. No social message was sent.")
                    } else {
                        val activated = withContext(Dispatchers.Main) { service.sendVisibleSocialMessage(target, message) }
                        if (!activated) {
                            ToolExecutionResult(false, "Recipient, exact composer text, or one unique Send control could not be verified. No automatic retry was made.")
                        } else {
                            delay(900L)
                            val verified = withContext(Dispatchers.Main) { service.verifyVisibleSocialMessage(target, message) }
                            if (verified) ToolExecutionResult(true, "The exact message is visible in the verified conversation. This confirms visible appearance only, not delivery or read receipt.")
                            else ToolExecutionResult(false, "Send was tapped once, but the exact message could not be verified. Delivery is unknown; MYRA will not retry.")
                        }
                    }
                }
            }
            AppCommand.SOCIAL_READ_SCREEN -> {
                val service = AccessibilityHelperService.instance
                if (service == null || !AccessibilityHelperService.isEnabled(context)) {
                    ToolExecutionResult(false, "MYRA Accessibility Service is OFF. Enable it and open Instagram or Facebook first.")
                } else {
                    val snapshot = withContext(Dispatchers.Main) { service.readVisibleSocialScreen() }
                    if (snapshot.isNullOrBlank()) {
                        ToolExecutionResult(false, "No readable Instagram/Facebook screen is currently in the foreground.")
                    } else {
                        ToolExecutionResult(true, "Visible social screen (only currently exposed labels):\n$snapshot")
                    }
                }
            }
            AppCommand.SOCIAL_LIKE_POST -> {
                val service = AccessibilityHelperService.instance
                if (service == null || !AccessibilityHelperService.isEnabled(context)) {
                    ToolExecutionResult(false, "MYRA Accessibility Service is OFF. Enable it in Android Accessibility settings, then open the intended Instagram/Facebook post.")
                } else {
                    val activated = withContext(Dispatchers.Main) { service.likeVisibleSocialPost() }
                    if (!activated) {
                        ToolExecutionResult(false, "Like was not activated. Open Instagram or Facebook on the intended post; login/verification gates and ambiguous screens are blocked.")
                    } else {
                        // Allow the social app to update its accessibility tree, then verify
                        // the visible control again instead of treating a successful click as proof.
                        delay(700L)
                        val liked = withContext(Dispatchers.Main) { service.verifyVisibleSocialLikeState() }
                        when (liked) {
                            true -> ToolExecutionResult(true, "Instagram/Facebook now exposes an Unlike control for the visible post; the Like state is verified.")
                            false -> ToolExecutionResult(false, "The Like control was tapped, but the current screen still exposes Like. The post is not confirmed as liked.")
                            null -> ToolExecutionResult(false, "The Like control was tapped, but the updated screen does not expose one unambiguous Like/Unlike state. The result is unverified.")
                        }
                    }
                }
            }
            AppCommand.WHATSAPP_UNREAD -> readWhatsAppUnreadNotifications()
            AppCommand.READ_RECENT_NOTIFICATIONS -> readRecentSafeNotifications(command.params["limit"]?.toIntOrNull() ?: 5)
            AppCommand.NOTIFICATION_REPLY -> {
                val taskId = command.params["taskId"].orEmpty()
                val confirmedTaskId = command.params["confirmedTaskId"].orEmpty()
                val key = command.params["notificationKey"].orEmpty()
                val expectedPackage = command.params["expectedPackage"].orEmpty()
                val expectedTitle = command.params["expectedTitle"].orEmpty()
                val expectedTimestamp = command.params["expectedTimestamp"]?.toLongOrNull() ?: -1L
                val message = command.params["message"].orEmpty()
                if (taskId.isBlank() || taskId != confirmedTaskId) {
                    ToolExecutionResult(false, "Notification reply blocked: confirmation is not bound to this exact reply.")
                } else if (expectedPackage.isNotBlank() && expectedTitle.isNotBlank() && expectedTimestamp > 0L &&
                    MyraNotificationListenerService.sendConfirmedReply(key, expectedPackage, expectedTitle, expectedTimestamp, message)
                ) {
                    ToolExecutionResult(true, "Android accepted the reply action for the selected notification. Delivery and read receipt are not verified.")
                } else {
                    ToolExecutionResult(false, "The notification is no longer active, its reply action changed, or Android rejected the reply. Nothing was retried.")
                }
            }
            AppCommand.WHATSAPP_CHAT_ACTION -> manageWhatsAppChat(command.params["target"].orEmpty(), command.params["action"].orEmpty(), command.params["limit"]?.toIntOrNull() ?: 3)
            AppCommand.WHATSAPP_CALL -> openWhatsApp(
                target = command.params["target"].orEmpty(),
                message = "",
                voiceCallHandoff = true,
            )
            AppCommand.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            AppCommand.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            AppCommand.FLASHLIGHT_ON -> setFlashlight(true)
            AppCommand.FLASHLIGHT_OFF -> setFlashlight(false)
            AppCommand.WIFI_SETTINGS -> openWifiPanel()
            AppCommand.BLUETOOTH_SETTINGS -> openBluetoothSettings()
            AppCommand.NAVIGATE_MAPS -> navigateMaps(command.params["destination"].orEmpty())
            AppCommand.SEARCH_NEARBY -> searchNearbyPlaces(command.params["query"].orEmpty())
            AppCommand.GET_CURRENT_LOCATION -> getCurrentLocationForUser()
            AppCommand.GET_LOCAL_NETWORK_STATUS -> getLocalNetworkStatus()
            AppCommand.GET_VOICE_RELIABILITY_STATUS -> getVoiceReliabilityStatus()
            AppCommand.RUN_SECURITY_MONITOR -> runSecurityMonitor()
            AppCommand.GET_SECURITY_FINDING_HISTORY -> getSecurityFindingHistory()
            AppCommand.RUN_TERMUX_LOCAL_DIAGNOSTICS -> runTermuxLocalDiagnostics(command.params["profile"].orEmpty())
            AppCommand.RUN_TERMUX_TOOL_VERSION_CHECK -> runTermuxToolVersionCheck(command.params["profile"].orEmpty())
            AppCommand.RUN_TERMUX_CLAMAV_DOWNLOADS_SCAN -> runTermuxClamAvDownloadsScan(command.params["confirmed"] == "true")
            AppCommand.RUN_NETHUNTER_LAB_TOOL -> runNetHunterLabTool(command)
            AppCommand.GET_LAST_NETHUNTER_RESULT -> getLastNetHunterResult()
            AppCommand.RUN_TERMUX_ALLOWLISTED_TASK -> runTermuxAllowlistedTask(
                command.params["cidr"].orEmpty(),
                command.params["confirmed"] == "true",
            )
            AppCommand.RUN_TERMUX_AUTHORIZED_PORT_SCAN -> runTermuxAuthorizedPortScan(
                command.params["cidr"].orEmpty(),
                command.params["confirmed"] == "true",
            )
            AppCommand.VALIDATE_NETWORK_SCOPE -> validateNetworkScope(command.params["cidr"].orEmpty(), command.params["confirmed"] == "true")
            AppCommand.OPEN_LOCATION_SETTINGS -> openLocationSettings()
            AppCommand.OPEN_APP_SETTINGS -> openAppSettings(command.params["app_name"].orEmpty())
            AppCommand.CHECK_MYRA_PERMISSIONS -> checkMyraPermissions()
            AppCommand.SET_DEVICE_SETTING -> setDeviceSetting(command.params["setting"].orEmpty(), command.params["enabled"] == "true")
            AppCommand.AUTOMATE_APP_SCREEN -> automateAppScreen(
                command.params["action"].orEmpty(),
                command.params["label"].orEmpty(),
                command.params["enabled"],
                command.params["text"].orEmpty(),
                command.params["direction"].orEmpty(),
                command.params["target_app"].orEmpty(),
            )
            AppCommand.WEB_SEARCH -> webResearch.search(command.params["query"].orEmpty()).toToolExecutionResult()
            AppCommand.BROWSER_CONTROL -> browserControl(command.params["action"].orEmpty(), command.params["url"].orEmpty())
            AppCommand.BUSINESS_PLAN_ANALYSIS -> PlanningResearchEngine.analyze(command.params).let { ToolExecutionResult(it.success, it.message) }
            AppCommand.GET_WEATHER -> webResearch.weather(command.params["location"].orEmpty()).toToolExecutionResult()
            AppCommand.GET_LATEST_NEWS -> webResearch.news(command.params["topic"].orEmpty()).toToolExecutionResult()
            AppCommand.SAVE_PARKING -> saveParkingSpot(command.params["note"].orEmpty())
            AppCommand.FIND_PARKING -> findParkingSpot()
            AppCommand.CAMERA_VISION -> ToolExecutionResult(
                success = true,
                message = "Opening MYRA Camera Vision. Capture a photo to analyze it with Gemini Live.",
                navigateRoute = "camera",
            )
            AppCommand.CREATIVE_STUDIO -> {
                val mode = command.params["mode"].orEmpty().uppercase().takeIf { it in setOf("GREETING", "CREATE", "ENHANCE", "SKETCH") } ?: "SKETCH"
                val prompt = command.params["prompt"].orEmpty().trim().take(1500)
                ToolExecutionResult(
                    success = true,
                    message = "Opening MYRA Creative Studio for $mode.",
                    navigateRoute = "creative|$mode|${Uri.encode(prompt)}",
                )
            }
            AppCommand.SCAN_BARCODE -> ToolExecutionResult(
                success = true,
                message = "Opening Camera & Barcode Scanner.",
                navigateRoute = "scanner",
            )
            AppCommand.SEND_SOS_ALERT -> ToolExecutionResult(
                success = true,
                message = "SOS की जानकारी तैयार है। आगे बढ़ने से पहले प्राप्तकर्ता और SMS का उद्देश्य जाँचें। Confirm दबाने पर SMS ऐप में draft खुलेगा; Cancel करने पर कोई संदेश नहीं बनेगा।",
                navigateRoute = "sos",
            )
            AppCommand.CONFIRM_SOS_ALERT -> sendSosAlert()
            AppCommand.CREATE_CALENDAR_EVENT -> createCalendarEvent(
                command.params["title"].orEmpty(),
                command.params["start_time"].orEmpty(),
                command.params["end_time"].orEmpty(),
                command.params["description"].orEmpty(),
                command.params["location"].orEmpty(),
            )
            AppCommand.SET_ALARM -> setAlarm(command.params["hour"]?.toIntOrNull() ?: -1, command.params["minute"]?.toIntOrNull() ?: -1, command.params["label"].orEmpty())
            AppCommand.SET_TIMER -> setTimer(command.params["duration_seconds"]?.toIntOrNull() ?: -1, command.params["label"].orEmpty())
            AppCommand.COPY_TO_CLIPBOARD -> copyToClipboard(command.params["text"].orEmpty())
            AppCommand.OPEN_MACRO_AUTOMATION -> ToolExecutionResult(true, "MYRA Macro Automation स्क्रीन खोल रही हूँ। कोई macro अपने-आप शुरू नहीं होगा।", navigateRoute = "macros")
            AppCommand.OPEN_PRODUCTIVITY_TOOLS -> {
                val query = command.params["query"].orEmpty().trim().take(120)
                ToolExecutionResult(true, if (query.isBlank()) "MYRA Productivity workspace खोल रहा हूँ।" else "MYRA Productivity में '$query' नाम की फ़ाइल खोजने के लिए चुना हुआ storage scan दिखा रही हूँ।", navigateRoute = if (query.isBlank()) "productivity" else "productivity|${Uri.encode(query)}")
            }
            AppCommand.OPEN_GPS_MONITOR -> ToolExecutionResult(true, "MYRA GPS Monitoring स्क्रीन खोल रही हूँ। ट्रैकिंग आपकी अनुमति और Start बटन के बाद ही शुरू होगी।", navigateRoute = "gps")
            AppCommand.CREATE_MISSION -> {
                val title = command.params["title"].orEmpty().trim()
                val goal = command.params["goal"].orEmpty().trim()
                if (title.isBlank() || goal.isBlank() || title.length > 100 || goal.length > 1000) {
                    ToolExecutionResult(false, "मिशन बनाने के लिए 1-100 अक्षर का शीर्षक और 1-1000 अक्षर का लक्ष्य बताइए।")
                } else {
                    val mission = myraRepo.createMission(title, goal)
                    ToolExecutionResult(true, "मिशन सेव हो गया: ${mission.title}। स्थिति READY है। यह अभी केवल ट्रैकिंग है; फोन पर काम अपने-आप नहीं चलाएगा।")
                }
            }
            AppCommand.LIST_MISSIONS -> {
                val missions = myraRepo.missions.first().take(10)
                if (missions.isEmpty()) ToolExecutionResult(true, "अभी कोई सेव किया हुआ मिशन नहीं है।")
                else ToolExecutionResult(true, "आपके हाल के मिशन:\n" + missions.joinToString("\n") {
                    "${it.title} — ${it.status} (ID: ${it.missionId})"
                })
            }
            AppCommand.TRANSITION_MISSION -> {
                val missionId = command.params["mission_id"].orEmpty()
                val status = command.params["status"].orEmpty().uppercase()
                val changed = myraRepo.transitionMission(missionId, status)
                if (changed) ToolExecutionResult(true, "मिशन की स्थिति ${status} कर दी गई। ध्यान दें: यह केवल स्थिति अपडेट है, वास्तविक फोन-कार्य execute नहीं हुआ।")
                else ToolExecutionResult(false, "मिशन नहीं बदला। ID जाँचें और मान्य स्थिति क्रम का उपयोग करें; कोई फोन-कार्य execute नहीं हुआ।")
            }
            AppCommand.OPEN_EMAIL_INBOX -> withContext(Dispatchers.Main) {
                runCatching {
                    val intent = Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_EMAIL)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    ToolExecutionResult(true, "ईमेल ऐप खोला गया। MYRA ने कोई ईमेल नहीं पढ़ा या भेजा।")
                }.getOrElse {
                    ToolExecutionResult(false, "इस फोन में कोई समर्थित ईमेल ऐप नहीं मिला।")
                }
            }
            AppCommand.EMAIL_DRAFT -> withContext(Dispatchers.Main) {
                val recipient = command.params["recipient"].orEmpty().trim()
                val subject = command.params["subject"].orEmpty().take(180)
                val body = command.params["body"].orEmpty().take(8000)
                if (body.isBlank()) {
                    ToolExecutionResult(false, "ईमेल का संदेश खाली है; कोई ड्राफ्ट नहीं खोला गया।")
                } else {
                    runCatching {
                        val mailUri = Uri.parse(if (recipient.isBlank()) "mailto:" else "mailto:${Uri.encode(recipient, "@.")}")
                        val intent = Intent(Intent.ACTION_SENDTO, mailUri).apply {
                            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                            putExtra(Intent.EXTRA_TEXT, body)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        ToolExecutionResult(true, "ईमेल ड्राफ्ट तैयार है। भेजने से पहले प्राप्तकर्ता, विषय और संदेश जाँचें; Send आपको स्वयं दबाना है।")
                    }.getOrElse {
                        ToolExecutionResult(false, "ईमेल ड्राफ्ट नहीं खुल सका। इस फोन में mailto समर्थित ईमेल ऐप उपलब्ध नहीं है।")
                    }
                }
            }
            AppCommand.SET_RECURRING_REMINDER -> {
                val title = command.params["title"].orEmpty()
                val minutes = command.params["delay_minutes"]?.toIntOrNull() ?: 0
                val repeat = command.params["repeat"].orEmpty()
                val repeatDays = when (repeat) {
                    "daily" -> 1
                    "weekly" -> 7
                    else -> 0
                }
                val scheduled = ReminderScheduler.scheduleRecurring(context, title, minutes, repeatDays)
                if (!scheduled) {
                    ToolExecutionResult(false, "दोहराने वाला रिमाइंडर सेट नहीं हो सका। शीर्षक, समय और daily/weekly विकल्प जाँचें।")
                } else {
                    val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    val cadence = if (repeatDays == 1) "हर दिन" else "हर सप्ताह"
                    ToolExecutionResult(
                        true,
                        if (permissionGranted) "$title का पहला रिमाइंडर लगभग $minutes मिनट बाद आएगा और फिर $cadence दोहराएगा। Android बैटरी प्रबंधन के कारण सूचना में देरी हो सकती है।"
                        else "रिमाइंडर सेव है और $cadence दोहराएगा। सूचना पाने के लिए MYRA की Notifications permission चालू करें।",
                    )
                }
            }
            AppCommand.SET_REMINDER -> {
                val title = command.params["title"].orEmpty()
                val minutes = command.params["delay_minutes"]?.toIntOrNull() ?: 0
                val scheduled = ReminderScheduler.schedule(context, title, minutes)
                if (!scheduled) ToolExecutionResult(false, "रिमाइंडर सेट नहीं हो सका। समय 1 मिनट से 7 दिन के बीच होना चाहिए।")
                else {
                    val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    ToolExecutionResult(
                        true,
                        if (permissionGranted) "रिमाइंडर सेट हो गया: $title। लगभग $minutes मिनट बाद सूचना मिलेगी। Android बैटरी प्रबंधन के कारण कुछ देरी हो सकती है।"
                        else "रिमाइंडर समय पर सेट हो गया: $title। सूचना देखने के लिए MYRA की Notifications permission चालू करें।",
                    )
                }
            }
            AppCommand.DEVICE_STATUS -> {
                val status = telemetry.readSystemStatus(torchEnabled)
                ToolExecutionResult(
                    success = true,
                    message = "Battery ${status.batteryPercent}%${if (status.isCharging) " (Charging)" else ""}, RAM ${status.usedRamMb}/${status.totalRamMb} MB, Time ${status.timeLabel}.",
                )
            }
            AppCommand.SEND_TO_PC -> {
                val payload = command.params["payload"].orEmpty()
                if (payload.isBlank()) {
                    ToolExecutionResult(false, "Nothing specified to send to PC Companion.")
                } else {
                    ToolExecutionResult(
                        success = true,
                        message = "Queued payload for connected PC Companion.",
                        forwardToPcPayload = payload,
                    )
                }
            }
            else -> ToolExecutionResult(false, "Unsupported command: ${command.type}")
        }
    }


    private suspend fun createCalendarEvent(
        title: String,
        startTime: String,
        endTime: String,
        description: String,
        location: String,
    ): ToolExecutionResult {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank() || cleanTitle.length > 120 ||
            description.length > 2000 || location.length > 200
        ) return ToolExecutionResult(false, "Calendar event details are invalid.")
        val startMillis = runCatching {
            java.time.OffsetDateTime.parse(startTime).toInstant().toEpochMilli()
        }.getOrNull() ?: return ToolExecutionResult(false, "Start time must include a valid ISO-8601 UTC offset.")
        val endMillis = runCatching {
            java.time.OffsetDateTime.parse(endTime).toInstant().toEpochMilli()
        }.getOrNull() ?: return ToolExecutionResult(false, "End time must include a valid ISO-8601 UTC offset.")
        if (startMillis < System.currentTimeMillis() - 60_000L || endMillis <= startMillis) {
            return ToolExecutionResult(false, "Calendar event needs a future start and an end after the start.")
        }
        return withContext(Dispatchers.Main) {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                putExtra(CalendarContract.Events.TITLE, cleanTitle)
                if (description.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description.trim())
                if (location.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location.trim())
                putExtra(CalendarContract.Events.ALL_DAY, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(intent)
                ToolExecutionResult(
                    true,
                    "Calendar में event draft खुल गया है। तारीख, समय और विवरण जाँचकर Save आप स्वयं दबाएँ; event अभी saved होने की पुष्टि नहीं है।",
                )
            }.getOrElse {
                ToolExecutionResult(false, "Calendar draft नहीं खुल सका। इस फोन में compatible calendar app उपलब्ध नहीं है।")
            }
        }
    }

    private suspend fun setAlarm(hour: Int, minute: Int, label: String): ToolExecutionResult {
        if (hour !in 0..23 || minute !in 0..59) return ToolExecutionResult(false, "Alarm का समय सही नहीं है।")
        return withContext(Dispatchers.Main) {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.take(80))
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                ToolExecutionResult(false, "इस फोन में Alarm सेट करने वाला Clock ऐप उपलब्ध नहीं मिला।")
            } else runCatching { context.startActivity(intent) }.fold(
                onSuccess = { ToolExecutionResult(true, "Clock ऐप में alarm setup खुल गया है। कृपया समय देखकर Save दबाएँ; अभी alarm saved होने की पुष्टि नहीं है।") },
                onFailure = { ToolExecutionResult(false, "Alarm setup नहीं खुल पाया: " + it.message) },
            )
        }
    }

    private suspend fun setTimer(durationSeconds: Int, label: String): ToolExecutionResult {
        if (durationSeconds !in 1..86400) return ToolExecutionResult(false, "Timer 1 सेकंड से 24 घंटे के बीच होना चाहिए।")
        return withContext(Dispatchers.Main) {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
                if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.take(80))
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                ToolExecutionResult(false, "इस फोन में Timer सेट करने वाला Clock ऐप उपलब्ध नहीं मिला।")
            } else runCatching { context.startActivity(intent) }.fold(
                onSuccess = { ToolExecutionResult(true, "Clock ऐप में timer setup खुल गया है। कृपया जाँचकर Start दबाएँ; timer शुरू होने की पुष्टि अभी नहीं है।") },
                onFailure = { ToolExecutionResult(false, "Timer setup नहीं खुल पाया: " + it.message) },
            )
        }
    }

    private suspend fun copyToClipboard(rawText: String): ToolExecutionResult {
        val cleanText = rawText.take(5000)
        if (cleanText.isBlank()) return ToolExecutionResult(false, "कॉपी करने के लिए टेक्स्ट खाली है।")
        return withContext(Dispatchers.Main) {
            runCatching {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("MYRA", cleanText))
                ToolExecutionResult(true, "आपका दिया हुआ टेक्स्ट clipboard में कॉपी हो गया। MYRA clipboard की पुरानी सामग्री नहीं पढ़ती।")
            }.getOrElse { ToolExecutionResult(false, "Clipboard में कॉपी नहीं हो पाया: " + it.message) }
        }
    }

    private suspend fun manageWhatsAppChat(target: String, action: String, messageLimit: Int): ToolExecutionResult {
        val cleanTarget = target.trim()
        if (cleanTarget.isBlank()) return ToolExecutionResult(false, "किस WhatsApp contact की chat चाहिए?")
        if (action !in setOf("open", "search", "read", "mute", "unmute", "mark_read")) {
            return ToolExecutionResult(false, "यह WhatsApp chat action समर्थित नहीं है।")
        }
        val accessibility = AccessibilityHelperService.instance
        if (!AccessibilityHelperService.isEnabled(context) || accessibility == null) {
            return ToolExecutionResult(false, "WhatsApp chat control के लिए Android Settings → Accessibility → MYRA → Use service ON करें। यह WhatsApp की अलग permission नहीं है।")
        }
        val whatsappPackage = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            context.packageManager.getLaunchIntentForPackage(it) != null
        } ?: return ToolExecutionResult(false, "WhatsApp या WhatsApp Business इस फोन में इंस्टॉल नहीं है।")

        val launched = withContext(Dispatchers.Main) {
            runCatching {
                val intent = context.packageManager.getLaunchIntentForPackage(whatsappPackage)
                    ?: return@withContext false
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
        if (!launched) return ToolExecutionResult(false, "WhatsApp नहीं खुल पाया।")

        var foreground = false
        for (attempt in 0 until 30) {
            delay(300L)
            if (!accessibility.isWhatsAppForeground()) continue
            foreground = true
            if (accessibility.hasWhatsAppUserActionGate()) {
                return ToolExecutionResult(false, "WhatsApp ने login/verification/security/permission screen दिखाई है। कृपया इसे स्वयं पूरा करें; MYRA ने आगे कोई कार्रवाई नहीं की।")
            }
            break
        }
        if (!foreground) return ToolExecutionResult(false, "WhatsApp की foreground screen समय पर verify नहीं हुई; कोई chat action नहीं किया गया।")

        var searchFocused = false
        for (attempt in 0 until 15) {
            if (!accessibility.isWhatsAppForeground() || accessibility.hasWhatsAppUserActionGate()) break
            if (accessibility.focusWhatsAppSearchField()) {
                searchFocused = true
                break
            }
            delay(300L)
        }
        if (!searchFocused) return ToolExecutionResult(false, "WhatsApp का Search control इस screen पर uniquely verify नहीं हुआ।")
        delay(250L)
        if (!accessibility.typeWhatsAppSearchQuery(cleanTarget)) {
            return ToolExecutionResult(false, "WhatsApp का Search field verify नहीं हुआ; कोई text नहीं डाला गया।")
        }
        delay(450L)

        if (action == "mark_read") {
            val selected = accessibility.selectExactWhatsAppChatRowForMenu(cleanTarget)
            if (!selected) return ToolExecutionResult(false, "Search result में '$cleanTarget' का exact selectable chat row नहीं मिला। कोई बदलाव नहीं किया गया।")
            delay(350L)
            val marked = accessibility.clickVisibleWhatsAppMenuAction("mark_read")
            return ToolExecutionResult(marked, if (marked) "Mark as read विकल्प चुना गया; कृपया WhatsApp में परिणाम जाँचें।" else "WhatsApp ने Mark as read विकल्प नहीं दिखाया; कोई बदलाव नहीं किया गया।")
        }

        var opened = false
        for (attempt in 0 until 20) {
            if (!accessibility.isWhatsAppForeground() || accessibility.hasWhatsAppUserActionGate()) break
            if (accessibility.openExactWhatsAppSearchResult(cleanTarget)) {
                opened = true
                break
            }
            delay(300L)
        }
        if (!opened) return ToolExecutionResult(false, "Search में '$cleanTarget' का एक ही exact contact result verify नहीं हुआ। कृपया पूरा नाम बताएं; कोई गलत chat नहीं खोली गई।")

        var chatReady = false
        for (attempt in 0 until 20) {
            delay(250L)
            if (!accessibility.isWhatsAppForeground() || accessibility.hasWhatsAppUserActionGate()) break
            if (accessibility.isWhatsAppChatOpen()) {
                chatReady = true
                break
            }
        }
        if (!chatReady) return ToolExecutionResult(false, "Chat खोलने के बाद नई conversation screen verify नहीं हुई। पुरानी screen को success नहीं माना गया।")

        return when (action) {
            "open", "search" -> ToolExecutionResult(true, "'$cleanTarget' की WhatsApp chat खुल गई और compose field verify हुआ।")
            "read" -> {
                val visibleText = accessibility.readVisibleWhatsAppChat(maxMessages = messageLimit)
                    ?: return ToolExecutionResult(false, "Chat खुली है, लेकिन WhatsApp ने पढ़ने योग्य visible messages उपलब्ध नहीं कराए।")
                ToolExecutionResult(true, "खुली हुई '$cleanTarget' chat के केवल दिखाई दे रहे संदेश: $visibleText")
            }
            "mute", "unmute" -> {
                if (!accessibility.openWhatsAppOverflowMenu()) return ToolExecutionResult(false, "WhatsApp chat options menu नहीं मिला; कोई बदलाव नहीं किया गया।")
                delay(350L)
                val changed = accessibility.clickVisibleWhatsAppMenuAction(action)
                val label = if (action == "mute") "Mute" else "Unmute"
                ToolExecutionResult(changed, if (changed) "$label विकल्प चुना गया। कृपया WhatsApp में status जाँचें।" else "इस screen पर $label विकल्प उपलब्ध/verify नहीं हुआ; कोई बदलाव नहीं किया गया।")
            }
            else -> ToolExecutionResult(false, "Unsupported WhatsApp action.")
        }
    }

    private fun readWhatsAppUnreadNotifications(): ToolExecutionResult {
        if (!MyraNotificationListenerService.isConnected.value) {
            return ToolExecutionResult(false, "MYRA का Notification Access सक्रिय नहीं है। Android Settings में Notification access चालू करें।")
        }
        val visible = MyraNotificationListenerService.whatsappUnreadPreviews()
        return ToolExecutionResult(true, com.myra.assistant.service.WhatsAppNotificationReader.speakableSummary(visible))
    }

    private fun readRecentSafeNotifications(requestedLimit: Int): ToolExecutionResult {
        if (!MyraNotificationListenerService.isConnected.value) {
            return ToolExecutionResult(false, "MYRA का Notification Access सक्रिय नहीं है। Android Settings में Notification access चालू करें।")
        }
        val limit = requestedLimit.coerceIn(1, 10)
        val items = MyraNotificationListenerService.recentNotifications.value
            .sortedByDescending { it.timestamp }
            .take(limit)
        if (items.isEmpty()) {
            return ToolExecutionResult(true, "अभी पढ़ने के लिए कोई सुरक्षित notification preview उपलब्ध नहीं है।")
        }
        val spoken = items.mapIndexed { index, item ->
            "${index + 1}. ${item.appLabel} — ${item.title}" +
                item.text.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        }.joinToString("\n")
        return ToolExecutionResult(true, "हाल की सुरक्षित notifications (केवल उपलब्ध preview):\n$spoken")
    }

    private fun WebResearchService.Result.toToolExecutionResult(): ToolExecutionResult =
        ToolExecutionResult(success = success, message = message)

    private suspend fun searchYouTube(rawQuery: String): ToolExecutionResult {
        val query = rawQuery.trim()
        if (query.isBlank()) return ToolExecutionResult(false, "YouTube पर कौन-सा गाना चलाना है?")
        val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        return withContext(Dispatchers.Main) {
            runCatching {
                val youtubeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.google.android.youtube")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val openedInApp = runCatching { context.startActivity(youtubeIntent) }.isSuccess
                if (!openedInApp) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return@runCatching ToolExecutionResult(
                        false,
                        "YouTube app नहीं खुला। Search browser में खुला है; सही गाना चुनना होगा।",
                    )
                }

                if (!AccessibilityHelperService.isEnabled(context) || AccessibilityHelperService.instance == null) {
                    return@runCatching ToolExecutionResult(
                        false,
                        "YouTube search खुल गया, लेकिन MYRA Accessibility सेवा सक्रिय नहीं है। गाना अपने-आप चुनकर चलाया नहीं गया। पहले Accessibility चालू करें, फिर दोबारा बोलें।",
                    )
                }

                var selected = false
                // Wait for YouTube's search cards to finish rendering on mobile.
                for (attempt in 0 until 36) {
                    delay(700L)
                    if (AccessibilityHelperService.instance?.tapMatchingYouTubeResult(query) == true) {
                        selected = true
                        break
                    }
                }
                if (!selected) {
                    ToolExecutionResult(
                        false,
                        "YouTube search खुला है, लेकिन सही गाना नहीं पहचान पाई। MYRA Accessibility Service चालू रखें या गाने का नाम और कलाकार बोलकर दोबारा कोशिश करें।",
                    )
                } else {
                    // A Play tap is only an attempt, not proof of playback.
                    // First wait for the watch page and activate its explicit Play
                    // control (or detect that it is already playing), then require
                    // the player to expose a Pause control before reporting success.
                    var playControlHandled = false
                    for (attempt in 0 until 24) {
                        delay(650L)
                        if (AccessibilityHelperService.instance?.startYouTubePlaybackIfPaused() == true) {
                            playControlHandled = true
                            break
                        }
                    }
                    var playbackVerified = false
                    if (playControlHandled) {
                        for (attempt in 0 until 12) {
                            delay(500L)
                            if (AccessibilityHelperService.instance?.isYouTubePlaybackActive() == true) {
                                playbackVerified = true
                                break
                            }
                        }
                    }
                    if (playbackVerified) {
                        ToolExecutionResult(true, "YouTube player में Pause control दिखाई दिया; playback की पुष्टि हुई।")
                    } else {
                        ToolExecutionResult(
                            false,
                            "सही YouTube result खुला, लेकिन player में चलने की स्थिति verify नहीं हुई। गाना चलने की पुष्टि नहीं है; YouTube में Play दबाएँ और player controls जाँचें।",
                        )
                    }
                }
            }.getOrElse { ToolExecutionResult(false, "YouTube नहीं खुल पाया: ${it.message}") }
        }
    }

    private suspend fun openApp(rawName: String): ToolExecutionResult {
        val query = rawName.trim().lowercase()
        if (query.isEmpty()) return ToolExecutionResult(false, "Which app should I open?")

        if (query == "settings" || query == "android settings") {
            return withContext(Dispatchers.Main) {
                runCatching {
                    val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    ToolExecutionResult(true, "Opened Android Settings.")
                }.getOrElse { ToolExecutionResult(false, "Failed to open Settings: ${it.message}") }
            }
        }

        val pm = context.packageManager
        val knownPkg = KNOWN_APP_PACKAGES.entries.firstOrNull { (k, _) ->
            query == k || query.contains(k)
        }?.value

        if (knownPkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(knownPkg)
            if (launchIntent != null) {
                return withContext(Dispatchers.Main) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    ToolExecutionResult(true, "Opened $rawName.")
                }
            }
        }

        // Fallback: scan launchable apps by label
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val matched = resolveInfos.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            label == query || label.contains(query) || query.contains(label)
        }

        return if (matched != null) {
            val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
            if (launch != null) {
                withContext(Dispatchers.Main) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                }
                ToolExecutionResult(true, "Opened ${matched.loadLabel(pm)}.")
            } else {
                ToolExecutionResult(false, "Could not create launch intent for $rawName.")
            }
        } else {
            ToolExecutionResult(false, "App '$rawName' is not installed on this device.")
        }
    }

    private suspend fun closeCurrentApp(): ToolExecutionResult {
        val service = AccessibilityHelperService.instance
        if (service == null || !AccessibilityHelperService.isEnabled(context)) {
            withContext(Dispatchers.Main) {
                telemetry.openAccessibilitySettings()
            }
            return ToolExecutionResult(
                false,
                "MYRA Accessibility Service is OFF. Opened Accessibility settings so you can enable it.",
            )
        }
        val ok = withContext(Dispatchers.Main) { service.closeCurrentApp() }
        return if (ok) {
            ToolExecutionResult(true, "Returned to Home screen.")
        } else {
            ToolExecutionResult(false, "Could not perform Home action via Accessibility.")
        }
    }

    private suspend fun goBack(): ToolExecutionResult {
        val service = AccessibilityHelperService.instance
        if (service == null || !AccessibilityHelperService.isEnabled(context)) {
            withContext(Dispatchers.Main) { telemetry.openAccessibilitySettings() }
            return ToolExecutionResult(false, "Enable MYRA Accessibility Service to navigate back.")
        }
        val ok = withContext(Dispatchers.Main) { service.goBack() }
        return ToolExecutionResult(ok, if (ok) "Navigated back." else "Back action failed.")
    }

    private suspend fun clickText(text: String): ToolExecutionResult {
        val service = AccessibilityHelperService.instance
            ?: return ToolExecutionResult(false, "Enable MYRA Accessibility Service to tap screen text.")
        val ok = withContext(Dispatchers.Main) { service.clickOnText(text) }
        return ToolExecutionResult(ok, if (ok) "Tapped '$text'." else "Could not find '$text' on screen.")
    }

    private suspend fun typeText(text: String): ToolExecutionResult {
        val service = AccessibilityHelperService.instance
            ?: return ToolExecutionResult(false, "Enable MYRA Accessibility Service to type text.")
        val ok = withContext(Dispatchers.Main) { service.typeText(text) }
        return ToolExecutionResult(ok, if (ok) "Typed text." else "No editable input field focused.")
    }

    private suspend fun scroll(forward: Boolean): ToolExecutionResult {
        val service = AccessibilityHelperService.instance
            ?: return ToolExecutionResult(false, "Enable MYRA Accessibility Service to scroll.")
        val ok = withContext(Dispatchers.Main) {
            if (forward) service.scrollDown() else service.scrollUp()
        }
        return ToolExecutionResult(ok, if (ok) "Scrolled." else "Could not scroll current view.")
    }

    private suspend fun callPrimeContact(index: Int): ToolExecutionResult {
        val primes = settingsRepo.getPrimeContacts()
        if (primes.isEmpty()) {
            return ToolExecutionResult(false, "No Prime Contacts saved yet. Add one in MYRA Settings.")
        }
        val contact = primes.getOrNull(index)
            ?: return ToolExecutionResult(false, "Prime Contact #${index + 1} does not exist.")
        return dialOrCallNumber(contact.name, contact.number)
    }

    private suspend fun messagePrimeContact(index: Int, message: String): ToolExecutionResult {
        val primes = settingsRepo.getPrimeContacts()
        if (primes.isEmpty()) {
            return ToolExecutionResult(false, "No Prime Contacts saved yet. Add one in MYRA Settings.")
        }
        val contact = primes.getOrNull(index)
            ?: return ToolExecutionResult(false, "Prime Contact #${index + 1} does not exist.")
        return launchSmsDraft(contact.name, contact.number, message)
    }

    private fun readMissedCalls(): ToolExecutionResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Missed-call history permission is not granted. Open MYRA → Settings → Permissions and grant ‘Missed call history’ only if you want MYRA to read it. No call history was accessed.")
        }
        val projection = arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE)
        val rows = runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                "${CallLog.Calls.TYPE} = ?",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                buildList {
                    val nameIndex = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val numberIndex = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val dateIndex = cursor.getColumnIndex(CallLog.Calls.DATE)
                    while (cursor.moveToNext() && size < 5) {
                        val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty().trim() else ""
                        val number = if (numberIndex >= 0) cursor.getString(numberIndex).orEmpty().filter { it.isDigit() } else ""
                        val date = if (dateIndex >= 0) cursor.getLong(dateIndex) else 0L
                        val masked = if (number.length >= 4) "•••• ${number.takeLast(4)}" else "number hidden"
                        val time = if (date > 0L) java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(date)) else "time unavailable"
                        add("${name.ifBlank { "Unknown caller" }} ($masked), $time")
                    }
                }
            }.orEmpty()
        }.getOrElse {
            return ToolExecutionResult(false, "Android could not provide missed-call history. Check the Call Log permission in MYRA settings. No call or message was made.")
        }
        if (rows.isEmpty()) return ToolExecutionResult(true, "No missed incoming cellular calls were found in the available call history.")
        return ToolExecutionResult(true, "Latest missed calls (up to 5; phone numbers masked):\n" + rows.joinToString("\n"))
    }

    private fun lookupContact(target: String): ToolExecutionResult {
        val clean = target.trim()
        if (clean.isEmpty()) return ToolExecutionResult(false, "किस contact का नंबर देखना है?")
        val resolved = resolvePhoneNumber(clean)
            ?: return ToolExecutionResult(false, "Contact '$clean' नहीं मिला, Contacts permission नहीं है, या एक से अधिक match मिले। कोई कॉल या संदेश नहीं किया गया।")
        return ToolExecutionResult(true, "Contact मिला: ${resolved.first} — ${resolved.second}. कोई कॉल या संदेश नहीं किया गया।")
    }

    private suspend fun makeCall(target: String, simSlot: String? = null): ToolExecutionResult {
        val clean = target.trim()
        if (clean.isEmpty()) return ToolExecutionResult(false, "Please specify who to call.")
        val resolved = resolvePhoneNumber(clean)
        return if (resolved != null) {
            dialOrCallNumber(resolved.first, resolved.second, simSlot)
        } else {
            ToolExecutionResult(false, "Could not find contact '$clean' or Contacts permission is missing.")
        }
    }

    private fun phoneAccountForSimSlot(simSlot: String): android.telecom.PhoneAccountHandle? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        val slotIndex = simSlot.toIntOrNull()?.minus(1) ?: return null
        val subscription = runCatching {
            SubscriptionManager.from(context).activeSubscriptionInfoList?.firstOrNull { it.simSlotIndex == slotIndex }
        }.getOrNull() ?: return null
        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return null
        return telecom.callCapablePhoneAccounts.firstOrNull { handle ->
            runCatching {
                telecom.getPhoneAccount(handle)?.extras?.getInt(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, SubscriptionManager.INVALID_SUBSCRIPTION_ID) == subscription.subscriptionId
            }.getOrDefault(false)
        }
    }

    private suspend fun dialOrCallNumber(displayName: String, number: String, simSlot: String? = null): ToolExecutionResult {
        val hasCallPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED

        val selectedAccount = simSlot?.let(::phoneAccountForSimSlot)
        if (simSlot != null && selectedAccount == null) {
            return ToolExecutionResult(false, "SIM $simSlot का calling account उपलब्ध नहीं है। Phone State permission और सक्रिय SIM slot जाँचें; कोई कॉल नहीं की गई।")
        }
        return withContext(Dispatchers.Main) {
            runCatching {
                val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
                val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}")).apply {
                    selectedAccount?.let { putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                if (hasCallPerm) {
                    ToolExecutionResult(true, "Calling $displayName ($number) using SIM ${simSlot ?: "default"}.")
                } else {
                    ToolExecutionResult(
                        true,
                        "Opened phone dialer for $displayName using SIM ${simSlot ?: "default"} (grant Phone Call permission for direct calling).",
                    )
                }
            }.getOrElse {
                ToolExecutionResult(false, "Unable to initiate call: ${it.message}")
            }
        }
    }

    private suspend fun runTermuxLocalDiagnostics(profile: String): ToolExecutionResult {
        val task = com.myra.assistant.security.TermuxAllowlistedWorkflow
            .createLocalNetworkDiagnostics(profile)
            .getOrElse { return ToolExecutionResult(false, it.message ?: "यह Termux profile allowlisted नहीं है।") }
        val installed = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.isSuccess
        if (!installed) return ToolExecutionResult(false, "Termux स्थापित नहीं है; कोई कमांड नहीं चलाई गई।")
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई task नहीं चलाया गया।")
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Termux RUN_COMMAND अनुमति नहीं मिली; कोई कमांड नहीं चलाई गई।")
        }
        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA confirmed allowlisted local/lab task. Target: ${task.targetScope}")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "TERMUX_LOCAL_DIAGNOSTICS",
                parameterNames = "profile",
                success = true,
                resultSummary = "Handed off fixed ${task.arguments.joinToString(" ")} local-only profile; output not verified.",
            )
            ToolExecutionResult(true, "Termux को ${task.title.lowercase()} अनुरोध दिया गया। Result callback pending है; कुछ देर बाद get_last_nethunter_task_result से output और exit code पढ़ें। allow-external-apps=true आवश्यक है।")
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "Termux handoff असफल: ${it.message ?: "unknown error"}")
        }
    }

    private suspend fun runTermuxClamAvDownloadsScan(confirmed: Boolean): ToolExecutionResult {
        val task = com.myra.assistant.security.TermuxAllowlistedWorkflow
            .createClamAvDownloadsScan(confirmed)
            .getOrElse { return ToolExecutionResult(false, it.message ?: "ClamAV scan confirmation missing.") }
        val installed = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.isSuccess
        if (!installed) return ToolExecutionResult(false, "Termux स्थापित नहीं है; कोई file scan नहीं चलाई गई।")
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई scan नहीं चलाई गई।")
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Termux RUN_COMMAND अनुमति नहीं मिली; कोई file scan नहीं चलाई गई।")
        }
        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA bounded read-only Downloads scan")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "TERMUX_CLAMAV_DOWNLOADS_SCAN",
                parameterNames = "confirmed",
                success = true,
                resultSummary = "Handed off bounded read-only ClamAV scan for /sdcard/Download; output not verified.",
            )
            ToolExecutionResult(
                true,
                "Read-only ClamAV scan request Termux को दिया गया: /sdcard/Download, अधिकतम 2000 files, 50 MB प्रति file और 200 MB total scan limit। पहले Termux में 'termux-setup-storage' पूरा होना चाहिए। कोई file delete/quarantine/modify नहीं होगी। Result callback pending है; get_last_nethunter_task_result से transcript और exit code पढ़ें।",
            )
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "ClamAV scan handoff असफल: ${it.message ?: "unknown error"}")
        }
    }

    private suspend fun runTermuxToolVersionCheck(profile: String): ToolExecutionResult {
        val task = com.myra.assistant.security.TermuxAllowlistedWorkflow
            .createToolVersionCheck(profile)
            .getOrElse { return ToolExecutionResult(false, it.message ?: "यह Termux tool profile allowlisted नहीं है।") }
        val installed = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.isSuccess
        if (!installed) return ToolExecutionResult(false, "Termux स्थापित नहीं है; कोई कमांड नहीं चलाई गई।")
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई version check नहीं चला।")
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Termux RUN_COMMAND अनुमति नहीं मिली; कोई कमांड नहीं चलाई गई।")
        }
        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA fixed local tool availability/version check")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "TERMUX_TOOL_VERSION_CHECK",
                parameterNames = "profile",
                success = true,
                resultSummary = "Handed off fixed local version check for ${task.id}; waiting for Termux result callback.",
            )
            ToolExecutionResult(true, "Termux को ${task.title} अनुरोध दिया गया। Result callback pending है; कुछ देर बाद get_last_nethunter_task_result से AVAILABLE/MISSING या version output और exit code पढ़ें। कोई target या user file access नहीं हुई। allow-external-apps=true आवश्यक है।")
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "Termux version check handoff असफल: ${it.message ?: "unknown error"}")
        }
    }


    private fun isTermuxRunCommandVersionSupported(): Boolean {
        val versionName = runCatching {
            context.packageManager.getPackageInfo("com.termux", 0).versionName.orEmpty()
        }.getOrDefault("")
        val parts = versionName.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size < 2) return false
        val major = parts[0]
        val minor = parts[1]
        return major > 0 || minor >= 109
    }

    private fun clearPendingExternalTask(taskId: String) {
        val prefs = context.getSharedPreferences(
            com.myra.assistant.service.TermuxCommandResultService.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        if (prefs.getString("pending_task_id", "").orEmpty() == taskId &&
            !prefs.getBoolean("result_received", false)
        ) {
            prefs.edit()
                .putBoolean("result_received", true)
                .putString("pending_task_id", "")
                .putLong("started_at", 0L)
                .putString("errmsg", "Android could not hand the task off to Termux.")
                .putInt("exit_code", -1)
                .putInt("err_code", 1)
                .putLong("received_at", System.currentTimeMillis())
                .apply()
        }
    }

    private fun pendingExternalTaskMessage(): String? {
        val prefs = context.getSharedPreferences(
            com.myra.assistant.service.TermuxCommandResultService.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        if (prefs.getBoolean("result_received", false)) return null
        val taskId = prefs.getString("pending_task_id", "").orEmpty()
        val startedAt = prefs.getLong("started_at", 0L)
        if (taskId.isBlank() || startedAt <= 0L) return null
        val ageMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
        if (ageMs >= 30L * 60L * 1000L) return null
        val ageSeconds = ageMs / 1000L
        return "पिछला Termux/NetHunter task अभी pending है: $taskId (${ageSeconds}s)। दोबारा command चलाने से पहले get_last_nethunter_task_result से उसका result लें; MYRA duplicate task नहीं चलाएगा।"
    }

    @Synchronized
    private fun createTermuxResultPendingIntent(taskId: String): android.app.PendingIntent {
        pendingExternalTaskMessage()?.let { throw IllegalStateException(it) }
        val service = com.myra.assistant.service.TermuxCommandResultService::class.java
        val executionId = com.myra.assistant.service.TermuxCommandResultService.nextExecutionId()
        context.getSharedPreferences(
            com.myra.assistant.service.TermuxCommandResultService.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        ).edit()
            .putBoolean("result_received", false)
            .putInt("pending_execution_id", executionId)
            .putString("pending_task_id", taskId.take(100))
            .putString("task_id", taskId.take(100))
            .putString("stdout", "")
            .putString("stderr", "")
            .putString("errmsg", "")
            .putInt("stdout_original_length", 0)
            .putInt("stderr_original_length", 0)
            .putInt("exit_code", -1)
            .putInt("err_code", -1)
            .putLong("started_at", System.currentTimeMillis())
            .apply()
        val callbackIntent = Intent(context, service).apply {
            putExtra(com.myra.assistant.service.TermuxCommandResultService.EXTRA_EXECUTION_ID, executionId)
            putExtra(com.myra.assistant.service.TermuxCommandResultService.EXTRA_TASK_ID, taskId.take(100))
        }
        val flags = android.app.PendingIntent.FLAG_ONE_SHOT or
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) android.app.PendingIntent.FLAG_MUTABLE else 0
        return android.app.PendingIntent.getService(context, executionId, callbackIntent, flags)
    }

    private suspend fun runNetHunterLabTool(command: AppCommand): ToolExecutionResult {
        val task = com.myra.assistant.security.NetHunterAllowlistedWorkflow.createTask(
            tool = command.params["tool"].orEmpty(),
            target = command.params["target"].orEmpty(),
            rulesPath = command.params["rules_path"].orEmpty(),
            apkPath = command.params["apk_path"].orEmpty(),
            userConfirmedExactScope = command.params["confirmed"] == "true",
        ).getOrElse { return ToolExecutionResult(false, it.message ?: "NetHunter task validation failed.") }
        val installed = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.isSuccess
        if (!installed) return ToolExecutionResult(false, "Termux नहीं मिला; NetHunter command नहीं चलाई गई।")
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई Kali command नहीं चलाई गई।")
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Termux RUN_COMMAND permission नहीं मिली; कोई Kali command नहीं चलाई गई।")
        }
        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA allowlisted NetHunter Rootless task; confirmed target/file")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "NETHUNTER_ALLOWLISTED_LAB_TOOL",
                parameterNames = "tool,target,rules_path,apk_path,confirmed",
                success = true,
                resultSummary = "Handed off ${task.id} to NetHunter CLI for ${task.targetScope}; waiting for Termux callback.",
            )
            ToolExecutionResult(
                true,
                "${task.title} का command NetHunter Rootless को दिया गया। Target: ${task.targetScope}. Result callback pending है; command completion, exit code और stdout/stderr बाद में get_last_nethunter_task_result से पढ़ें। पहले termux-preflight और NetHunter preflight चलाकर missing packages/storage देखें। Rootless proot है; Android root/custom kernel/native Wi-Fi injection नहीं देता।",
            )
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "NetHunter command handoff असफल: ${it.message ?: "unknown error"}")
        }
    }


    private fun getLastNetHunterResult(): ToolExecutionResult {
        val prefs = context.getSharedPreferences(
            com.myra.assistant.service.TermuxCommandResultService.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        if (!prefs.getBoolean("result_received", false)) {
            val pendingTask = prefs.getString("pending_task_id", "unknown").orEmpty()
            val bridgeError = prefs.getString("errmsg", "").orEmpty().take(800)
            val startedAt = prefs.getLong("started_at", 0L)
            val age = if (startedAt > 0L) ((System.currentTimeMillis() - startedAt).coerceAtLeast(0L) / 1000L) else -1L
            return ToolExecutionResult(false, "अभी Termux result callback नहीं आया। Pending task: $pendingTask; wait: ${if (age >= 0L) "$age seconds" else "unknown"}। ${if (bridgeError.isNotBlank()) "Bridge: $bridgeError। " else ""}Termux session पूरा होने दें; MYRA command को अपने-आप repeat नहीं करेगा। अगर callback नहीं आता, Termux में allow-external-apps=true और RUN_COMMAND permission जाँचें।")
        }
        val output = prefs.getString("stdout", "").orEmpty().take(7000)
        val error = prefs.getString("stderr", "").orEmpty().take(2500)
        val outputOriginalLength = prefs.getInt("stdout_original_length", output.length)
        val errorOriginalLength = prefs.getInt("stderr_original_length", error.length)
        val exitCode = prefs.getInt("exit_code", -1)
        val errCode = prefs.getInt("err_code", -1)
        val errMsg = prefs.getString("errmsg", "").orEmpty().take(1200)
        val taskId = prefs.getString("task_id", "unknown").orEmpty()
        val receivedAt = prefs.getLong("received_at", 0L)
        val status = when {
            errCode != -1 -> "Termux bridge error $errCode"
            exitCode == 0 -> "process completed with exit code 0"
            exitCode > 0 -> "process failed with exit code $exitCode"
            else -> "process status unknown (no valid exit code)"
        }
        val preflightLines = (output + "\n" + error).lineSequence()
            .filter { it.startsWith("MISSING ") || it.startsWith("AVAILABLE ") || it.startsWith("MISSING_TOOL:") || it.startsWith("TARGET_FILE_MISSING:") || it.startsWith("TARGET_TOO_LARGE:") || it.startsWith("OUTPUT_VERIFIED_DIR:") || it.startsWith("OUTPUT_MISSING_DIR:") || it.startsWith("OUTPUT_ALREADY_EXISTS:") || it.startsWith("OUTPUT_PARENT_NOT_WRITABLE:") || it.startsWith("OUTPUT_PARENT_SYMLINK_BLOCKED:") || it.startsWith("DOWNLOADS_READABLE ") || it.startsWith("DOWNLOADS_WRITABLE ") || it.startsWith("ANALYSIS_OUTPUT_WRITABLE ") || it.startsWith("TARGET_SYMLINK_BLOCKED:") || it.startsWith("RULES_FILE_MISSING_OR_SYMLINK:") || it.startsWith("RULES_FILE_TOO_LARGE:") }
            .take(20).toList()
        val verification = when {
            output.contains("MISSING_TOOL:") ->
                "Missing Kali/NetHunter executable: " + output.lineSequence().firstOrNull { it.contains("MISSING_TOOL:") }.orEmpty()
            output.contains("TARGET_FILE_MISSING:") ->
                "The selected local file does not exist or is not readable by NetHunter Rootless."
            output.contains("TARGET_TOO_LARGE:") ->
                "The selected file exceeds the fixed safe size limit: " + output.lineSequence().firstOrNull { it.contains("TARGET_TOO_LARGE:") }.orEmpty()
            output.contains("TARGET_SYMLINK_BLOCKED:") ->
                "The selected target is a symbolic link; MYRA refuses to follow it."
            output.contains("RULES_FILE_MISSING_OR_SYMLINK:") ->
                "The selected YARA rules file is missing or is a symbolic link."
            output.contains("RULES_FILE_TOO_LARGE:") ->
                "The selected YARA rules file exceeds the 5 MB limit."
            output.contains("OUTPUT_PARENT_SYMLINK_BLOCKED:") ->
                "APK analysis output folder is a symbolic link; MYRA refuses to write through it."
            output.contains("OUTPUT_PARENT_NOT_WRITABLE:") ->
                "APK analysis output parent is not writable in shared Downloads; run termux-setup-storage and confirm storage permission."
            output.contains("OUTPUT_ALREADY_EXISTS:") ->
                "Analysis output folder already exists; MYRA refused to overwrite it. Rename or archive the previous result before retrying."
            output.contains("OUTPUT_MISSING_DIR:") ->
                "The analyzer exited without creating its expected output directory; treat this run as failed."
            taskId.contains("preflight") && preflightLines.isNotEmpty() ->
                "Availability report: " + preflightLines.joinToString("; ")
            exitCode == 0 && (taskId.contains("apktool") || taskId.contains("jadx")) && output.contains("OUTPUT_VERIFIED_DIR:") ->
                "APK analysis command completed and its output directory was confirmed present: " + output.lineSequence().first { it.contains("OUTPUT_VERIFIED_DIR:") }
            exitCode == 0 && taskId.contains("yara") && output.lineSequence().all { it.isBlank() || it == "TOOL_EXECUTION_VERIFIED:yara" } ->
                "YARA process exited 0 with no matching-rule lines; this usually means no rule matched, not that the file is certified safe."
            exitCode == 0 && taskId.contains("sqlmap") && !output.contains("banner", ignoreCase = true) ->
                "SQLMap exited 0, but no recognizable banner text was found; inspect the transcript before interpreting it."
            exitCode == 0 -> "Command returned exit code 0. Review stdout/stderr; this is not independent validation of findings."
            else -> "Command did not report successful completion. Check missing-package, permission, path, and tool errors below."
        }
        return ToolExecutionResult(errCode == -1 && exitCode == 0, buildString {
            appendLine("Latest external tool task: $taskId")
            appendLine("Status: $status")
            appendLine("Result received: ${if (receivedAt > 0L) java.text.DateFormat.getDateTimeInstance().format(java.util.Date(receivedAt)) else "unknown"}")
            appendLine(verification)
            if (errMsg.isNotBlank()) appendLine("Termux error: $errMsg")
            if (output.isNotBlank()) appendLine("stdout/transcript:\n$output")
            if (error.isNotBlank()) appendLine("stderr:\n$error")
            if (outputOriginalLength > output.length) appendLine("stdout truncated: stored ${output.length} of $outputOriginalLength characters.")
            if (errorOriginalLength > error.length) appendLine("stderr truncated: stored ${error.length} of $errorOriginalLength characters.")
            if (output.isBlank() && error.isBlank()) appendLine("No output text was returned.")
            append("Captured process metadata only; MYRA does not certify security findings or independently verify generated APK-analysis artifacts.")
        })
    }

    private suspend fun runTermuxAuthorizedPortScan(
        cidr: String,
        confirmed: Boolean,
    ): ToolExecutionResult {
        val task = com.myra.assistant.security.TermuxAllowlistedWorkflow
            .createPrivateNetworkTopPortScan(cidr, confirmed)
            .getOrElse { return ToolExecutionResult(false, it.message ?: "यह private network scope स्वीकार नहीं हुआ।") }
        val installed = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.isSuccess
        if (!installed) return ToolExecutionResult(false, "Termux स्थापित नहीं है; कोई port scan नहीं चलाई गई।")
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई scan नहीं चलाई गई।")
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(false, "Termux RUN_COMMAND अनुमति नहीं मिली; कोई scan नहीं चलाई गई।")
        }
        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA confirmed bounded private-network top-20 TCP check")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "TERMUX_AUTHORIZED_TOP20_TCP",
                parameterNames = "cidr,confirmed",
                success = true,
                resultSummary = "Handed off fixed Nmap top-20 TCP check for ${task.targetScope}; result not verified.",
            )
            ToolExecutionResult(
                true,
                "Confirmed private range ${task.targetScope} के लिए fixed Nmap top-20 TCP check Termux को दिया गया। केवल common 20 ports, slow timing, और limited retry profile है; कोई exploit/script/version scan नहीं। Result callback pending है; get_last_nethunter_task_result से output और exit code पढ़ें। allow-external-apps=true आवश्यक है।",
            )
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "Nmap handoff असफल: ${it.message ?: "unknown error"}; scan completion confirm नहीं है।")
        }
    }

    private suspend fun runTermuxAllowlistedTask(
        cidr: String,
        confirmed: Boolean,
    ): ToolExecutionResult {
        val task = com.myra.assistant.security.TermuxAllowlistedWorkflow
            .createPrivateNetworkHostDiscovery(cidr, confirmed)
            .getOrElse {
                return ToolExecutionResult(false, it.message ?: "यह network scope allowlist में स्वीकार नहीं है।")
            }

        val termuxInstalled = runCatching {
            context.packageManager.getPackageInfo("com.termux", 0)
        }.isSuccess
        if (!termuxInstalled) {
            return ToolExecutionResult(false, "Termux ऐप नहीं मिला। पहले आधिकारिक Termux ऐप स्थापित करें; MYRA ने कोई कमांड नहीं चलाई।")
        }
        if (!isTermuxRunCommandVersionSupported()) return ToolExecutionResult(false, "इस Termux version में RUN_COMMAND result callback समर्थित नहीं है। Termux 0.109 या नया version अपडेट करें; कोई scan नहीं चलाई गई।")

        val permission = "com.termux.permission.RUN_COMMAND"
        if (context.checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return ToolExecutionResult(
                false,
                "Termux command permission अभी नहीं मिली। Android App Info → MYRA → Permissions → Additional permissions में 'Run commands in Termux environment' अनुमति दें। MYRA ने कोई कमांड नहीं चलाई।",
            )
        }

        pendingExternalTaskMessage()?.let { return ToolExecutionResult(false, it) }
        return runCatching {
            val resultPendingIntent = createTermuxResultPendingIntent(task.id)
            val intent = android.content.Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", task.commandPath)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", task.arguments.toTypedArray())
                putExtra("com.termux.RUN_COMMAND_WORKDIR", task.workingDirectory)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", resultPendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", task.title)
                putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "MYRA confirmed bounded private-network host discovery")
            }
            context.startService(intent)
            myraRepo.recordActionOutcome(
                commandType = "TERMUX_ALLOWLISTED_NMAP_DISCOVERY",
                parameterNames = "cidr",
                success = true,
                resultSummary = "Handed off fixed Nmap -sn profile to Termux for ${task.targetScope}; execution result not yet verified.",
            )
            ToolExecutionResult(
                true,
                "MYRA ने केवल allowlisted Nmap host-discovery request Termux को दिया है: ${task.targetScope}। Termux में 'allow-external-apps=true' भी चालू होना चाहिए। Result callback pending है; get_last_nethunter_task_result से transcript और exit code पढ़ें।",
            )
        }.getOrElse {
            clearPendingExternalTask(task.id)
            ToolExecutionResult(false, "Termux handoff असफल रहा: ${it.message ?: "Android ने service start नहीं होने दी"}। कोई scan completion confirm नहीं है।")
        }
    }

    private suspend fun getSecurityFindingHistory(): ToolExecutionResult {
        val findings = myraRepo.getRecentSecurityFindings(20)
        if (findings.isEmpty()) {
            return ToolExecutionResult(true, "Security Finding History अभी खाली है। पहले run_security_monitor चलाकर MYRA की read-only जाँच करें।")
        }
        val lines = findings.mapIndexed { index, finding ->
            val seen = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(finding.lastSeenAt))
            "${index + 1}. [${finding.severity}] ${finding.title} — status: ${finding.status}; last seen: $seen. ${finding.detail}"
        }
        return ToolExecutionResult(
            true,
            (listOf("MYRA Security Finding History (latest ${findings.size})") + lines).joinToString("\n"),
        )
    }

    private suspend fun runSecurityMonitor(): ToolExecutionResult {
        val packageInfo = context.applicationInfo
        val isDebuggable = (packageInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val backupAllowed = (packageInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val testOnly = (packageInfo.flags and android.content.pm.ApplicationInfo.FLAG_TEST_ONLY) != 0
        val targetSdk = packageInfo.targetSdkVersion
        val permissionChecks = listOf(
            "MICROPHONE" to android.Manifest.permission.RECORD_AUDIO,
            "CONTACTS" to android.Manifest.permission.READ_CONTACTS,
            "PHONE_CALL" to android.Manifest.permission.CALL_PHONE,
            "SMS" to android.Manifest.permission.SEND_SMS,
            "LOCATION" to android.Manifest.permission.ACCESS_FINE_LOCATION,
            "PHONE_STATE" to android.Manifest.permission.READ_PHONE_STATE,
        )
        val grantedPermissions = permissionChecks.mapNotNull { (label, permission) ->
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    permission,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) label else null
        }
        val networkReport = runCatching {
            com.myra.assistant.security.NetworkEnvironmentInspector(context).inspect()
        }.getOrElse { "Network validation details unavailable from Android." }

        if (isDebuggable) {
            myraRepo.recordSecurityFinding(
                findingKey = "MYRA_DEBUGGABLE_BUILD",
                category = "APP",
                severity = "INFO",
                title = "MYRA is running a debuggable build",
                detail = "This build permits Android debugging features. Use a release-signed non-debuggable APK for normal distribution.",
                source = "Android ApplicationInfo",
            )
        }
        if (backupAllowed) {
            myraRepo.recordSecurityFinding(
                findingKey = "MYRA_BACKUP_POLICY",
                category = "APP",
                severity = "LOW",
                title = "MYRA app backup is enabled",
                detail = "Android ApplicationInfo reports allowBackup enabled. Review backup/data-extraction rules and ensure sensitive local data remains encrypted and excluded where required.",
                source = "Android ApplicationInfo",
            )
        }
        if (testOnly) {
            myraRepo.recordSecurityFinding(
                findingKey = "MYRA_TEST_ONLY_PACKAGE",
                category = "APP",
                severity = "INFO",
                title = "MYRA package is marked test-only",
                detail = "This package is marked for test installation and may not be suitable for normal distribution.",
                source = "Android ApplicationInfo",
            )
        }
        myraRepo.recordSecurityFinding(
            findingKey = "MYRA_PERMISSION_POSTURE",
            category = "APP",
            severity = "INFO",
            title = "MYRA runtime permission inventory",
            detail = if (grantedPermissions.isEmpty()) {
                "No checked sensitive runtime permissions are currently granted."
            } else {
                "Currently granted checked permissions: ${grantedPermissions.joinToString()}."
            },
            source = "Android runtime permission manager",
        )
        if (networkReport.contains("Android validation: not validated")) {
            myraRepo.recordSecurityFinding(
                findingKey = "CURRENT_NETWORK_NOT_VALIDATED",
                category = "NETWORK",
                severity = "INFO",
                title = "Android has not validated the current network",
                detail = "Android did not report validated internet access for the active network. This can occur on captive portals or offline local networks; it is not proof of an attack.",
                source = "Android ConnectivityManager",
            )
        }

        val report = listOf(
            "MYRA Security Monitor (read-only)",
            "Scope: MYRA app package and Android active-network metadata only.",
            "Build debuggable: ${if (isDebuggable) "yes" else "no"}",
            "Package test-only: ${if (testOnly) "yes" else "no"}",
            "Android target SDK: $targetSdk",
            "App backup policy: ${if (backupAllowed) "enabled (review backup/data-extraction rules)" else "disabled by package flag"}",
            "Checked runtime permissions granted: ${grantedPermissions.takeIf { it.isNotEmpty() }?.joinToString() ?: "none"}",
            networkReport,
            "Findings saved to encrypted local Security Finding History.",
            "Other installed apps: not inspected.",
            "Malware/file scan: not run.",
            "Other-device discovery, scan, probe, and connection: not performed.",
        ).joinToString("\n")
        return ToolExecutionResult(true, report)
    }

    private fun getVoiceReliabilityStatus(): ToolExecutionResult {
        val microphoneGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val notificationsGranted = android.os.Build.VERSION.SDK_INT < 33 ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val powerManager = context.getSystemService(android.os.PowerManager::class.java)
        val batteryExempt = runCatching {
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M ||
                powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        val deviceIdle = runCatching { android.os.Build.VERSION.SDK_INT >= 23 && powerManager?.isDeviceIdleMode == true }.getOrDefault(false)
        val powerSave = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
        val screenInteractive = runCatching { powerManager?.isInteractive == true }.getOrDefault(false)
        val accessibilityEnabled = com.myra.assistant.service.AccessibilityHelperService.isEnabled(context)
        val accessibilityConnected = com.myra.assistant.service.AccessibilityHelperService.instance != null
        val keyguardLocked = runCatching {
            context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true
        }.getOrDefault(false)
        val locationManager = context.getSystemService(android.location.LocationManager::class.java)
        val locationEnabled = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 28) locationManager?.isLocationEnabled == true
            else locationManager?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) == true ||
                locationManager?.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) == true
        }.getOrDefault(false)
        val locationPermission = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val smsDraftHandlerAvailable = runCatching {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
            ) != null
        }.getOrDefault(false)
        val callPermission = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_PHONE_STATE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val wakeRunning = com.myra.assistant.service.WakeWordService.isRunning
        val liveRunning = com.myra.assistant.service.MyraLiveAudioService.isRunning
        val callMonitorRunning = com.myra.assistant.service.CallMonitorService.isRunning
        val wakeStatus = com.myra.assistant.service.WakeWordService.statusNote.value
        val gpsPrefs = context.getSharedPreferences(
            com.myra.assistant.service.MyraGpsMonitoringService.PREFS,
            android.content.Context.MODE_PRIVATE,
        )
        val gpsMonitorReportedRunning = gpsPrefs.getBoolean(
            com.myra.assistant.service.MyraGpsMonitoringService.KEY_SERVICE_RUNNING,
            false,
        )
        val gpsHasActiveFix = gpsPrefs.getBoolean(
            com.myra.assistant.service.MyraGpsMonitoringService.KEY_ACTIVE,
            false,
        )
        val lastGpsFixAt = gpsPrefs.getLong(com.myra.assistant.service.MyraGpsMonitoringService.KEY_TIME, 0L)
        val gpsFixAge = if (lastGpsFixAt > 0L) {
            ((System.currentTimeMillis() - lastGpsFixAt).coerceAtLeast(0L) / 1000L).toString() + " seconds ago"
        } else {
            "no location fix recorded"
        }
        val report = listOf(
            "MYRA background voice and monitoring reliability (read-only)",
            "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}; Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            "Screen interactive now: ${if (screenInteractive) "yes" else "no"}",
            "Keyguard/device locked now: ${if (keyguardLocked) "yes" else "no"}",
            "Android Doze/device-idle now: ${if (deviceIdle) "active" else "not active"}",
            "Battery Saver now: ${if (powerSave) "ON" else "OFF"}",
            "Microphone permission: ${if (microphoneGranted) "granted" else "missing"}",
            "Notification permission: ${if (notificationsGranted) "granted" else "missing"}",
            "Offline wake-word service: ${if (wakeRunning) "running" else "not running"}",
            "Wake worker thread: ${if (com.myra.assistant.service.WakeWordService.isWorkerActive) "active" else "inactive"}",
            "AudioRecord capture: ${if (com.myra.assistant.service.WakeWordService.isAudioCaptureActive) "recording" else "not recording"}",
            "CPU wake lock: ${if (com.myra.assistant.service.WakeWordService.isCpuWakeLockHeld) "held" else "not held"}",
            "Wake-word auto-start after reboot: not enabled; Android restricts background microphone foreground-service starts after boot, so user must start listening from MYRA.",
            "Wake-word service note: ${wakeStatus.take(240)}",
            "Gemini Live foreground service wrapper: ${if (liveRunning) "running" else "not running"}",
            "Gemini Live WebSocket/session connectivity: not verified by the foreground service flag.",
            "Call monitor service: ${if (callMonitorRunning) "running" else "not running"}",
            "GPS monitor last reported service state: ${if (gpsMonitorReportedRunning) "running" else "not running"}",
            "GPS last location update active flag: ${if (gpsHasActiveFix) "active" else "inactive"}",
            "GPS last fix age: $gpsFixAge",
            "Battery optimization exemption: ${if (batteryExempt) "enabled" else "not exempted / not confirmed"}",
            "Accessibility service setting: ${if (accessibilityEnabled) "enabled" else "disabled"}",
            "Accessibility service connected in process: ${if (accessibilityConnected) "yes" else "no / not observable"}",
            "Location permission: ${if (locationPermission) "granted" else "missing"}",
            "System Location switch: ${if (locationEnabled) "ON" else "OFF / not observable"}",
            "SOS SMS-draft handler: ${if (smsDraftHandlerAvailable) "available" else "no compatible SMS app handler found"}",
            "SOS readiness: MYRA can only prepare an SMS draft after a saved Prime Contact is available; user review and manual Send remain mandatory.",
            "Phone-state permission: ${if (callPermission) "granted" else "missing"}",
            "Screen-off UI automation: blocked/unverified whenever display is off or Keyguard is locked; visible unlocked foreground screen and connected Accessibility service are required for WhatsApp/YouTube/Facebook/Instagram actions.",
            "Screen-off voice: worker/audio/wake-lock flags are sampled now; they do not prove wake-word detection or Gemini Live response while locked. Android/OEM battery policy, microphone FGS rules and Doze can still interrupt it.",
            "SOS delivery: confirmation screen opens a prepared SMS draft; the user must review and press Send. No automatic SMS is sent, including when screen is off.",
            "AudioEngine and voice configuration: not modified by this diagnostic.",
            "Service flags are process/device status indicators, not proof of successful microphone, call, GPS, or screen-off operation.",
        ).joinToString("\n")
        return ToolExecutionResult(true, report)
    }

    private fun getLocalNetworkStatus(): ToolExecutionResult {
        return runCatching {
            val report = com.myra.assistant.security.NetworkEnvironmentInspector(context).inspect()
            ToolExecutionResult(true, report)
        }.getOrElse {
            ToolExecutionResult(false, "Current network details are unavailable: ${it.message ?: "Android did not provide network information."}")
        }
    }

    private fun validateNetworkScope(cidr: String, confirmed: Boolean): ToolExecutionResult {
        if (cidr.isBlank() || cidr.length > 32) {
            return ToolExecutionResult(false, "कृपया सही private IPv4 CIDR दें, जैसे 192.168.43.0/24।")
        }
        return AuthorizedNetworkScope.create(cidr, confirmed).fold(
            onSuccess = { scope ->
                ToolExecutionResult(
                    true,
                    "Network scope स्वीकार हुआ: ${scope.networkAddress}/${scope.prefixLength}; संभावित host range ${scope.firstHostAddress} से ${scope.lastHostAddress} (${scope.hostCount} hosts)। यह केवल scope validation है—अभी कोई device scan या connection नहीं किया गया।",
                )
            },
            onFailure = { error ->
                ToolExecutionResult(false, error.message ?: "यह network scope स्वीकार नहीं किया गया।")
            },
        )
    }

    private suspend fun sendSosAlert(): ToolExecutionResult {
        val contact = settingsRepo.getPrimeContacts().firstOrNull()
            ?: return ToolExecutionResult(
                false,
                "SOS सेट करने के लिए पहले MYRA Settings में Prime Contacts के अंदर किसी भरोसेमंद व्यक्ति का नंबर जोड़ें।",
            )
        val candidateLocation = runCatching { getBestCurrentLocation() }.getOrNull()
        val location = candidateLocation?.takeIf {
            val ageNanos = SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos
            ageNanos in 0..(5L * 60L * 1_000_000_000L) && (!it.hasAccuracy() || it.accuracy <= 1_000f)
        }
        val locationText = if (location != null) {
            "\nमेरी वर्तमान लोकेशन: https://maps.google.com/?q=${location.latitude},${location.longitude}"
        } else {
            "\nमेरी वर्तमान लोकेशन अभी उपलब्ध नहीं है।"
        }
        val message = "SOS! मुझे तुरंत मदद चाहिए। कृपया मुझसे संपर्क करें।$locationText"
        val draft = launchSmsDraft(contact.name, contact.number, message)
        return if (draft.success) {
            ToolExecutionResult(
                true,
                "SOS संदेश ${contact.name} के लिए SMS ऐप में तैयार है। लोकेशन ${if (location != null) "जोड़ी गई है" else "नहीं मिल सकी"}। कृपया संदेश देखकर Send दबाएँ; MYRA ने अभी SMS नहीं भेजा है।",
            )
        } else draft
    }

    private suspend fun draftSms(target: String, message: String): ToolExecutionResult {
        val clean = target.trim()
        if (clean.isEmpty()) return ToolExecutionResult(false, "Please specify SMS recipient.")
        val resolved = resolvePhoneNumber(clean)
            ?: return ToolExecutionResult(false, "Contact '$clean' not found, ambiguous, or Contacts permission missing. If there are duplicate names, specify the exact phone number.")
        return launchSmsDraft(resolved.first, resolved.second, message)
    }

    private suspend fun launchSmsDraft(displayName: String, number: String, message: String): ToolExecutionResult {
        return withContext(Dispatchers.Main) {
            runCatching {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                    putExtra("sms_body", message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ToolExecutionResult(true, "Opened SMS draft for $displayName.")
            }.getOrElse {
                ToolExecutionResult(false, "No SMS app available: ${it.message}")
            }
        }
    }

    private suspend fun openWhatsApp(target: String, message: String, voiceCallHandoff: Boolean = false): ToolExecutionResult {
        val clean = target.trim()
        if (clean.isEmpty()) return ToolExecutionResult(false, "कृपया WhatsApp संपर्क का नाम बताइए।")
        // WhatsApp can search its own exact chat list; READ_CONTACTS is not
        // a hard dependency for WhatsApp messaging or chat opening.
        val resolvedName = resolvePhoneNumber(clean)?.first ?: clean
        val service = AccessibilityHelperService.instance
        if (!AccessibilityHelperService.isEnabled(context) || service == null) {
            return ToolExecutionResult(false, "WhatsApp के अंदर संपर्क खोजने और संदेश लिखने के लिए MYRA Accessibility अनुमति चालू करें।")
        }
        val whatsappPackage = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            context.packageManager.getLaunchIntentForPackage(it) != null
        } ?: return ToolExecutionResult(false, "इस फोन में WhatsApp या WhatsApp Business इंस्टॉल नहीं मिला।")
        return withContext(Dispatchers.Main) {
            runCatching {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(whatsappPackage)
                    ?: return@runCatching ToolExecutionResult(false, "WhatsApp का launch activity उपलब्ध नहीं है।")
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)

                var foreground = false
                for (attempt in 0 until 30) {
                    delay(300L)
                    val current = AccessibilityHelperService.instance ?: break
                    if (current.isWhatsAppForeground()) {
                        foreground = true
                        if (current.hasWhatsAppUserActionGate()) {
                            return@runCatching ToolExecutionResult(false, "WhatsApp ने login/verification/security screen दिखाई है। इसे स्वयं पूरा करें; MYRA आगे नहीं बढ़ेगी।")
                        }
                        break
                    }
                }
                if (!foreground) return@runCatching ToolExecutionResult(false, "WhatsApp foreground में नहीं आया; कोई संपर्क या संदेश नहीं चुना गया।")

                val current = AccessibilityHelperService.instance
                    ?: return@runCatching ToolExecutionResult(false, "MYRA Accessibility service उपलब्ध नहीं है।")
                var searchFocused = false
                for (attempt in 0 until 15) {
                    if (!current.isWhatsAppForeground() || current.hasWhatsAppUserActionGate()) break
                    if (current.focusWhatsAppSearchField()) {
                        searchFocused = true
                        break
                    }
                    delay(350L)
                }
                if (!searchFocused) return@runCatching ToolExecutionResult(false, "WhatsApp का Search control इस version/screen पर uniquely verify नहीं हुआ। कोई गलत chat नहीं खोली गई।")
                delay(300L)
                val searchQuery = resolvedName.ifBlank { clean }
                if (!current.typeWhatsAppSearchQuery(searchQuery)) {
                    return@runCatching ToolExecutionResult(false, "WhatsApp Search field में '$searchQuery' सुरक्षित तरीके से नहीं डाला जा सका।")
                }

                var chatOpened = false
                for (attempt in 0 until 20) {
                    delay(350L)
                    if (!current.isWhatsAppForeground() || current.hasWhatsAppUserActionGate()) break
                    if (current.openExactWhatsAppSearchResult(searchQuery)) {
                        chatOpened = true
                        break
                    }
                }
                if (!chatOpened) {
                    return@runCatching ToolExecutionResult(false, "Search में '$searchQuery' का एक ही exact contact result नहीं मिला। कृपया संपर्क का पूरा/अलग नाम बताइए; कोई संदेश नहीं भेजा गया।")
                }
                var chatReady = false
                for (attempt in 0 until 20) {
                    delay(250L)
                    if (!current.isWhatsAppForeground() || current.hasWhatsAppUserActionGate()) break
                    if (current.isWhatsAppChatOpen()) {
                        chatReady = true
                        break
                    }
                }
                if (!chatReady) {
                    return@runCatching ToolExecutionResult(false, "Search result चुनने के बाद नई WhatsApp conversation verify नहीं हुई। कोई message type या send नहीं किया गया।")
                }
                if (voiceCallHandoff) {
                    return@runCatching ToolExecutionResult(true, "'${resolvedName}' की WhatsApp chat खुल गई। कॉल शुरू करने के लिए WhatsApp का Voice Call बटन स्वयं दबाएँ।")
                }
                if (message.isBlank()) {
                    return@runCatching ToolExecutionResult(true, "'${resolvedName}' की WhatsApp chat खुल गई।")
                }

                if (!current.focusWhatsAppComposer()) {
                    return@runCatching ToolExecutionResult(false, "WhatsApp का message composer uniquely नहीं मिला। कोई message type या send नहीं किया गया।")
                }
                delay(200L)
                if (!current.typeTextIntoFocusedSafeField(message)) {
                    return@runCatching ToolExecutionResult(false, "WhatsApp के सुरक्षित message field में पूरा dictated text नहीं डाला जा सका। कोई message send नहीं किया गया।")
                }
                if (!current.isWhatsAppComposerReadyForExactMessage(message)) {
                    return@runCatching ToolExecutionResult(false, "Composer में exact message verify नहीं हुआ। Send नहीं दबाया गया; WhatsApp में draft जाँचें।")
                }
                val sentButtonTapped = current.tapWhatsAppSendForExactMessage(message)
                if (!sentButtonTapped) {
                    return@runCatching ToolExecutionResult(false, "Exact message और unique Send control की अंतिम जाँच सफल नहीं हुई। Send नहीं दबाया गया।")
                }
                var bubbleVerified = false
                for (attempt in 0 until 12) {
                    delay(400L)
                    val fresh = AccessibilityHelperService.instance ?: break
                    if (!fresh.isWhatsAppForeground()) break
                    if (fresh.verifyVisibleWhatsAppMessage(message)) {
                        bubbleVerified = true
                        break
                    }
                }
                if (bubbleVerified) {
                    ToolExecutionResult(true, "आपकी पुष्टि के बाद message WhatsApp chat में दिखाई दे रहा है। Delivery/read ticks की पुष्टि अलग से नहीं हुई है।")
                } else {
                    ToolExecutionResult(false, "Send एक बार दबाया गया, लेकिन message bubble verify नहीं हुआ। Duplicate से बचने के लिए दोबारा Send नहीं किया। WhatsApp में जाँचें।")
                }
            }.getOrElse {
                ToolExecutionResult(false, "WhatsApp कार्रवाई पूरी नहीं हो सकी: ${it.message?.take(180).orEmpty()}")
            }
        }
    }

    private fun resolvePhoneNumber(target: String): Pair<String, String>? {
        val digitsOnly = target.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6 && digitsOnly.count { it.isDigit() } >= 6 && target.none { it.isLetter() }) {
            return target to digitsOnly
        }

        // Normalize spoken honorifics and punctuation, but require complete name tokens.
        // Prefix matches can select a different person (for example Raj -> Rajesh).
        val wantedTokens = WhatsAppSelectors.contactSearchTokens(target)
        if (wantedTokens.isEmpty()) return null
        fun matchesName(name: String): Boolean =
            WhatsAppSelectors.matchesContactName(name, target)

        val primeMatches = settingsRepo.getPrimeContacts()
            .filter { matchesName(it.name) }
            .distinctBy { it.number.filter(Char::isDigit) }
        if (primeMatches.size == 1) return primeMatches.first().name to primeMatches.first().number
        if (primeMatches.size > 1) return null

        val hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val matches = mutableListOf<Pair<String, String>>()
        // Ask Android's Contacts provider to search the whole spoken name first.
        val searchPhrase = wantedTokens.joinToString(" ")
        val filteredUri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            Uri.encode(searchPhrase),
        )
        context.contentResolver.query(
            filteredUri,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                if (matchesName(name)) matches += name to number
            }
        }
        // OEM contact providers can omit partial-name filter results; use a bounded fallback.
        if (matches.isEmpty()) {
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                arrayOf("%${wantedTokens.first()}%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { cursor ->
                var scanned = 0
                while (cursor.moveToNext() && scanned++ < 2000) {
                    val name = cursor.getString(0) ?: continue
                    val number = cursor.getString(1) ?: continue
                    if (matchesName(name)) matches += name to number
                }
            }
        }
        val uniqueMatches = matches.distinctBy { it.second.filter(Char::isDigit) }
        return uniqueMatches.singleOrNull()
    }

    /**
     * Controls one unambiguous active Android media session. Notification Access is
     * required by Android to enumerate sessions; actions are verified before success.
     */
    private suspend fun controlMedia(rawAction: String): ToolExecutionResult =
        withContext(Dispatchers.Main) {
            val action = rawAction.trim().lowercase(Locale.ROOT)
            if (action !in setOf("play", "pause", "next", "previous", "stop")) {
                return@withContext ToolExecutionResult(false, "Media action unsupported. Use play, pause, next, previous, or stop.")
            }
            val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return@withContext ToolExecutionResult(false, "Android Media Session service is unavailable.")
            val controllers = try {
                manager.getActiveSessions(ComponentName(context, MyraNotificationListenerService::class.java))
            } catch (_: SecurityException) {
                return@withContext ToolExecutionResult(false, "Media control के लिए Android Settings में MYRA Notification Access चालू करें।")
            } catch (error: Exception) {
                return@withContext ToolExecutionResult(false, "Active media sessions नहीं पढ़ पाए: " + error.message.orEmpty())
            }
            if (controllers.isEmpty()) {
                return@withContext ToolExecutionResult(false, "अभी कोई active media session नहीं मिला। पहले किसी music/video app में media चलाएँ।")
            }
            val playing = controllers.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            val paused = controllers.filter { it.playbackState?.state == PlaybackState.STATE_PAUSED }
            val selected = when {
                playing.size == 1 -> playing.single()
                playing.size > 1 -> null
                paused.size == 1 -> paused.single()
                paused.size > 1 -> null
                controllers.size == 1 -> controllers.single()
                else -> null
            } ?: return@withContext ToolExecutionResult(false, "एक से अधिक media sessions मिले; MYRA ने गलत app नियंत्रित करने से बचने के लिए कोई action नहीं किया।")
            val oldTitle = selected.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            when (action) {
                "play" -> if (selected.playbackState?.state != PlaybackState.STATE_PLAYING) selected.transportControls.play()
                "pause" -> if (selected.playbackState?.state != PlaybackState.STATE_PAUSED) selected.transportControls.pause()
                "next" -> selected.transportControls.skipToNext()
                "previous" -> selected.transportControls.skipToPrevious()
                "stop" -> selected.transportControls.stop()
            }
            var verified = false
            repeat(20) {
                delay(150L)
                val state = runCatching { selected.playbackState?.state }.getOrNull()
                verified = when (action) {
                    "play" -> state == PlaybackState.STATE_PLAYING
                    "pause" -> state == PlaybackState.STATE_PAUSED
                    "stop" -> state == PlaybackState.STATE_STOPPED
                    "next", "previous" -> {
                        val newTitle = runCatching { selected.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty() }.getOrDefault("")
                        newTitle.isNotBlank() && newTitle != oldTitle
                    }
                    else -> false
                }
                if (verified) return@repeat
            }
            if (verified) ToolExecutionResult(true, "Media action " + action + " verified for " + selected.packageName + ".")
            else ToolExecutionResult(false, "Media action " + action + " was requested, but Android did not expose a confirming playback/track change. MYRA did not retry.")
        }
    private fun adjustVolume(direction: Int): ToolExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult(false, "AudioManager unavailable.")
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI,
        )
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val dirLabel = if (direction == AudioManager.ADJUST_RAISE) "increased" else "decreased"
        return ToolExecutionResult(true, "Media volume $dirLabel ($current/$max).")
    }

    private fun setFlashlight(enable: Boolean): ToolExecutionResult {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ToolExecutionResult(false, "CameraManager unavailable.")
        return runCatching {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolExecutionResult(false, "No camera flash hardware found on this device.")

            cameraManager.setTorchMode(cameraId, enable)
            torchEnabled = enable
            ToolExecutionResult(
                success = true,
                message = if (enable) "Flashlight turned ON." else "Flashlight turned OFF.",
                torchStateChanged = enable,
            )
        }.getOrElse {
            ToolExecutionResult(false, "Could not toggle flashlight: ${it.message}")
        }
    }

    /**
     * Uses the user-enabled Accessibility service to change a single supported
     * Android system switch, then reads the switch again before reporting success.
     */
    /**
     * Generic foreground-app automation. Only inspect, uniquely-labelled safe clicks,
     * and uniquely-labelled switch toggles are supported. No coordinate guessing.
     */
    private suspend fun browserControl(action: String, rawUrl: String): ToolExecutionResult {
        val normalized = action.trim().lowercase(Locale.ROOT)
        if (normalized == "open_url") {
            val uri = runCatching { android.net.Uri.parse(rawUrl.trim()) }.getOrNull()
                ?: return ToolExecutionResult(false, "सही HTTPS URL दीजिए।")
            if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.userInfo != null) {
                return ToolExecutionResult(false, "सुरक्षा के लिए केवल पूरा HTTPS URL खोला जाएगा; HTTP, credentials और invalid URLs ब्लॉक हैं।")
            }
            val opened = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            return if (opened) ToolExecutionResult(true, "HTTPS URL Android के चुने हुए browser में खोला गया। Page content या login state नहीं पढ़ी गई।")
            else ToolExecutionResult(false, "इस HTTPS URL को browser में नहीं खोला जा सका।")
        }
        val service = AccessibilityHelperService.instance
            ?: return ToolExecutionResult(false, "Browser controls के लिए MYRA Accessibility Service सक्रिय होनी चाहिए।")
        if (!AccessibilityHelperService.isEnabled(context)) {
            return ToolExecutionResult(false, "पहले Android Settings → Accessibility में MYRA सेवा चालू करें।")
        }
        val browserPackages = setOf(
            "com.android.chrome", "org.mozilla.firefox", "com.microsoft.emmx",
            "com.brave.browser", "com.sec.android.app.sbrowser", "com.opera.browser",
            "com.opera.mini.native", "com.duckduckgo.mobile.android", "com.vivaldi.browser",
        )
        val foreground = withContext(Dispatchers.Main) { service.currentForegroundPackage() }
        if (foreground == null || foreground !in browserPackages) {
            return ToolExecutionResult(false, "किसी supported browser को पहले foreground में खोलें। MYRA ने दूसरी app पर control नहीं किया।")
        }
        return when (normalized) {
            "inspect" -> {
                val snapshot = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                if (snapshot.isNullOrBlank()) ToolExecutionResult(false, "Browser की visible screen पढ़ी नहीं जा सकी।")
                else ToolExecutionResult(true, snapshot)
            }
            "back" -> {
                val moved = withContext(Dispatchers.Main) { service.goBack() }
                if (moved) ToolExecutionResult(true, "Browser में एक कदम Back हुआ।")
                else ToolExecutionResult(false, "Browser Back action उपलब्ध नहीं हुआ।")
            }
            "scroll_up", "scroll_down" -> {
                val moved = withContext(Dispatchers.Main) {
                    if (normalized == "scroll_up") service.scrollUp() else service.scrollDown()
                }
                if (moved) ToolExecutionResult(true, "Browser page scroll हुआ।")
                else ToolExecutionResult(false, "Browser page में scrollable क्षेत्र नहीं मिला।")
            }
            "refresh" -> {
                val labels = listOf("Reload", "Refresh", "Reload page", "पुनः लोड करें", "रीफ़्रेश")
                var tapped = false
                for (label in labels) {
                    if (withContext(Dispatchers.Main) { service.clickUniqueVisibleAppControl(label) }) {
                        tapped = true
                        break
                    }
                }
                if (tapped) ToolExecutionResult(true, "Browser का visible Reload/Refresh control सक्रिय किया गया। Page load पूरा हुआ या नहीं, यह अलग से verify नहीं हुआ।")
                else ToolExecutionResult(false, "एक unique visible Reload/Refresh control नहीं मिला; कोई अनुमानित tap नहीं किया गया।")
            }
            else -> ToolExecutionResult(false, "Supported browser actions: open_url, inspect, back, scroll_up, scroll_down, refresh.")
        }
    }

    private fun resolveAppPackageForAutomation(rawName: String): String? {
        val query = rawName.trim().lowercase(Locale.ROOT)
        if (query.isBlank()) return null
        val pm = context.packageManager
        val known = KNOWN_APP_PACKAGES.entries.firstOrNull { (name, _) ->
            query == name || query == "$name app"
        }?.value
        if (known != null && pm.getLaunchIntentForPackage(known) != null) return known

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        val matches = activities.filter { info ->
            val label = info.loadLabel(pm).toString().trim().lowercase(Locale.ROOT)
            label == query || label == "$query app"
        }.distinctBy { it.activityInfo.packageName }
        return matches.singleOrNull()?.activityInfo?.packageName
    }

    private suspend fun automateAppScreen(
        action: String,
        label: String,
        enabledRaw: String?,
        text: String,
        direction: String,
        targetApp: String = "",
    ): ToolExecutionResult {
        if (!AccessibilityHelperService.isEnabled(context)) {
            return ToolExecutionResult(false, "पहले Android Settings → Accessibility में MYRA सेवा को अनुमति दें।")
        }
        val service = AccessibilityHelperService.instance
            ?: return ToolExecutionResult(false, "MYRA Accessibility सेवा अभी सक्रिय नहीं है।")

        val normalizedAction = action.trim().lowercase(Locale.ROOT)
        if (targetApp.isBlank()) {
            val currentPackage = withContext(Dispatchers.Main) { service.currentForegroundPackage().orEmpty() }
            if (service.isFinancialOrPaymentAppForAutomation(currentPackage)) {
                return ToolExecutionResult(false, "बैंकिंग/पेमेंट ऐप की स्क्रीन और सेटिंग्स पर MYRA automation सुरक्षा के लिए बंद है। कोई कार्रवाई नहीं की गई।")
            }
        }
        if (targetApp.isNotBlank()) {
            val expectedPackage = resolveAppPackageForAutomation(targetApp)
                ?: return ToolExecutionResult(false, "'$targetApp' का एक स्पष्ट installed app match नहीं मिला। कोई ऐप नहीं खोला गया।")
            if (service.isFinancialOrPaymentAppForAutomation(expectedPackage)) {
                return ToolExecutionResult(false, "बैंकिंग/पेमेंट ऐप की स्क्रीन और सेटिंग्स पर MYRA automation सुरक्षा के लिए बंद है। कोई कार्रवाई नहीं की गई।")
            }
            val launchResult = openApp(targetApp)
            if (!launchResult.success) return launchResult
            var foreground = ""
            for (attempt in 0 until 12) {
                delay(200L)
                foreground = withContext(Dispatchers.Main) { service.currentForegroundPackage().orEmpty() }
                if (foreground == expectedPackage) break
            }
            if (foreground != expectedPackage) {
                return ToolExecutionResult(false, "'$targetApp' को foreground में verify नहीं किया जा सका। किसी दूसरे ऐप की setting नहीं बदली गई।")
            }
        }

        // A screen changing is not proof that Settings opened. Require both the
        // same target app to remain foreground and a settings-specific heading/label.
        fun isVerifiedAppSettingsScreen(snapshot: String?): Boolean {
            val visible = snapshot.orEmpty().lowercase(Locale.ROOT)
            if (visible.isBlank()) return false
            return listOf(
                "settings", "settings & privacy", "settings and privacy",
                "privacy", "preferences", "app settings",
                "सेटिंग", "गोपनीयता", "प्राइवेसी",
            ).any { visible.contains(it) }
        }

        if (normalizedAction == "open_settings" || (normalizedAction == "toggle" && targetApp.isNotBlank())) {
            val beforeSettings = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
            val settingsLabels = listOf(
                "Settings and privacy", "Settings & privacy", "Settings", "App settings",
                "Account settings", "Preferences", "Privacy and security",
                "सेटिंग्स और प्राइवेसी", "सेटिंग और गोपनीयता", "सेटिंग्स और गोपनीयता",
                "गोपनीयता और सुरक्षा", "सेटिंग्स", "सेटिंग",
            )
            var settingsOpened = false
            for (candidate in settingsLabels) {
                if (withContext(Dispatchers.Main) { service.clickUniqueVisibleAppControl(candidate) }) {
                    delay(700L)
                    val after = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                    val stillInTargetApp = withContext(Dispatchers.Main) {
                        service.currentForegroundPackage().orEmpty()
                    }
                    if (stillInTargetApp.isNotBlank() &&
                        stillInTargetApp != "com.android.settings" &&
                        isVerifiedAppSettingsScreen(after) && after != beforeSettings
                    ) {
                        settingsOpened = true
                        break
                    }
                }
            }
            if (!settingsOpened) {
                val menuLabels = listOf(
                    "More", "More options", "Menu", "Options", "Profile", "Your profile", "You",
                    "अधिक", "मेन्यू", "प्रोफ़ाइल",
                )
                for (menu in menuLabels) {
                    if (withContext(Dispatchers.Main) { service.clickUniqueVisibleAppControl(menu) }) {
                        delay(450L)
                        for (candidate in settingsLabels) {
                            val before = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                            if (withContext(Dispatchers.Main) { service.clickUniqueVisibleAppControl(candidate) }) {
                                delay(700L)
                                val after = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                                val stillInTargetApp = withContext(Dispatchers.Main) {
                                    service.currentForegroundPackage().orEmpty()
                                }
                                if (stillInTargetApp.isNotBlank() &&
                                    stillInTargetApp != "com.android.settings" &&
                                    isVerifiedAppSettingsScreen(after) && after != before
                                ) {
                                    settingsOpened = true
                                    break
                                }
                            }
                        }
                        if (settingsOpened) break
                    }
                }
            }
            if (!settingsOpened) {
                val current = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }.orEmpty()
                return ToolExecutionResult(
                    false,
                    "ऐप खुल गया, लेकिन उसकी स्क्रीन पर कोई स्पष्ट Settings/Menu नियंत्रण नहीं मिला। कोई अनुमानित बटन नहीं दबाया गया। स्क्रीन पर दिख रहे विकल्प:\n$current",
                )
            }
            if (normalizedAction == "open_settings") {
                val current = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }.orEmpty()
                if (!isVerifiedAppSettingsScreen(current)) {
                    return ToolExecutionResult(false, "ऐप में कोई स्क्रीन खुली, लेकिन Settings की पहचान स्पष्ट नहीं हुई। इसे सफल नहीं मान रहा हूँ; कोई switch नहीं बदला गया।\n$current")
                }
                return ToolExecutionResult(true, "ऐप की Settings स्क्रीन के संकेत पढ़कर verify किए गए:\n$current")
            }
        }

        return when (normalizedAction) {
            "inspect" -> {
                val snapshot = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                if (snapshot.isNullOrBlank()) ToolExecutionResult(false, "कोई समर्थित foreground ऐप स्क्रीन नहीं मिली।")
                else ToolExecutionResult(true, snapshot)
            }
            "click" -> {
                if (label.isBlank()) return ToolExecutionResult(false, "जिस visible बटन पर क्लिक करना है उसका exact label बताइए।")
                val before = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                    ?: return ToolExecutionResult(false, "पहले target ऐप को foreground में खोलें।")
                val tapped = withContext(Dispatchers.Main) { service.clickUniqueVisibleAppControl(label) }
                if (!tapped) return ToolExecutionResult(false, "इस label का एक unique और सुरक्षित clickable control नहीं मिला; कोई अनुमानित क्लिक नहीं किया गया।")
                delay(650L)
                val after = withContext(Dispatchers.Main) { service.inspectForegroundAppScreen() }
                if (!after.isNullOrBlank() && after != before) ToolExecutionResult(true, "क्लिक के बाद ऐप की स्क्रीन बदली; UI बदलाव दिखाई दिया।\n" + after)
                else ToolExecutionResult(false, "क्लिक स्वीकार हुआ, लेकिन स्क्रीन में सत्यापित बदलाव नहीं दिखा। इसे पूरा हुआ नहीं मान रहा हूँ और दोबारा क्लिक नहीं करूँगा।")
            }
            "toggle" -> {
                if (label.isBlank() || enabledRaw !in setOf("true", "false")) {
                    return ToolExecutionResult(false, "toggle के लिए exact switch label और enabled=true/false दोनों जरूरी हैं।")
                }
                val desired = enabledRaw == "true"
                val clickAccepted = withContext(Dispatchers.Main) { service.setUniqueVisibleAppToggle(label, desired) }
                if (clickAccepted != true) {
                    ToolExecutionResult(false, "इस ऐप में '$label' का एक unique, readable switch नहीं मिला या Android ने क्लिक स्वीकार नहीं किया। कोई अनुमानित क्लिक नहीं किया गया।")
                } else {
                    delay(500L)
                    val actual = withContext(Dispatchers.Main) { service.readUniqueVisibleAppToggle(label) }
                    if (actual == desired) ToolExecutionResult(true, "ऐप का '$label' switch " + if (desired) "ON" else "OFF" + " हो गया है; नई स्थिति दोबारा पढ़कर verify की गई।")
                    else ToolExecutionResult(false, "Switch पर क्लिक स्वीकार हुआ, लेकिन नई स्थिति verify नहीं हुई। MYRA इसे सफल नहीं बताएगी और दोबारा क्लिक नहीं करेगी।")
                }
            }
            "type" -> {
                if (text.isBlank()) return ToolExecutionResult(false, "सर्च या फ़ील्ड में डालने के लिए टेक्स्ट नहीं मिला।")
                val typed = withContext(Dispatchers.Main) { service.typeTextIntoFocusedSafeField(text) }
                if (typed) ToolExecutionResult(true, "दिया गया टेक्स्ट सुरक्षित फ़ोकस वाले फ़ील्ड में डाल दिया गया।")
                else ToolExecutionResult(false, "टेक्स्ट नहीं डाला: सुरक्षित फ़ोकस फ़ील्ड नहीं मिला या यह लॉगिन/OTP/बैंकिंग जैसी संरक्षित स्क्रीन है।")
            }
            "scroll" -> {
                val moved = withContext(Dispatchers.Main) {
                    when (direction.trim().lowercase(Locale.ROOT)) {
                        "up" -> service.scrollUp()
                        "down" -> service.scrollDown()
                        else -> false
                    }
                }
                if (moved) ToolExecutionResult(true, "स्क्रीन स्क्रॉल हुई।")
                else ToolExecutionResult(false, "इस स्क्रीन पर स्क्रॉल करने योग्य क्षेत्र नहीं मिला।")
            }
            "back" -> {
                val moved = withContext(Dispatchers.Main) { service.goBack() }
                if (moved) ToolExecutionResult(true, "एक कदम पीछे गया।")
                else ToolExecutionResult(false, "Android Back action पूरा नहीं हो सका।")
            }
            else -> ToolExecutionResult(false, "समर्थित action: inspect, click, toggle, type, scroll, back.")
        }
    }

    private suspend fun setDeviceSetting(setting: String, enabled: Boolean): ToolExecutionResult {
        val normalized = setting.trim().lowercase(Locale.ROOT)
        val spec = when (normalized) {
            "location" -> Triple(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                listOf("Use location", "Location", "स्थान का उपयोग करें", "स्थान"),
                "Location",
            )
            "wifi" -> Triple(
                Intent(Settings.ACTION_WIFI_SETTINGS),
                listOf("Wi-Fi", "Wi-Fi on", "Use Wi-Fi", "वाई-फ़ाई", "वाई फाई"),
                "Wi-Fi",
            )
            "bluetooth" -> Triple(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                listOf("Bluetooth", "Use Bluetooth", "ब्लूटूथ"),
                "Bluetooth",
            )
            else -> return ToolExecutionResult(false, "यह setting समर्थित नहीं है। अभी Location, Wi-Fi और Bluetooth उपलब्ध हैं।")
        }

        if (!AccessibilityHelperService.isEnabled(context)) {
            return ToolExecutionResult(
                false,
                "MYRA की Accessibility Service अभी चालू नहीं है। पहले Android Settings → Accessibility में MYRA को एक बार अनुमति दें; उसके बाद MYRA स्वयं समर्थित स्विच क्लिक और verify कर सकेगी।",
            )
        }
        if (AccessibilityHelperService.instance == null) {
            return ToolExecutionResult(false, "Accessibility अनुमति चालू दिख रही है, लेकिन MYRA service अभी जुड़ी नहीं है। MYRA को दोबारा खोलकर कोशिश करें।")
        }

        val opened = withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(spec.first.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrElse { false }
        }
        if (!opened) return ToolExecutionResult(false, "${spec.third} settings नहीं खुल सकीं।")
        delay(1100L)
        val clicked = withContext(Dispatchers.Main) {
            AccessibilityHelperService.instance?.setVisibleSystemToggle(spec.second, enabled)
        }
        if (clicked != true) {
            return ToolExecutionResult(
                false,
                "${spec.third} स्क्रीन खुली, लेकिन MYRA को एक unique और सुरक्षित switch नहीं मिला। कोई अनुमानित क्लिक नहीं किया गया।",
            )
        }
        delay(750L)
        val verified = withContext(Dispatchers.Main) {
            AccessibilityHelperService.instance?.readVisibleSystemToggle(spec.second)
        }
        return if (verified == enabled) {
            ToolExecutionResult(
                true,
                "${spec.third} ${if (enabled) "ON" else "OFF"} हो गया है। MYRA ने स्क्रीन पर switch की स्थिति दोबारा पढ़कर verify की।",
            )
        } else {
            ToolExecutionResult(
                false,
                "${spec.third} switch पर क्लिक करने की कोशिश हुई, लेकिन नई स्थिति verify नहीं हुई। MYRA इसे सफल नहीं बताएगी।",
            )
        }
    }


    /**
     * Read-only permission audit. Android remains the authority for granting access.
     */
    private suspend fun checkMyraPermissions(): ToolExecutionResult {
        val checks = mutableListOf<Pair<String, Boolean>>()
        fun runtime(label: String, permission: String) {
            checks += label to (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
        }
        runtime("Microphone", Manifest.permission.RECORD_AUDIO)
        runtime("Camera", Manifest.permission.CAMERA)
        runtime("Contacts", Manifest.permission.READ_CONTACTS)
        runtime("Phone calls", Manifest.permission.CALL_PHONE)
        runtime("Precise location", Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runtime("Notifications", Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runtime("Gallery images", Manifest.permission.READ_MEDIA_IMAGES)
        else runtime("Gallery storage", Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runtime("Bluetooth nearby devices", Manifest.permission.BLUETOOTH_CONNECT)

        checks += "MYRA Accessibility" to AccessibilityHelperService.isEnabled(context)
        val enabledListeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        val listenerComponent = android.content.ComponentName(context, MyraNotificationListenerService::class.java).flattenToString()
        checks += "Notification access" to enabledListeners.contains(listenerComponent)
        checks += "Display over other apps" to (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context))
        val locationEnabled = runCatching {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) manager.isLocationEnabled
            else manager.isProviderEnabled(LocationManager.GPS_PROVIDER) || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
        checks += "Device Location switch" to locationEnabled

        val granted = checks.count { it.second }
        val details = checks.joinToString("\n") { (name, ok) -> "${if (ok) "✓" else "•"} $name: ${if (ok) "Granted/ON" else "Needs attention"}" }
        val missing = checks.filterNot { it.second }.map { it.first }
        val nextStep = if (missing.isEmpty()) "जाँची गई सभी MYRA permissions/access ON हैं।"
        else "बाकी access के लिए Android Settings → Apps → MYRA → Permissions या Special app access खोलें। Accessibility और Notification access अलग Settings पेजों में मिलते हैं। Android इन्हें आपकी पुष्टि के बिना चालू नहीं करने देता।"
        return ToolExecutionResult(true, "MYRA permission check: $granted/${checks.size} available.\n$details\n$nextStep")
    }

    private suspend fun openLocationSettings(): ToolExecutionResult {
        return withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                ToolExecutionResult(
                    true,
                    "Android Location settings खुल गई हैं। Location/GPS को ON करें; Android इस सिस्टम स्विच के लिए आपकी पुष्टि मांगता है।",
                )
            }.getOrElse {
                ToolExecutionResult(false, "Location settings नहीं खुल सकीं: ${it.message}")
            }
        }
    }

    private suspend fun openAppSettings(rawName: String): ToolExecutionResult {
        val query = rawName.trim().lowercase(Locale.ROOT)
        if (query.isBlank()) return ToolExecutionResult(false, "किस ऐप की सेटिंग खोलनी है?")
        val pm = context.packageManager
        val knownPackage = KNOWN_APP_PACKAGES.entries.firstOrNull { (name, _) ->
            query == name || query.contains(name)
        }?.value
        val packageName = knownPackage?.takeIf { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
        } ?: run {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            activities.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase(Locale.ROOT)
                label == query || label.contains(query) || query.contains(label)
            }?.activityInfo?.packageName
        } ?: return ToolExecutionResult(false, "'$rawName' नाम का इंस्टॉल ऐप नहीं मिला।")

        return withContext(Dispatchers.Main) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ToolExecutionResult(
                    true,
                    "$rawName की Android App Info खुल गई है। यहाँ Permissions, Notifications और अन्य उपलब्ध सेटिंग्स बदल सकते हैं। बदलाव आपको Android में पुष्टि करके करना होगा।",
                )
            }.getOrElse {
                ToolExecutionResult(false, "$rawName की सेटिंग नहीं खुल सकी: ${it.message}")
            }
        }
    }

    private suspend fun openWifiPanel(): ToolExecutionResult {
        return withContext(Dispatchers.Main) {
            runCatching {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolExecutionResult(
                    true,
                    "Opened Android Wi-Fi & Internet Panel (Android restricts apps from toggling Wi-Fi silently).",
                )
            }.getOrElse {
                ToolExecutionResult(false, "Could not open Wi-Fi settings: ${it.message}")
            }
        }
    }

    private suspend fun openBluetoothSettings(): ToolExecutionResult {
        return withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                ToolExecutionResult(
                    true,
                    "Opened Android Bluetooth settings so you can toggle or pair devices safely.",
                )
            }.getOrElse {
                ToolExecutionResult(false, "Could not open Bluetooth settings: ${it.message}")
            }
        }
    }

    private suspend fun searchNearbyPlaces(rawQuery: String): ToolExecutionResult {
        val query = rawQuery.trim().take(100)
        if (query.isBlank()) return ToolExecutionResult(false, "किस जगह या सेवा को आसपास खोजना है?")
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        return withContext(Dispatchers.Main) {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) {
                ToolExecutionResult(false, "इस फोन में कोई compatible Maps app नहीं मिला। Nearby search नहीं खोली गई।")
            } else {
                runCatching {
                    context.startActivity(intent)
                    ToolExecutionResult(
                        true,
                        "'$query' के लिए Maps search खोली गई है। परिणाम Maps के मौजूदा map area और उसकी Location permission पर निर्भर हैं; MYRA ने किसी दुकान, दूरी या खुले होने की पुष्टि नहीं की है।",
                    )
                }.getOrElse {
                    ToolExecutionResult(false, "Nearby Maps search नहीं खुल सकी: ${it.message}")
                }
            }
        }
    }

    private suspend fun navigateMaps(destination: String): ToolExecutionResult {
        if (destination.isBlank()) return ToolExecutionResult(false, "Where should I navigate to?")
        val encoded = Uri.encode(destination)
        return withContext(Dispatchers.Main) {
            val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (navIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(navIntent)
                ToolExecutionResult(true, "Started Google Maps navigation to $destination.")
            } else {
                val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    context.startActivity(geoIntent)
                    ToolExecutionResult(true, "Opened Maps for $destination.")
                }.getOrElse {
                    ToolExecutionResult(false, "No Maps app available to navigate to $destination.")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentLocationForUser(): ToolExecutionResult {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            return ToolExecutionResult(false, "MYRA को आपकी लोकेशन की अनुमति नहीं मिली है। Android Settings में MYRA → Permissions → Location को Allow while using the app करें।")
        }
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val locationEnabled = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                locationManager?.isLocationEnabled == true
            } else {
                @Suppress("DEPRECATION")
                (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                    locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true)
            }
        }.getOrDefault(false)
        if (!locationEnabled) {
            val enabledResult = setDeviceSetting("location", true)
            if (!enabledResult.success) return enabledResult
            val nowEnabled = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    locationManager?.isLocationEnabled == true
                } else {
                    @Suppress("DEPRECATION")
                    (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                        locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true)
                }
            }.getOrDefault(false)
            if (!nowEnabled) {
                return ToolExecutionResult(false, "MYRA ने Location switch की UI स्थिति verify की, लेकिन Android Location service अभी चालू नहीं दिखा। लोकेशन नहीं बताई गई।")
            }
        }
        val location = runCatching { getBestCurrentLocation() }.getOrNull()
            ?: return ToolExecutionResult(false, "Location चालू है, लेकिन अभी GPS fix नहीं मिला। खुले आसमान में कुछ देर बाद फिर कोशिश करें।")
        val address = runCatching {
            if (Geocoder.isPresent()) {
                @Suppress("DEPRECATION")
                Geocoder(context, Locale.getDefault()).getFromLocation(location.latitude, location.longitude, 1)
                    ?.firstOrNull()?.let { place ->
                        listOfNotNull(place.featureName, place.subLocality, place.locality, place.subAdminArea, place.adminArea)
                            .filter { it.isNotBlank() }.distinct().joinToString(", ")
                    }
            } else null
        }.getOrNull().orEmpty()
        val coordinates = "अक्षांश ${"%.5f".format(Locale.US, location.latitude)}, देशांतर ${"%.5f".format(Locale.US, location.longitude)}"
        val accuracy = if (location.hasAccuracy()) " (लगभग ${location.accuracy.toInt()} मीटर सटीकता)" else ""
        return ToolExecutionResult(true, "आपकी वर्तमान लोकेशन: ${address.ifBlank { coordinates }}। $coordinates$accuracy")
    }

    private suspend fun saveParkingSpot(note: String): ToolExecutionResult {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            return ToolExecutionResult(false, "Location permission is required to save your parking spot.")
        }

        val loc = getBestCurrentLocation()
            ?: return ToolExecutionResult(
                false,
                "Could not acquire GPS fix right now. Ensure device Location is turned ON.",
            )

        val cleanNote = note.trim().ifEmpty { "Saved via MYRA" }
        myraRepo.saveParkingSpot(loc.latitude, loc.longitude, cleanNote)
        return ToolExecutionResult(
            true,
            "Parking spot saved at (${"%.5f".format(loc.latitude)}, ${"%.5f".format(loc.longitude)}).",
        )
    }

    private suspend fun findParkingSpot(): ToolExecutionResult {
        val spot = myraRepo.getLatestParkingSpot()
            ?: return ToolExecutionResult(false, "No parking spot saved yet.")
        val uri = Uri.parse("google.navigation:q=${spot.latitude},${spot.longitude}&mode=w")
        return withContext(Dispatchers.Main) {
            val navIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (navIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(navIntent)
                ToolExecutionResult(true, "Navigating back to your parked vehicle (${spot.note}).")
            } else {
                val geoIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:${spot.latitude},${spot.longitude}?q=${spot.latitude},${spot.longitude}(Parked+Car)"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching {
                    context.startActivity(geoIntent)
                    ToolExecutionResult(true, "Opened saved parking pin (${spot.note}).")
                }.getOrElse {
                    ToolExecutionResult(false, "No Maps app found. Saved coordinates: ${spot.latitude}, ${spot.longitude}")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getBestCurrentLocation(): Location? {
        val fused = LocationServices.getFusedLocationProviderClient(context)
        val current = suspendCancellableCoroutine<Location?> { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
        if (current != null) return current

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }

    @SuppressLint("MissingPermission")
    fun acceptRingingCall(): ToolExecutionResult {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) {
            return ToolExecutionResult(false, "Phone State permission is not granted; MYRA cannot verify an incoming call.")
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return ToolExecutionResult(false, "Answer Phone Calls permission is not granted.")
        }
        val phoneManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            ?: return ToolExecutionResult(false, "Phone service unavailable.")
        if (phoneManager.callState != android.telephony.TelephonyManager.CALL_STATE_RINGING) {
            return ToolExecutionResult(false, "No incoming cellular call is currently ringing. Nothing was answered.")
        }
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return ToolExecutionResult(false, "TelecomManager unavailable.")
        return runCatching {
            @Suppress("DEPRECATION")
            tm.acceptRingingCall()
            ToolExecutionResult(true, "Android accepted the currently ringing call.")
        }.getOrElse {
            ToolExecutionResult(false, "Could not answer the incoming call: ${it.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun rejectCall(): ToolExecutionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return ToolExecutionResult(false, "Programmatic call rejection requires Android 9+ (API 28).")
        }
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) {
            return ToolExecutionResult(false, "Phone State permission is not granted; MYRA cannot verify an incoming call.")
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return ToolExecutionResult(false, "Answer Phone Calls permission is not granted.")
        }
        val phoneManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            ?: return ToolExecutionResult(false, "Phone service unavailable.")
        if (phoneManager.callState != android.telephony.TelephonyManager.CALL_STATE_RINGING) {
            return ToolExecutionResult(false, "No incoming cellular call is currently ringing. MYRA will not end an active call.")
        }
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return ToolExecutionResult(false, "TelecomManager unavailable.")
        return runCatching {
            @Suppress("DEPRECATION")
            val rejected = tm.endCall()
            ToolExecutionResult(rejected, if (rejected) "The incoming call was rejected." else "Android did not confirm call rejection.")
        }.getOrElse {
            ToolExecutionResult(false, "Could not reject the incoming call: ${it.message}")
        }
    }

    companion object {
        private val KNOWN_APP_PACKAGES = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "instagram" to "com.instagram.android",
            "facebook" to "com.facebook.katana",
            "chrome" to "com.android.chrome",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "spotify" to "com.spotify.music",
            "netflix" to "com.netflix.mediaclient",
            "twitter" to "com.twitter.android",
            "x" to "com.twitter.android",
            "telegram" to "org.telegram.messenger",
            "snapchat" to "com.snapchat.android",
            "calculator" to "com.google.android.calculator",
            "calendar" to "com.google.android.calendar",
            "clock" to "com.google.android.deskclock",
            "phone" to "com.google.android.dialer",
            "contacts" to "com.google.android.contacts",
            "play store" to "com.android.vending",
            "amazon" to "in.amazon.mShop.android.shopping",
            "flipkart" to "com.flipkart.android",
            "paytm" to "net.one97.paytm",
            "phonepe" to "com.phonepe.app",
            "gpay" to "com.google.android.apps.nbu.paisa.user",
            "google pay" to "com.google.android.apps.nbu.paisa.user",
            "zoom" to "us.zoom.videomeetings",
            "meet" to "com.google.android.apps.meetings",
            "teams" to "com.microsoft.teams",
            "tiktok" to "com.zhiliaoapp.musically",
            "discord" to "com.discord",
            "linkedin" to "com.linkedin.android",
        )
    }
}
