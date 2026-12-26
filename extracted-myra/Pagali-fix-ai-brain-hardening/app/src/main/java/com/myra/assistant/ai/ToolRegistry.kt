package com.myra.assistant.ai

import com.myra.assistant.model.AppCommand
import org.json.JSONArray
import org.json.JSONObject

data class ToolDefinition(
    val name: String,
    val description: String,
    val commandType: String,
    val parameters: Map<String, Pair<String, String>> = emptyMap(), // paramName -> (type, description)
    val requiredParams: List<String> = emptyList(),
)

/**
 * Central Tool Registry used both for Gemini Live Function Calling declarations
 * and for mapping function calls into native AppCommand execution.
 */
object ToolRegistry {

    val definitions: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "search_play_youtube",
            description = "Play the exact song or video requested. Pass the song title and artist as the search query, excluding voice-command filler such as 'play', 'gana chalao', or 'bajao'. Open YouTube search, use MYRA Accessibility Service to select only a sufficiently matching visible result, then verify the watch page/player and start playback only through an explicit Play control if paused. Never tap an unrelated result or claim playback started without observing a Play/Pause player state.",
            commandType = AppCommand.YOUTUBE_SEARCH_PLAY,
            parameters = mapOf("query" to ("STRING" to "Exact song, artist, or video search query")),
            requiredParams = listOf("query"),
        ),
        ToolDefinition(
            name = "open_app",
            description = "Open an installed Android application by name, including common spoken aliases such as 'crom' for Chrome; also open a requested website such as Wikipedia in the user's available browser. For a website, pass its name or exact http/https URL. Do not claim a website opened unless Android resolves and launches a browser intent.",
            commandType = AppCommand.OPEN_APP,
            parameters = mapOf("app_name" to ("STRING" to "Name of the app to open")),
            requiredParams = listOf("app_name"),
        ),
        ToolDefinition(
            name = "read_visible_social_screen",
            description = "Read a bounded snapshot of visible labels from the currently foreground Instagram or Facebook screen. Use only when the user asks what is on that social screen or before planning a supported action. Never infer hidden content, private messages not currently visible, or content behind login/verification screens.",
            commandType = AppCommand.SOCIAL_READ_SCREEN,
        ),
        ToolDefinition(
            name = "like_visible_social_post",
            description = "Like the single currently visible post in the foreground Instagram or Facebook app. Requires MYRA Accessibility Service enabled and the social app already open on the intended post. The executor refuses login/verification screens and ambiguous screens with multiple Like controls. This action only activates one exact visible Like control; do not claim the like state changed unless the app UI is checked afterward.",
            commandType = AppCommand.SOCIAL_LIKE_POST,
        ),
        ToolDefinition(
            name = "send_social_message",
            description = "Stage a direct message for the exact currently open Instagram/Facebook conversation. Require the exact visible recipient name, read the exact message aloud, wait for one explicit yes/no confirmation, then recheck foreground app, recipient, composer text and one unique Send control. Send at most once. Report success only if the exact message newly appears in the visible conversation. Stop on login, password, OTP, verification, ambiguous recipient or screen change. Do not use for public posts or comments.",
            commandType = AppCommand.SOCIAL_SEND_MESSAGE,
            parameters = mapOf(
                "target" to ("STRING" to "Exact visible conversation recipient name"),
                "message" to ("STRING" to "Exact message body"),
            ),
            requiredParams = listOf("target", "message"),
        ),
        ToolDefinition(
            name = "close_app",
            description = "Close the current foreground application by returning to the home screen via Accessibility Service.",
            commandType = AppCommand.CLOSE_APP,
        ),
        ToolDefinition(
            name = "make_call",
            description = "Call a contact by name or phone number. Optionally select sim_slot '1' or '2' for the physical SIM slot. If omitted, Android's default calling SIM is used.",
            commandType = AppCommand.CALL,
            parameters = mapOf(
                "target" to ("STRING" to "Contact name or phone number"),
                "sim_slot" to ("STRING" to "Optional physical SIM slot: '1' or '2'. Omit to use Android default."),
            ),
            requiredParams = listOf("target"),
        ),
        ToolDefinition(
            name = "make_whatsapp_voice_call",
            description = "Open the WhatsApp chat for a contact and hand off to the user to confirm/start the voice call. WhatsApp does not expose a supported public API for silently placing a call.",
            commandType = AppCommand.WHATSAPP_CALL,
            parameters = mapOf("target" to ("STRING" to "WhatsApp contact name or phone number")),
            requiredParams = listOf("target"),
        ),
        ToolDefinition(
            name = "call_prime_contact",
            description = "Call one of the user's saved Prime Contacts (0 for first/close friend, 1 for second, etc.).",
            commandType = AppCommand.PRIME_CALL,
            parameters = mapOf("index" to ("STRING" to "Zero-based index as string, default 0")),
        ),
        ToolDefinition(
            name = "answer_incoming_call",
            description = "Answer the currently ringing cellular call. Invoke only after the user explicitly asks MYRA to answer. The executor verifies that a call is actively ringing and that Android phone permissions are granted; otherwise it does nothing.",
            commandType = AppCommand.ANSWER_CALL,
        ),
        ToolDefinition(
            name = "reject_incoming_call",
            description = "Reject the currently ringing cellular call. Invoke only after the user explicitly asks MYRA to reject the call. The executor verifies that a call is actively ringing and that Android phone permissions are granted; it never ends an already connected call.",
            commandType = AppCommand.REJECT_INCOMING_CALL,
        ),
        ToolDefinition(
            name = "draft_sms",
            description = "Open an SMS draft to a contact or phone number with a message body.",
            commandType = AppCommand.SMS,
            parameters = mapOf(
                "target" to ("STRING" to "Recipient contact name or number"),
                "message" to ("STRING" to "Text message content"),
            ),
            requiredParams = listOf("target"),
        ),
        ToolDefinition(
            name = "read_whatsapp_unread",
            description = "Read only the currently visible WhatsApp/WhatsApp Business notification previews. Do not open chats or infer total unread messages from notification count; report only what notifications reveal and say when preview content is hidden.",
            commandType = AppCommand.WHATSAPP_UNREAD,
        ),
        ToolDefinition(
            name = "read_recent_notifications",
            description = "Read up to the 5 most recent non-sensitive notifications already received by MYRA's Notification Access service. Only notifications retained in the in-memory preview are eligible. Never read or reveal OTPs, passwords, PINs, CVV, account/card numbers, or notifications from financial/payment apps. Do not open apps, clear notifications, or reply. If Notification Access is unavailable or no safe previews exist, say so honestly.",
            commandType = AppCommand.READ_RECENT_NOTIFICATIONS,
            parameters = mapOf("limit" to ("STRING" to "Optional maximum number of safe recent notifications, 1 to 10; default 5")),
        ),
        ToolDefinition(
            name = "manage_whatsapp_chat",
            description = "Open or search a WhatsApp chat for one named contact, read only the currently visible messages in that opened chat on explicit request, or request mute/unmute/mark-as-read on the exact visible chat. Use one contact and one action per call. Never send, reply, forward, delete, or change privacy settings. Report when WhatsApp does not expose a verifiable matching control.",
            commandType = AppCommand.WHATSAPP_CHAT_ACTION,
            parameters = mapOf(
                "target" to ("STRING" to "Exact contact or chat name"),
                "action" to ("STRING" to "One of: open, search, read, mute, unmute, mark_read"),
                "limit" to ("STRING" to "Optional number of most recent visible messages to read, from 1 to 10; default 3"),
            ),
            requiredParams = listOf("target", "action"),
        ),
        ToolDefinition(
            name = "send_whatsapp_message",
            description = "Stage the complete WhatsApp message exactly as the user dictated for MYRA's native one-time confirmation flow. Never shorten, summarize, replace it with a generic greeting, or invent message text; if the exact message body is unclear, ask the user to dictate it instead of calling this tool. Do not ask the user for confirmation yourself and do not invoke this tool repeatedly for the same message. MYRA will read the complete message aloud and ask once; only after a clear explicit yes will the native executor open the installed WhatsApp app and may tap Send if Accessibility verifies the foreground WhatsApp package and exact composer text.",
            commandType = AppCommand.WHATSAPP_MSG,
            parameters = mapOf(
                "target" to ("STRING" to "Contact name or phone number"),
                "message" to ("STRING" to "Exact message text to prepare after user confirmation"),
            ),
            requiredParams = listOf("target", "message"),
        ),
        ToolDefinition(
            name = "set_flashlight",
            description = "Turn the device camera flashlight/torch on or off.",
            commandType = AppCommand.FLASHLIGHT_ON,
            parameters = mapOf("enabled" to ("BOOLEAN" to "true to turn on, false to turn off")),
            requiredParams = listOf("enabled"),
        ),
        ToolDefinition(
            name = "adjust_volume",
            description = "Increase or decrease device media/assistant volume.",
            commandType = AppCommand.VOLUME_UP,
            parameters = mapOf("direction" to ("STRING" to "'up' or 'down'")),
            requiredParams = listOf("direction"),
        ),
        ToolDefinition(
            name = "open_connectivity_settings",
            description = "Open the Android Wi-Fi or Bluetooth settings screen only when the user explicitly asks to view settings. If the user asks to turn Wi-Fi or Bluetooth ON/OFF, use set_device_setting instead so MYRA can click and verify the visible switch.",
            commandType = AppCommand.WIFI_SETTINGS,
            parameters = mapOf("type" to ("STRING" to "'wifi' or 'bluetooth'")),
            requiredParams = listOf("type"),
        ),
        ToolDefinition(
            name = "navigate_maps",
            description = "Launch Google Maps navigation to a destination.",
            commandType = AppCommand.NAVIGATE_MAPS,
            parameters = mapOf("destination" to ("STRING" to "Place or address to navigate to")),
            requiredParams = listOf("destination"),
        ),
        ToolDefinition(
            name = "get_current_location",
            description = "Get the user current device location only when they ask where they are. If system Location is off, first use set_device_setting with setting=location and enabled=true; proceed only after the device reports Location enabled and a fresh location fix is available. Never invent a location.",
            commandType = AppCommand.GET_CURRENT_LOCATION,
        ),
        ToolDefinition(
            name = "open_location_settings",
            description = "Open Android Location settings only when the user explicitly asks to view the settings screen. If the user asks to turn Location ON or OFF, use set_device_setting instead; it attempts the visible switch with Accessibility and verifies the result.",
            commandType = AppCommand.OPEN_LOCATION_SETTINGS,
        ),
        ToolDefinition(
            name = "automate_app_screen",
            description = "End-to-end foreground-app automation for installed third-party apps. Plan the user's safe goal as a short sequence and use one action per call: inspect the current screen; click one exact unique visible safe control, toggle one exact unique switch with enabled, type only user-provided text into a focused non-sensitive field, scroll up/down, or go Back; then inspect again before choosing the next action. Continue across tool calls until the requested outcome is verified, not merely until the app opens. Never guess coordinates or labels, blindly chain taps, or repeat an action whose result is uncertain. Never inspect or type in banking/payment apps, passwords, OTPs, PINs, CVV, login or verification screens. Stop and use dedicated confirmation flows for sending, posting, calling, deleting, purchasing, sharing, or other consequential actions. Cannot bypass app permissions, paywalls, captchas, authentication, or Android security. Stop on ambiguity, unexpected screen changes, missing permissions, or service loss; report exactly what was and was not completed.",
            commandType = AppCommand.AUTOMATE_APP_SCREEN,
            parameters = mapOf(
                "action" to ("STRING" to "inspect, click, toggle, type, scroll, or back"),
                "label" to ("STRING" to "Exact visible button or switch label; required for click/toggle"),
                "enabled" to ("BOOLEAN" to "Required for toggle: true to turn ON, false to turn OFF"),
                "text" to ("STRING" to "Exact user-provided text to enter in a focused safe field; required for type"),
                "direction" to ("STRING" to "up or down; required for scroll"),
            ),
            requiredParams = listOf("action"),
        ),
        ToolDefinition(
            name = "set_device_setting",
            description = "Use MYRA Accessibility Service to change one explicitly requested Android system toggle. Supported setting values are location, wifi, bluetooth. Open the matching Android settings screen, locate the unique visible switch, click only if its current state differs, then verify the switch state. Requires MYRA Accessibility Service already enabled. Never claim success unless the resulting state is verified; stop if the control is missing or ambiguous.",
            commandType = AppCommand.SET_DEVICE_SETTING,
            parameters = mapOf(
                "setting" to ("STRING" to "One of: location, wifi, bluetooth"),
                "enabled" to ("BOOLEAN" to "true to turn ON, false to turn OFF"),
            ),
            requiredParams = listOf("setting", "enabled"),
        ),
        ToolDefinition(
            name = "check_myra_permissions",
            description = "Read-only audit of MYRA runtime permissions and special access: microphone, camera, contacts, calls, precise location, notifications, gallery, Bluetooth, Accessibility, Notification access, overlay, and device Location switch. Does not open permission prompts or change settings. Explain how to open Android settings for missing access; never claim permissions can be silently granted.",
            commandType = AppCommand.CHECK_MYRA_PERMISSIONS,
        ),
        ToolDefinition(
            name = "open_app_settings",
            description = "Open the Android App Info/settings page for the named installed app so the user can manage that app's permissions, notifications, battery and other settings. Do not claim a permission or switch was changed; the user must confirm it in Android settings.",
            commandType = AppCommand.OPEN_APP_SETTINGS,
            parameters = mapOf("app_name" to ("STRING" to "Name of the installed app whose Android settings should open")),
            requiredParams = listOf("app_name"),
        ),
        ToolDefinition(
            name = "web_search",
            description = "Search the live public internet for any information the user asks to find. Search in the user's language when possible. Return a concise factual summary with exact source titles and full URLs. Prefer current, reputable sources; mention dates when relevant. Never invent facts or links.",
            commandType = AppCommand.WEB_SEARCH,
            parameters = mapOf("query" to ("STRING" to "The complete topic or question to search on the internet")),
            requiredParams = listOf("query"),
        ),
        ToolDefinition(
            name = "search_offline_knowledge",
            description = "Search MYRA's small built-in offline foundation knowledge pack for stable general explanations. Use this first for basic, non-time-sensitive concepts when internet is unavailable or not needed. It covers starter notes across science, maths, language, computing, Android, daily life, education, general health literacy, food safety, agriculture, law basics, finance, business, art, recognition limits, travel, safety, emotions, sports, history, engineering, media, research and ethics. It is not an encyclopedia; for current, local, specialist or high-risk details also use web_search and disclose limits. Pass the complete question in Hindi, Hinglish or English.",
            commandType = AppCommand.OFFLINE_KNOWLEDGE_SEARCH,
            parameters = mapOf("query" to ("STRING" to "The complete stable concept or question to search in the offline knowledge pack")),
            requiredParams = listOf("query"),
        ),
        ToolDefinition(
            name = "analyze_business_numbers",
            description = "Run a deterministic India-rupee business unit-economics calculation using ONLY the user's supplied numbers. Requires starting budget, monthly fixed costs, unit purchase cost, unit selling price, and expected monthly units. Never invent missing inputs or demand. Returns revenue, contribution margin, gross profit, operating profit/loss, break-even units, and one-month stock plus fixed-cost cash requirement with explicit exclusions. For current market demand, competitor prices, licensing or local business facts, separately call web_search with the product/category and user-provided city/region before making recommendations.",
            commandType = AppCommand.BUSINESS_PLAN_ANALYSIS,
            parameters = mapOf(
                "starting_budget_inr" to ("STRING" to "User-supplied total starting budget in Indian rupees"),
                "monthly_fixed_costs_inr" to ("STRING" to "User-supplied monthly fixed costs in Indian rupees, including rent and recurring expenses"),
                "unit_purchase_cost_inr" to ("STRING" to "User-supplied purchase cost for one unit in Indian rupees"),
                "unit_selling_price_inr" to ("STRING" to "User-supplied selling price for one unit in Indian rupees"),
                "expected_monthly_units" to ("STRING" to "User's estimated number of units sold per month as a whole number; not a researched demand figure"),
            ),
            requiredParams = listOf("starting_budget_inr", "monthly_fixed_costs_inr", "unit_purchase_cost_inr", "unit_selling_price_inr", "expected_monthly_units"),
        ),
        ToolDefinition(
            name = "get_weather",
            description = "Get current conditions and today's forecast from Open-Meteo. Pass the user's city or place name. If location is unknown, ask which city instead of guessing. Include temperature, feels-like, rain chance, wind and source URL.",
            commandType = AppCommand.GET_WEATHER,
            parameters = mapOf("location" to ("STRING" to "City or place name for the weather forecast")),
            requiredParams = listOf("location"),
        ),
        ToolDefinition(
            name = "get_latest_news",
            description = "Fetch current Hindi Google News RSS headlines for India. Pass an optional topic to focus news; use an empty topic for general headlines. Give headline, publication time if available, and exact source link. Do not present old headlines as breaking news.",
            commandType = AppCommand.GET_LATEST_NEWS,
            parameters = mapOf("topic" to ("STRING" to "Optional news topic or category; use an empty string for general India headlines")),
        ),
        ToolDefinition(
            name = "save_parking_spot",
            description = "Save the user's current GPS location as their parked vehicle spot.",
            commandType = AppCommand.SAVE_PARKING,
            parameters = mapOf("note" to ("STRING" to "Optional parking floor/pillar note")),
        ),
        ToolDefinition(
            name = "find_parking_spot",
            description = "Open walking navigation in Maps to the user's last saved parking spot.",
            commandType = AppCommand.FIND_PARKING,
        ),
        ToolDefinition(
            name = "open_camera_vision",
            description = "Open MYRA's in-app CameraX visual capture screen and analyze a user-approved photo with Gemini Live.",
            commandType = AppCommand.CAMERA_VISION,
        ),
        ToolDefinition(
            name = "open_creative_studio",
            description = "Open MYRA Creative Studio. For an ordinary picture, portrait, poster, illustration or phone wallpaper choose CREATE (also use CREATE as the safe default if mode is unclear); for greeting cards choose GREETING; for pencil sketches choose SKETCH; for photo enhancement choose ENHANCE. Always pass the complete user request in prompt. For vague requests such as make a picture, ask one short clarifying question before opening the studio. Do not upload a source photo until the user explicitly starts Enhance. Use the saved Gemini API key and never claim success before generation completes.",
            commandType = AppCommand.CREATIVE_STUDIO,
            parameters = mapOf(
                "mode" to ("STRING" to "GREETING, SKETCH, ENHANCE, or CREATE"),
                "prompt" to ("STRING" to "The exact image/card/sketch description or greeting message spoken by the user"),
            ),
            requiredParams = listOf("prompt"),
        ),
        ToolDefinition(
            name = "open_barcode_scanner",
            description = "Open MYRA's in-app CameraX barcode and QR code scanner.",
            commandType = AppCommand.SCAN_BARCODE,
        ),
        ToolDefinition(
            name = "send_sos_alert",
            description = "Prepare an emergency SOS SMS draft for the user's first saved MYRA Prime Contact. Only invoke when the user explicitly asks for SOS/emergency help. Include a current Google Maps location link only if a fresh device location is available with permission. Never claim an SMS was sent: open the system SMS composer and require the user to review and tap Send. If no Prime Contact is saved, explain that one must be added in MYRA Settings first.",
            commandType = AppCommand.SEND_SOS_ALERT,
        ),
        ToolDefinition(
            name = "set_alarm",
            description = "Open Android Clock alarm setup for a requested local hour and minute. The user reviews and saves the alarm in Clock; never claim it is saved merely because setup opened.",
            commandType = AppCommand.SET_ALARM,
            parameters = mapOf(
                "hour" to ("STRING" to "24-hour local clock hour from 0 to 23"),
                "minute" to ("STRING" to "Minute from 0 to 59"),
                "label" to ("STRING" to "Optional alarm label"),
            ),
            requiredParams = listOf("hour", "minute"),
        ),
        ToolDefinition(
            name = "set_timer",
            description = "Open Android Clock timer setup for the requested duration in seconds. The user reviews and starts it in Clock; never claim it started merely because setup opened.",
            commandType = AppCommand.SET_TIMER,
            parameters = mapOf(
                "duration_seconds" to ("STRING" to "Timer duration from 1 to 86400 seconds"),
                "label" to ("STRING" to "Optional timer label"),
            ),
            requiredParams = listOf("duration_seconds"),
        ),
        ToolDefinition(
            name = "create_mission",
            description = "Save a user-requested mission in MYRA's local mission tracker. This creates a READY tracking record only; it does not execute phone actions, run in the background, or grant permissions. Require a clear title and goal.",
            commandType = AppCommand.CREATE_MISSION,
            parameters = mapOf(
                "title" to ("STRING" to "Short mission title, maximum 100 characters"),
                "goal" to ("STRING" to "User's exact intended outcome, maximum 1000 characters"),
            ),
            requiredParams = listOf("title", "goal"),
        ),
        ToolDefinition(
            name = "list_missions",
            description = "List up to 10 most recently updated saved MYRA mission tracking records with their IDs and statuses. This is read-only and does not execute any mission.",
            commandType = AppCommand.LIST_MISSIONS,
        ),
        ToolDefinition(
            name = "update_mission_status",
            description = "Update only the status of an existing mission tracking record. Valid statuses are RUNNING, PAUSED, COMPLETED, CANCELLED, and READY (retry a FAILED mission). This does not execute phone actions or run a background task. Use the exact mission_id returned by list_missions.",
            commandType = AppCommand.TRANSITION_MISSION,
            parameters = mapOf(
                "mission_id" to ("STRING" to "Exact mission ID returned by list_missions"),
                "status" to ("STRING" to "One of RUNNING, PAUSED, COMPLETED, CANCELLED, READY"),
            ),
            requiredParams = listOf("mission_id", "status"),
        ),
        ToolDefinition(
            name = "copy_to_clipboard",
            description = "Copy up to 5000 characters of exact user-provided text to Android clipboard only when explicitly requested. This tool is write-only: never read, inspect, or upload existing clipboard contents.",
            commandType = AppCommand.COPY_TO_CLIPBOARD,
            parameters = mapOf("text" to ("STRING" to "Exact text the user asked MYRA to copy")),
            requiredParams = listOf("text"),
        ),
        ToolDefinition(
            name = "open_gps_monitor",
            description = "Open MYRA Advanced GPS monitoring dashboard when the user asks to monitor or view this phone's GPS. Do not start tracking automatically; the user must press Start and grant Android location permission.",
            commandType = AppCommand.OPEN_GPS_MONITOR,
        ),
        ToolDefinition(
            name = "open_productivity_tools",
            description = "Open MYRA's local productivity workspace for private notes, PDF reading and creation, PowerPoint creation, user-selected file access, safe screen reading, and explicit private screen capture.",
            commandType = AppCommand.OPEN_PRODUCTIVITY_TOOLS,
            parameters = emptyMap(),
            requiredParams = emptyList(),
        ),
        ToolDefinition(
            name = "set_reminder",
            description = "Set a one-time reminder on this device. Use a concise reminder title and delay_minutes from 1 to 10080 (seven days). The reminder is scheduled locally and restored after reboot. Do not claim it is exact to the second; Android may defer background alarms.",
            commandType = AppCommand.SET_REMINDER,
            parameters = mapOf(
                "title" to ("STRING" to "What the user wants to be reminded about"),
                "delay_minutes" to ("STRING" to "Number of minutes from now, between 1 and 10080"),
            ),
            requiredParams = listOf("title", "delay_minutes"),
        ),
        ToolDefinition(
            name = "set_recurring_reminder",
            description = "Set a recurring local reminder on this device. Use repeat_days from 1 to 365 (1=daily, 7=weekly, or another number of days). The first reminder occurs after that interval; reminders are restored after reboot. Android may defer background alarms. Only use when the user explicitly asks for a repeating reminder.",
            commandType = AppCommand.SET_RECURRING_REMINDER,
            parameters = mapOf(
                "title" to ("STRING" to "What the user wants to be reminded about"),
                "repeat_days" to ("STRING" to "Repeat interval in days, from 1 to 365; 1=daily and 7=weekly"),
            ),
            requiredParams = listOf("title", "repeat_days"),
        ),
        ToolDefinition(
            name = "list_reminders",
            description = "List the user's saved one-time and recurring MYRA reminders, including their IDs and next scheduled times. Read-only; do not change or cancel anything.",
            commandType = AppCommand.LIST_REMINDERS,
            parameters = emptyMap(),
            requiredParams = emptyList(),
        ),
        ToolDefinition(
            name = "cancel_reminder",
            description = "Cancel one saved MYRA reminder by its exact numeric reminder_id. Only cancel when the user clearly asks to cancel that reminder.",
            commandType = AppCommand.CANCEL_REMINDER,
            parameters = mapOf(
                "reminder_id" to ("STRING" to "Exact numeric ID returned by list_reminders"),
            ),
            requiredParams = listOf("reminder_id"),
        ),
        ToolDefinition(
            name = "control_spotify",
            description = "Control the active Spotify media session on this Android phone. Requires MYRA Notification Access and an active Spotify session. action must be play_pause, next, or previous. Reports only that the command was sent, not guaranteed playback.",
            commandType = AppCommand.SPOTIFY_CONTROL,
            parameters = mapOf("action" to ("STRING" to "One of: play_pause, next, previous")),
            requiredParams = listOf("action"),
        ),
        ToolDefinition(
            name = "get_device_status",
            description = "Get battery percentage, RAM usage, device storage availability, and current time. CPU usage is reported only if a reliable sampler is available.",
            commandType = AppCommand.DEVICE_STATUS,
        ),
        ToolDefinition(
            name = "send_to_pc_companion",
            description = "Send a non-sensitive command or note to a paired PC Companion session.",
            commandType = AppCommand.SEND_TO_PC,
            parameters = mapOf("payload" to ("STRING" to "Message or command to forward to paired PC")),
            requiredParams = listOf("payload"),
        ),
    )

    fun geminiToolDeclarationsJson(): JSONArray {
        val array = JSONArray()
        definitions.forEach { tool ->
            val propsObj = JSONObject()
            tool.parameters.forEach { (paramName, typeAndDesc) ->
                propsObj.put(
                    paramName,
                    JSONObject().apply {
                        put("type", typeAndDesc.first)
                        put("description", typeAndDesc.second)
                    },
                )
            }
            val fn = JSONObject().apply {
                put("name", tool.name)
                put("description", tool.description)
                if (tool.parameters.isNotEmpty()) {
                    put(
                        "parameters",
                        JSONObject().apply {
                            put("type", "OBJECT")
                            put("properties", propsObj)
                            if (tool.requiredParams.isNotEmpty()) {
                                put("required", JSONArray(tool.requiredParams))
                            }
                        },
                    )
                }
            }
            array.put(fn)
        }
        return array
    }

    /**
     * Validate function-call arguments before allowing any Android side effect.
     * Returns a safe explanation when invalid, or null when the call is valid.
     */
    fun validationError(functionName: String, args: JSONObject): String? {
        val definition = definitions.firstOrNull { it.name == functionName }
            ?: return "Unknown tool: $functionName"

        val suppliedKeys = mutableSetOf<String>()
        val iterator = args.keys()
        while (iterator.hasNext()) suppliedKeys += iterator.next()
        val unexpected = suppliedKeys - definition.parameters.keys
        if (unexpected.isNotEmpty()) {
            return "Unexpected argument(s): ${unexpected.sorted().joinToString()}."
        }

        definition.requiredParams.forEach { key ->
            if (!args.has(key) || args.isNull(key)) return "Missing required argument: $key."
        }
        definition.parameters.forEach { (key, typeAndDescription) ->
            if (!args.has(key) || args.isNull(key)) return@forEach
            val value = args.opt(key)
            when (typeAndDescription.first) {
                "STRING" -> if (value !is String || (value.isBlank() && !(functionName == "get_latest_news" && key == "topic"))) {
                    return "Argument '$key' must be a non-empty string."
                }
                "BOOLEAN" -> if (value !is Boolean) {
                    return "Argument '$key' must be true or false."
                }
                else -> return "Unsupported schema type for '$key'."
            }
        }

        when (functionName) {
            "send_social_message" -> {
                if (args.optString("target").length > 80 || args.optString("message").length > 2000) {
                    return "Social message recipient or message is too long."
                }
            }
            "manage_whatsapp_chat" -> {
                if (args.optString("action").lowercase() !in setOf("open", "search", "read", "mute", "unmute", "mark_read")) {
                    return "Argument 'action' must be open, search, read, mute, unmute, or mark_read."
                }
                if (args.has("limit") && args.optString("limit").toIntOrNull()?.let { it in 1..10 } != true) {
                    return "Argument 'limit' must be from 1 to 10."
                }
            }
            "control_spotify" -> if (args.optString("action").lowercase() !in setOf("play_pause", "next", "previous")) {
                return "Spotify action must be play_pause, next, or previous."
            }
            "adjust_volume" -> if (args.optString("direction").lowercase() !in setOf("up", "down")) {
                return "Argument 'direction' must be 'up' or 'down'."
            }
            "automate_app_screen" -> {
                when (args.optString("action").lowercase()) {
                    "inspect", "back" -> Unit
                    "click" -> if (args.optString("label").isBlank()) return "click requires the exact visible label."
                    "toggle" -> if (args.optString("label").isBlank() || !args.has("enabled")) return "toggle requires label and enabled."
                    "type" -> if (args.optString("text").isBlank()) return "type requires non-empty user-provided text."
                    "scroll" -> if (args.optString("direction").lowercase() !in setOf("up", "down")) return "scroll direction must be up or down."
                    else -> return "action must be inspect, click, toggle, type, scroll, or back."
                }
                if (args.optString("text").length > 1000) return "type text is too long."
            }
            "set_device_setting" -> if (args.optString("setting").lowercase() !in setOf("location", "wifi", "bluetooth")) {
                return "Argument 'setting' must be location, wifi, or bluetooth."
            }
            "open_connectivity_settings" -> if (args.optString("type").lowercase() !in setOf("wifi", "bluetooth")) {
                return "Argument 'type' must be 'wifi' or 'bluetooth'."
            }
            "make_call" -> if (args.has("sim_slot") && args.optString("sim_slot") !in setOf("1", "2")) {
                return "Argument 'sim_slot' must be '1' or '2'."
            }
            "call_prime_contact" -> if (args.has("index") &&
                args.optString("index").toIntOrNull()?.let { it >= 0 } != true
            ) {
                return "Argument 'index' must be a non-negative integer string."
            }
            "analyze_business_numbers" -> {
                val values = mapOf(
                    "starting_budget_inr" to args.optString("starting_budget_inr"),
                    "monthly_fixed_costs_inr" to args.optString("monthly_fixed_costs_inr"),
                    "unit_purchase_cost_inr" to args.optString("unit_purchase_cost_inr"),
                    "unit_selling_price_inr" to args.optString("unit_selling_price_inr"),
                    "expected_monthly_units" to args.optString("expected_monthly_units"),
                )
                PlanningResearchEngine.validate(values)?.let { return it }
            }
            "set_reminder" -> if (args.optString("delay_minutes").toIntOrNull()?.let { it in 1..10080 } != true) {
                return "Argument 'delay_minutes' must be between 1 and 10080."
            }
            "set_recurring_reminder" -> if (args.optString("repeat_days").toIntOrNull()?.let { it in 1..365 } != true) {
                return "Argument 'repeat_days' must be between 1 and 365."
            }
            "cancel_reminder" -> if (args.optString("reminder_id").toIntOrNull()?.let { it > 0 } != true) {
                return "Argument 'reminder_id' must be a positive integer returned by list_reminders."
            }
            "set_alarm" -> {
                if (args.optString("hour").toIntOrNull()?.let { it in 0..23 } != true) return "Argument 'hour' must be 0..23."
                if (args.optString("minute").toIntOrNull()?.let { it in 0..59 } != true) return "Argument 'minute' must be 0..59."
                if (args.optString("label").length > 80) return "Alarm label is too long."
            }
            "set_timer" -> {
                if (args.optString("duration_seconds").toIntOrNull()?.let { it in 1..86400 } != true) return "Timer duration must be 1..86400 seconds."
                if (args.optString("label").length > 80) return "Timer label is too long."
            }
            "create_mission" -> {
                if (args.optString("title").length > 100 || args.optString("goal").length > 1000) return "Mission title or goal is too long."
            }
            "update_mission_status" -> if (args.optString("status").uppercase() !in setOf("RUNNING", "PAUSED", "COMPLETED", "CANCELLED", "READY")) {
                return "Mission status must be RUNNING, PAUSED, COMPLETED, CANCELLED, or READY."
            }
            "copy_to_clipboard" -> if (args.optString("text").length > 5000) return "Clipboard text is too long."
        }
        return null
    }

    fun toAppCommand(functionName: String, args: JSONObject): AppCommand? {
        if (validationError(functionName, args) != null) return null
        return when (functionName) {
            "search_play_youtube" -> AppCommand(AppCommand.YOUTUBE_SEARCH_PLAY, mapOf("query" to args.getString("query")))
            "open_app" -> AppCommand(AppCommand.OPEN_APP, mapOf("app_name" to args.getString("app_name")))
            "like_visible_social_post" -> AppCommand(AppCommand.SOCIAL_LIKE_POST)
            "send_social_message" -> AppCommand(AppCommand.SOCIAL_SEND_MESSAGE, mapOf("target" to args.getString("target"), "message" to args.getString("message")))
            "read_visible_social_screen" -> AppCommand(AppCommand.SOCIAL_READ_SCREEN)
            "close_app" -> AppCommand(AppCommand.CLOSE_APP)
            "make_call" -> AppCommand(
                AppCommand.CALL,
                buildMap {
                    put("target", args.getString("target"))
                    if (args.has("sim_slot")) put("sim_slot", args.getString("sim_slot"))
                },
            )
            "make_whatsapp_voice_call" -> AppCommand(AppCommand.WHATSAPP_CALL, mapOf("target" to args.getString("target")))
            "call_prime_contact" -> AppCommand(AppCommand.PRIME_CALL, mapOf("index" to args.optString("index", "0")))
            "answer_incoming_call" -> AppCommand(AppCommand.ANSWER_CALL)
            "reject_incoming_call" -> AppCommand(AppCommand.REJECT_INCOMING_CALL)
            "draft_sms" -> AppCommand(AppCommand.SMS, mapOf("target" to args.getString("target"), "message" to args.optString("message")))
            "send_whatsapp_message" -> AppCommand(AppCommand.WHATSAPP_MSG, mapOf("target" to args.getString("target"), "message" to args.getString("message")))
            "read_whatsapp_unread" -> AppCommand(AppCommand.WHATSAPP_UNREAD)
            "read_recent_notifications" -> AppCommand(AppCommand.READ_RECENT_NOTIFICATIONS, mapOf("limit" to args.optString("limit", "5")))
            "manage_whatsapp_chat" -> AppCommand(AppCommand.WHATSAPP_CHAT_ACTION, mapOf("target" to args.getString("target"), "action" to args.getString("action").lowercase(), "limit" to args.optString("limit", "3")))
            "set_flashlight" -> AppCommand(if (args.getBoolean("enabled")) AppCommand.FLASHLIGHT_ON else AppCommand.FLASHLIGHT_OFF)
            "adjust_volume" -> AppCommand(if (args.getString("direction").lowercase() == "down") AppCommand.VOLUME_DOWN else AppCommand.VOLUME_UP)
            "open_connectivity_settings" -> AppCommand(if (args.getString("type").lowercase() == "bluetooth") AppCommand.BLUETOOTH_SETTINGS else AppCommand.WIFI_SETTINGS)
            "navigate_maps" -> AppCommand(AppCommand.NAVIGATE_MAPS, mapOf("destination" to args.getString("destination")))
            "get_current_location" -> AppCommand(AppCommand.GET_CURRENT_LOCATION)
            "open_gps_monitor" -> AppCommand(AppCommand.OPEN_GPS_MONITOR)
            "open_productivity_tools" -> AppCommand(AppCommand.OPEN_PRODUCTIVITY_TOOLS)
            "open_location_settings" -> AppCommand(AppCommand.OPEN_LOCATION_SETTINGS)
            "automate_app_screen" -> AppCommand(
                AppCommand.AUTOMATE_APP_SCREEN,
                buildMap {
                    put("action", args.getString("action").lowercase())
                    if (args.has("label")) put("label", args.optString("label"))
                    if (args.has("enabled")) put("enabled", args.getBoolean("enabled").toString())
                    if (args.has("text")) put("text", args.optString("text"))
                    if (args.has("direction")) put("direction", args.optString("direction").lowercase())
                },
            )
            "set_device_setting" -> AppCommand(AppCommand.SET_DEVICE_SETTING, mapOf("setting" to args.getString("setting").lowercase(), "enabled" to args.getBoolean("enabled").toString()))
            "open_app_settings" -> AppCommand(AppCommand.OPEN_APP_SETTINGS, mapOf("app_name" to args.getString("app_name")) )
            "check_myra_permissions" -> AppCommand(AppCommand.CHECK_MYRA_PERMISSIONS)
            "web_search" -> AppCommand(AppCommand.WEB_SEARCH, mapOf("query" to args.getString("query")))
            "search_offline_knowledge" -> AppCommand(AppCommand.OFFLINE_KNOWLEDGE_SEARCH, mapOf("query" to args.getString("query")))
            "analyze_business_numbers" -> AppCommand(
                AppCommand.BUSINESS_PLAN_ANALYSIS,
                mapOf(
                    "starting_budget_inr" to args.getString("starting_budget_inr"),
                    "monthly_fixed_costs_inr" to args.getString("monthly_fixed_costs_inr"),
                    "unit_purchase_cost_inr" to args.getString("unit_purchase_cost_inr"),
                    "unit_selling_price_inr" to args.getString("unit_selling_price_inr"),
                    "expected_monthly_units" to args.getString("expected_monthly_units"),
                ),
            )
            "get_weather" -> AppCommand(AppCommand.GET_WEATHER, mapOf("location" to args.getString("location")))
            "get_latest_news" -> AppCommand(AppCommand.GET_LATEST_NEWS, mapOf("topic" to args.optString("topic")))
            "save_parking_spot" -> AppCommand(AppCommand.SAVE_PARKING, mapOf("note" to args.optString("note")))
            "find_parking_spot" -> AppCommand(AppCommand.FIND_PARKING)
            "open_camera_vision" -> AppCommand(AppCommand.CAMERA_VISION)
            "open_barcode_scanner" -> AppCommand(AppCommand.SCAN_BARCODE)
            "open_creative_studio" -> AppCommand(AppCommand.CREATIVE_STUDIO, mapOf("mode" to args.optString("mode", "CREATE"), "prompt" to args.getString("prompt")))
            "send_sos_alert" -> AppCommand(AppCommand.SEND_SOS_ALERT)
            "set_alarm" -> AppCommand(AppCommand.SET_ALARM, buildMap {
                put("hour", args.getString("hour"))
                put("minute", args.getString("minute"))
                if (args.has("label")) put("label", args.optString("label"))
            })
            "set_timer" -> AppCommand(AppCommand.SET_TIMER, buildMap {
                put("duration_seconds", args.getString("duration_seconds"))
                if (args.has("label")) put("label", args.optString("label"))
            })
            "create_mission" -> AppCommand(AppCommand.CREATE_MISSION, mapOf("title" to args.getString("title"), "goal" to args.getString("goal")))
            "list_missions" -> AppCommand(AppCommand.LIST_MISSIONS)
            "update_mission_status" -> AppCommand(AppCommand.TRANSITION_MISSION, mapOf("mission_id" to args.getString("mission_id"), "status" to args.getString("status").uppercase()))
            "copy_to_clipboard" -> AppCommand(AppCommand.COPY_TO_CLIPBOARD, mapOf("text" to args.getString("text")))
            "set_reminder" -> AppCommand(AppCommand.SET_REMINDER, mapOf("title" to args.getString("title"), "delay_minutes" to args.getString("delay_minutes")))
            "set_recurring_reminder" -> AppCommand(AppCommand.SET_RECURRING_REMINDER, mapOf("title" to args.getString("title"), "repeat_days" to args.getString("repeat_days")))
            "list_reminders" -> AppCommand(AppCommand.LIST_REMINDERS)
            "cancel_reminder" -> AppCommand(AppCommand.CANCEL_REMINDER, mapOf("reminder_id" to args.getString("reminder_id")))
            "control_spotify" -> AppCommand(AppCommand.SPOTIFY_CONTROL, mapOf("action" to args.getString("action").lowercase()))
            "get_device_status" -> AppCommand(AppCommand.DEVICE_STATUS)
            "send_to_pc_companion" -> AppCommand(AppCommand.SEND_TO_PC, mapOf("payload" to args.getString("payload")))
            else -> null
        }
    }
}
