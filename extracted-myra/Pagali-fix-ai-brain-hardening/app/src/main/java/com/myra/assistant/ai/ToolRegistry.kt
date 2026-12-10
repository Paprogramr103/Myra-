package com.myra.assistant.ai

import com.myra.assistant.model.AppCommand
import com.myra.assistant.security.NetHunterAllowlistedWorkflow
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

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
            description = "Play a requested song/video OR recommend one for a mood/genre request such as romantic, sad, devotional, party or relaxing. For an exact title, pass title and artist. For a mood-only request, pass the mood plus optional language (for example 'Hindi romantic songs'); YouTube's relevance-ranked matching result may be selected automatically. Use MYRA Accessibility Service to select a relevant visible result, then verify the watch page/player and start playback only through an explicit Play control if paused. Never tap an unrelated result or claim playback started without observing a Play/Pause player state.",
            commandType = AppCommand.YOUTUBE_SEARCH_PLAY,
            parameters = mapOf("query" to ("STRING" to "Exact song, artist, or video search query")),
            requiredParams = listOf("query"),
        ),
        ToolDefinition(
            name = "control_media",
            description = "Control the currently active Android media session in any supported media app. Actions: play, pause, next, previous, stop. Requires MYRA Notification Access so Android can expose media sessions. Select only one unambiguous active/paused session; verify playback state after play/pause/stop and metadata change after next/previous. Never claim a track changed if it cannot be verified.",
            commandType = AppCommand.MEDIA_CONTROL,
            parameters = mapOf("action" to ("STRING" to "One of: play, pause, next, previous, stop")),
            requiredParams = listOf("action"),
        ),
        ToolDefinition(
            name = "open_app",
            description = "Open an installed Android application by its name (e.g. YouTube, WhatsApp, Maps, Spotify).",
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
            name = "scroll_visible_social_feed",
            description = "Scroll the currently foreground Instagram or Facebook screen up or down by a bounded number of steps (1 to 3). Requires MYRA Accessibility Service and the intended social screen already open. Login/verification gates and screens without a unique scrollable area are refused. This does not like, follow, message, or publish anything.",
            commandType = AppCommand.SOCIAL_SCROLL_FEED,
            parameters = mapOf(
                "direction" to ("STRING" to "up or down"),
                "steps" to ("STRING" to "Number of scroll steps, 1 to 3; default 1"),
            ),
            requiredParams = listOf("direction"),
        ),
        ToolDefinition(
            name = "prepare_social_post",
            description = "Place the exact user-provided caption into one unique visible Instagram/Facebook post composer that the user has already opened. Requires MYRA Accessibility Service and an already-open composer. It never taps Share/Post/Publish; the user reviews and publishes manually. Refuses login gates, multiple editable fields, or ambiguous screens.",
            commandType = AppCommand.SOCIAL_PREPARE_POST,
            parameters = mapOf("caption" to ("STRING" to "Exact user-provided post caption, maximum 2000 characters")),
            requiredParams = listOf("caption"),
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
            name = "lookup_contact",
            description = "Look up one exact saved contact or Prime Contact and read back the matched display name and phone number. Never place a call or send a message. Refuse ambiguous matches and require Contacts permission for device contacts.",
            commandType = AppCommand.LOOKUP_CONTACT,
            parameters = mapOf("target" to ("STRING" to "Exact contact name or phone number to look up")),
            requiredParams = listOf("target"),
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
            name = "reply_to_notification",
            description = "Prepare a reply to one exact currently active safe notification that exposes exactly one Android RemoteInput reply action. Match target exactly to the notification sender/title or app label. Read the exact app, sender and reply text aloud and wait for one explicit yes/no confirmation. On yes, recheck that the same notification is still active and submit only through its RemoteInput action. Never reply to OTP, password, PIN, CVV, account/card or financial/payment notifications; never invent a reply action or claim delivery/read receipt.",
            commandType = AppCommand.NOTIFICATION_REPLY,
            parameters = mapOf(
                "target" to ("STRING" to "Exact visible notification sender/title or app label"),
                "message" to ("STRING" to "Exact reply text, maximum 1000 characters"),
            ),
            requiredParams = listOf("target", "message"),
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
            name = "search_nearby",
            description = "Open an Android Maps search for a nearby category or place such as ATM, hospital, petrol pump, or pharmacy. Search results depend on the map area and the Maps app's own location access. Opening the search is not proof that a place is open, nearby, or available; report only that the search screen opened.",
            commandType = AppCommand.SEARCH_NEARBY,
            parameters = mapOf("query" to ("STRING" to "Nearby place or category to search, maximum 100 characters")),
            requiredParams = listOf("query"),
        ),
        ToolDefinition(
            name = "run_security_monitor",
            description = "Run a read-only security posture check of MYRA itself and the current Android network validation state. Records findings in local encrypted history. Does not inspect other installed apps, scan/probe peers, connect to devices, or perform malware analysis.",
            commandType = AppCommand.RUN_SECURITY_MONITOR,
        ),
        ToolDefinition(
            name = "run_termux_authorized_host_discovery",
            description = "After the user explicitly confirms the exact private RFC1918 CIDR, hand off a fixed Nmap ping/host-discovery profile to Termux. Only /24 through /30 private ranges are accepted. Requires Termux 0.109 or newer, RUN_COMMAND permission, and allow-external-apps=true. No arbitrary shell or command input is accepted.",
            commandType = AppCommand.RUN_TERMUX_ALLOWLISTED_TASK,
            parameters = mapOf(
                "cidr" to ("STRING" to "Exact authorized private IPv4 CIDR, for example 192.168.43.0/24"),
                "confirmed" to ("BOOLEAN" to "Must be true only after the user explicitly confirms this exact target scope"),
            ),
            requiredParams = listOf("cidr", "confirmed"),
        ),
        ToolDefinition(
            name = "run_termux_authorized_top_port_scan",
            description = "After the user explicitly confirms the exact private RFC1918 CIDR, hand off a fixed Nmap TCP connect check of only the top 20 common ports. Only /24 through /30 private ranges are accepted. No version detection, NSE scripts, exploit checks, arbitrary ports, public targets, or custom shell input. Requires Termux 0.109 or newer, RUN_COMMAND permission, and allow-external-apps=true.",
            commandType = AppCommand.RUN_TERMUX_AUTHORIZED_PORT_SCAN,
            parameters = mapOf(
                "cidr" to ("STRING" to "Exact authorized private IPv4 CIDR, for example 192.168.43.0/24"),
                "confirmed" to ("BOOLEAN" to "Must be true only after the user explicitly confirms this exact target scope"),
            ),
            requiredParams = listOf("cidr", "confirmed"),
        ),
        ToolDefinition(
            name = "run_termux_local_network_diagnostics",
            description = "Use a fixed Termux ip utility profile to read only this phone's interface addresses, local route table, or interface counters. Allowed profiles: interfaces, routes, link-stats. No target device is contacted and no packets are sent by these local diagnostics. Requires Termux RUN_COMMAND permission and allow-external-apps=true.",
            commandType = AppCommand.RUN_TERMUX_LOCAL_DIAGNOSTICS,
            parameters = mapOf("profile" to ("STRING" to "One of: interfaces, routes, link-stats")),
            requiredParams = listOf("profile"),
        ),
        ToolDefinition(
            name = "run_termux_clamav_downloads_scan",
            description = "After explicit user confirmation, hand off a fixed read-only ClamAV scan of /sdcard/Download. Bounded to 2000 files, 50 MB per file, and 200 MB total scan size. Requires Termux shared storage setup, ClamAV installed, RUN_COMMAND permission, and allow-external-apps=true. Does not delete, quarantine, or modify files; terminal output must be reviewed by the user.",
            commandType = AppCommand.RUN_TERMUX_CLAMAV_DOWNLOADS_SCAN,
            parameters = mapOf("confirmed" to ("BOOLEAN" to "Must be true only after the user explicitly confirms scanning the shared Downloads folder")),
            requiredParams = listOf("confirmed"),
        ),
        ToolDefinition(
            name = "run_termux_tool_version_check",
            description = "Run one fixed version-only check for an installed Termux security or static-analysis utility: nmap-version, sqlmap-version, nikto-version, yara-version, clamav-version, apktool-version, or jadx-version, or termux-preflight. Preflight reports AVAILABLE/MISSING for Termux binaries and the NetHunter launcher; it accepts no target, file path, shell, or arbitrary arguments. Requires Termux RUN_COMMAND permission and allow-external-apps=true.",
            commandType = AppCommand.RUN_TERMUX_TOOL_VERSION_CHECK,
            parameters = mapOf("profile" to ("STRING" to "One of: termux-preflight, nmap-version, sqlmap-version, nikto-version, yara-version, clamav-version, apktool-version, jadx-version")),
            requiredParams = listOf("profile"),
        ),
        ToolDefinition(
            name = "run_nethunter_lab_tool",
            description = "Run a fixed Kali/NetHunter CLI task through installed NetHunter Rootless userspace: preflight report of installed Kali tools/storage, SQLMap low-impact banner check or Nikto bounded check against a confirmed localhost/private RFC1918 lab URL; YARA scan of one local file capped at 50 MB using one .yar/.yara rules file; or Apktool/JADX analysis of one local APK capped at 200 MB in Downloads, with output-directory verification and no overwrite. Requires Termux 0.109 or newer, RUN_COMMAND permission, NetHunter Rootless installed, allow-external-apps=true, and explicit confirmation. No arbitrary shell, public target, database dump, exploit shell, or file deletion. Rootless uses proot and does not grant Android root or custom-kernel features.",
            commandType = AppCommand.RUN_NETHUNTER_LAB_TOOL,
            parameters = mapOf(
                "tool" to ("STRING" to "One of: preflight, sqlmap, nikto, yara, apktool, jadx"),
                "target" to ("STRING" to "For sqlmap/nikto: exact http(s) localhost/private IPv4 lab URL; for yara: one local file path under /sdcard/Download"),
                "rules_path" to ("STRING" to "For yara only: one .yar/.yara rules file under /sdcard/Download"),
                "apk_path" to ("STRING" to "For apktool/jadx only: one .apk file under /sdcard/Download"),
                "confirmed" to ("BOOLEAN" to "Must be true only after the user confirms the exact URL or local file paths"),
            ),
            requiredParams = listOf("tool", "confirmed"),
        ),
        ToolDefinition(
            name = "get_last_nethunter_task_result",
            description = "Read the latest captured Termux or NetHunter task result, including stdout/stderr transcript, process exit code, bridge error, missing-tool preflight report, and APK analyzer output-directory verification. Reports pending/no-callback distinctly; it never starts or repeats a task.",
            commandType = AppCommand.GET_LAST_NETHUNTER_RESULT,
        ),
        ToolDefinition(
            name = "get_security_finding_history",
            description = "Read the most recent MYRA Security Monitor findings saved locally. Returns at most 20 entries and does not run a new scan.",
            commandType = AppCommand.GET_SECURITY_FINDING_HISTORY,
        ),
        ToolDefinition(
            name = "get_voice_reliability_status",
            description = "Read MYRA background reliability indicators: microphone/notification permissions, wake service state, actual Vosk worker and AudioRecord capture flags, CPU wake-lock flag, Gemini Live foreground-service wrapper state, call monitor, GPS monitor state/fix age, and battery-optimization exemption. Reports Android's boot-time microphone-service restriction, device model/API, Doze, Battery Saver, display/Keyguard state, wake-lock/audio-capture flags, Accessibility setting and live connection, location permission/provider, SMS-draft handler readiness, and call permission. Explicitly states that status flags do not prove screen-off success or Gemini WebSocket connectivity. Read-only; does not start recording or modify AudioEngine.",
            commandType = AppCommand.GET_VOICE_RELIABILITY_STATUS,
        ),
        ToolDefinition(
            name = "get_local_network_status",
            description = "Read Android's current network type, validation state, local IP addresses, a suggested private Wi-Fi CIDR when safely derivable, default gateway, DNS, and this device's Wi-Fi SSID/MAC only when Android exposes them. A suggested CIDR is informational only and is never scanned without separate explicit confirmation. On Android API 36+, read Wi-Fi tethering interface state through the public TetheringManager callback; connected hotspot client inventory remains unavailable. Read-only; does not enumerate other devices, scan, probe or connect.",
            commandType = AppCommand.GET_LOCAL_NETWORK_STATUS,
        ),
        ToolDefinition(
            name = "validate_authorized_network_scope",
            description = "Validate a private RFC1918 IPv4 CIDR range for a future local-network security check. Requires the user to explicitly confirm the exact CIDR. Only /24 through /30 ranges (maximum 254 hosts) are accepted. This command validates scope only; it does not scan, connect to, or probe any device.",
            commandType = AppCommand.VALIDATE_NETWORK_SCOPE,
            parameters = mapOf(
                "cidr" to ("STRING" to "Exact private IPv4 network CIDR, for example 192.168.43.0/24"),
                "confirmed" to ("BOOLEAN" to "Must be true only after the user explicitly confirms this exact CIDR scope"),
            ),
            requiredParams = listOf("cidr", "confirmed"),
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
            description = "Multi-step foreground-app automation for installed third-party apps. Use inspect first, then perform one exact visible action at a time and inspect again until the user's safe task is complete. Supported actions: open_settings (requires target_app), inspect, click (exact unique visible safe control), toggle (exact unique switch with enabled), type (user-provided text only into a focused non-password safe field), scroll (up/down), and back. Never stop after merely opening the requested app when the user asked for a task inside it. Never type or inspect banking/payment apps, passwords, OTPs, PINs, CVV, or authentication screens. Refuse ambiguous controls and destructive, financial, calling, sending, posting, purchasing, or sharing actions unless the dedicated safe flow and required explicit confirmation are used. Cannot bypass app permissions, paywalls, captchas, or Android security. Verify every action and report blockers honestly.",
            commandType = AppCommand.AUTOMATE_APP_SCREEN,
            parameters = mapOf(
                "action" to ("STRING" to "open_settings, inspect, click, toggle, type, scroll, or back"),
                "target_app" to ("STRING" to "Optional exact installed app name to open and verify before app-specific Settings automation; required for open_settings and app-specific toggle"),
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
            name = "browser_control",
            description = "Provide safe controls for a supported foreground Android browser (Chrome, Firefox, Edge, Brave, Samsung Internet, Opera, DuckDuckGo or Vivaldi): inspect visible page labels, go back, scroll up/down, or activate one unique visible Reload/Refresh control. Also open only a user-supplied HTTPS URL. For back/scroll/refresh, require MYRA Accessibility Service and verify the foreground package is an approved browser. Never read hidden page data, passwords, autofill, OTPs or payment details; never clear history/cookies, download files, submit forms, purchase, or change account settings. Report only actions actually accepted by Android/UI.",
            commandType = AppCommand.BROWSER_CONTROL,
            parameters = mapOf(
                "action" to ("STRING" to "One of: open_url, inspect, back, scroll_up, scroll_down, refresh"),
                "url" to ("STRING" to "Required only for open_url: full HTTPS URL supplied by the user"),
            ),
            requiredParams = listOf("action"),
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
            description = "Open MYRA's SOS review screen only when the user explicitly asks for SOS/emergency help. The user may Cancel without creating a message. Only after the user taps Confirm does MYRA prepare an SMS draft for the first saved Prime Contact, adding a fresh location link only if permission and a recent accurate fix are available. Never auto-send: the user must review the recipient/message and tap Send in the SMS app. If no Prime Contact is saved, explain that one must be added in MYRA Settings first.",
            commandType = AppCommand.SEND_SOS_ALERT,
        ),
        ToolDefinition(
            name = "create_calendar_event",
            description = "Open a calendar event draft for the user to review and save. Require an event title and explicit start/end date-times in ISO-8601 format including UTC offset, for example 2027-01-05T14:00:00+05:30. If timezone is unknown, ask the user instead of guessing. Optional description and location may be included. Never claim the event is saved; the user must review and tap Save in their calendar app.",
            commandType = AppCommand.CREATE_CALENDAR_EVENT,
            parameters = mapOf(
                "title" to ("STRING" to "Event title, 1 to 120 characters"),
                "start_time" to ("STRING" to "ISO-8601 start date-time including UTC offset"),
                "end_time" to ("STRING" to "ISO-8601 end date-time including UTC offset"),
                "description" to ("STRING" to "Optional event description, maximum 2000 characters"),
                "location" to ("STRING" to "Optional event location, maximum 200 characters"),
            ),
            requiredParams = listOf("title", "start_time", "end_time"),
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
            description = "Open MYRA Productivity workspace. If the user names a file, pass its exact or distinctive name as query; the user must first select an accessible storage root in Android Picker and run the scan. MYRA then shows matching file names for the user to select. Rename, move and delete still require the user to select the exact file; delete always requires on-screen confirmation. Never claim a file operation happened merely because the workspace opened.",
            commandType = AppCommand.OPEN_PRODUCTIVITY_TOOLS,
            parameters = mapOf("query" to ("STRING" to "Optional file name or distinctive search text requested by the user")),
            requiredParams = emptyList(),
        ),
        ToolDefinition(
            name = "open_macro_automation",
            description = "Open MYRA Macro Automation to record, review, or manage safe visible UI macros. This only opens the screen; it never starts recording or replays a macro automatically. Every replay remains subject to the on-screen step preview and explicit confirmation.",
            commandType = AppCommand.OPEN_MACRO_AUTOMATION,
        ),
        ToolDefinition(
            name = "open_email_inbox",
            description = "Open the user's installed email app inbox. This does not read, send, or modify any email.",
            commandType = AppCommand.OPEN_EMAIL_INBOX,
        ),
        ToolDefinition(
            name = "compose_email",
            description = "Prepare an email draft in the installed email app. Always leave the final Send action to the user. Provide a valid recipient email address when known; subject is optional and body is required.",
            commandType = AppCommand.EMAIL_DRAFT,
            parameters = mapOf(
                "recipient" to ("STRING" to "Recipient email address; optional if the user wants to choose it in the email app"),
                "subject" to ("STRING" to "Email subject; optional"),
                "body" to ("STRING" to "Exact email body written or dictated by the user"),
            ),
            requiredParams = listOf("body"),
        ),
        ToolDefinition(
            name = "set_recurring_reminder",
            description = "Create a repeating local reminder. Choose repeat as daily or weekly. The first notification is scheduled after 1 to 10080 minutes; later notifications repeat every day or every 7 days. Android may defer background alarms. The reminder is stored locally and restored after reboot.",
            commandType = AppCommand.SET_RECURRING_REMINDER,
            parameters = mapOf(
                "title" to ("STRING" to "Reminder title"),
                "delay_minutes" to ("STRING" to "Minutes until the first reminder, 1 to 10080"),
                "repeat" to ("STRING" to "Repeat interval: daily or weekly"),
            ),
            requiredParams = listOf("title", "delay_minutes", "repeat"),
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
            name = "read_missed_calls",
            description = "Read up to the five most recent missed incoming cellular calls from Android call history. This is read-only, requires the user to grant Call Log permission in MYRA Diagnostics, masks phone numbers to the last four digits, and never calls or messages anyone.",
            commandType = AppCommand.READ_MISSED_CALLS,
        ),
        ToolDefinition(
            name = "get_battery",
            description = "Read the current battery percentage, charging state, power status, RAM usage and current time from Android. This is read-only.",
            commandType = AppCommand.DEVICE_STATUS,
        ),
        ToolDefinition(
            name = "get_device_status",
            description = "Get battery percentage, RAM usage, and current time.",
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
            "validate_authorized_network_scope", "run_termux_authorized_host_discovery", "run_termux_authorized_top_port_scan" -> {
                if (!args.getBoolean("confirmed")) {
                    return "Explicit confirmation of this exact private network CIDR is required."
                }
                if (args.getString("cidr").length > 18) return "Network CIDR is too long."
            }
            "run_nethunter_lab_tool" -> {
                if (!args.getBoolean("confirmed")) return "Explicit confirmation is required for the exact NetHunter lab target or local file."
                val validation = NetHunterAllowlistedWorkflow.createTask(
                    tool = args.optString("tool"),
                    target = args.optString("target"),
                    rulesPath = args.optString("rules_path"),
                    apkPath = args.optString("apk_path"),
                    userConfirmedExactScope = true,
                )
                validation.exceptionOrNull()?.message?.let { return it }
            }
            "run_termux_clamav_downloads_scan" -> {
                if (!args.getBoolean("confirmed")) return "Explicit confirmation is required before scanning the Downloads folder."
            }
            "run_termux_tool_version_check" -> {
                if (args.optString("profile").trim().lowercase() !in setOf(
                    "termux-preflight", "nmap-version", "sqlmap-version", "nikto-version", "yara-version",
                    "clamav-version", "apktool-version", "jadx-version",
                )) return "Unknown Termux tool version profile."
            }
            "lookup_contact" -> if (args.optString("target").length > 80) return "Contact name or number is too long."
            "search_nearby" -> if (args.optString("query").length > 100) {
                return "Nearby search query must be 100 characters or fewer."
            }
            "scroll_visible_social_feed" -> {
                if (args.optString("direction").lowercase() !in setOf("up", "down")) {
                    return "direction must be up or down."
                }
                if (args.has("steps") && args.optString("steps").toIntOrNull()?.let { it in 1..3 } != true) {
                    return "steps must be from 1 to 3."
                }
            }
            "prepare_social_post" -> if (args.optString("caption").isBlank() || args.optString("caption").length > 2_000) {
                return "caption must contain 1 to 2000 characters."
            }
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
            "control_media" -> if (args.optString("action").lowercase() !in setOf("play", "pause", "next", "previous", "stop")) {
                return "Argument 'action' must be play, pause, next, previous, or stop."
            }
            "adjust_volume" -> if (args.optString("direction").lowercase() !in setOf("up", "down")) {
                return "Argument 'direction' must be 'up' or 'down'."
            }
            "automate_app_screen" -> {
                val action = args.optString("action").lowercase()
                when (action) {
                    "open_settings", "inspect", "back" -> Unit
                    "click" -> if (args.optString("label").isBlank()) return "click requires the exact visible label."
                    "toggle" -> if (args.optString("label").isBlank() || !args.has("enabled")) return "toggle requires label and enabled."
                    "type" -> if (args.optString("text").isBlank()) return "type requires non-empty user-provided text."
                    "scroll" -> if (args.optString("direction").lowercase() !in setOf("up", "down")) return "scroll direction must be up or down."
                    else -> return "action must be inspect, click, toggle, type, scroll, or back."
                }
                if (args.optString("target_app").length > 80) return "target_app is too long."
                if (action == "open_settings" && args.optString("target_app").isBlank()) return "open_settings requires the exact target_app name."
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
            "compose_email" -> {
                val recipient = args.optString("recipient").trim()
                val subject = args.optString("subject")
                val body = args.optString("body")
                if (recipient.length > 254 || (recipient.isNotEmpty() &&
                    !Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", RegexOption.IGNORE_CASE).matches(recipient))
                ) return "Recipient must be a valid email address."
                if (subject.length > 180) return "Email subject is too long."
                if (body.isBlank() || body.length > 8000) return "Email body must contain 1 to 8000 characters."
            }
            "set_recurring_reminder" -> {
                if (args.optString("delay_minutes").toIntOrNull()?.let { it in 1..10080 } != true) {
                    return "Argument 'delay_minutes' must be between 1 and 10080."
                }
                if (args.optString("repeat").lowercase() !in setOf("daily", "weekly")) {
                    return "Argument 'repeat' must be daily or weekly."
                }
                if (args.optString("title").isBlank() || args.optString("title").length > 180) {
                    return "Reminder title must contain 1 to 180 characters."
                }
            }
            "set_reminder" -> if (args.optString("delay_minutes").toIntOrNull()?.let { it in 1..10080 } != true) {
                return "Argument 'delay_minutes' must be between 1 and 10080."
            }
            "create_calendar_event" -> {
                val title = args.optString("title").trim()
                if (title.isBlank() || title.length > 120) return "Event title must contain 1 to 120 characters."
                if (args.optString("description").length > 2000) return "Event description is too long."
                if (args.optString("location").length > 200) return "Event location is too long."
                val start = runCatching { OffsetDateTime.parse(args.optString("start_time")).toInstant().toEpochMilli() }.getOrNull()
                    ?: return "start_time must be ISO-8601 with an explicit UTC offset."
                val end = runCatching { OffsetDateTime.parse(args.optString("end_time")).toInstant().toEpochMilli() }.getOrNull()
                    ?: return "end_time must be ISO-8601 with an explicit UTC offset."
                if (start < System.currentTimeMillis() - 60_000L || end <= start) {
                    return "Calendar event must have a future start time and an end time after its start."
                }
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
            "control_media" -> AppCommand(AppCommand.MEDIA_CONTROL, mapOf("action" to args.getString("action").lowercase()))
            "open_app" -> AppCommand(AppCommand.OPEN_APP, mapOf("app_name" to args.getString("app_name")))
            "like_visible_social_post" -> AppCommand(AppCommand.SOCIAL_LIKE_POST)
            "scroll_visible_social_feed" -> AppCommand(AppCommand.SOCIAL_SCROLL_FEED, mapOf("direction" to args.getString("direction").lowercase(), "steps" to args.optString("steps", "1")))
            "prepare_social_post" -> AppCommand(AppCommand.SOCIAL_PREPARE_POST, mapOf("caption" to args.getString("caption")))
            "send_social_message" -> AppCommand(AppCommand.SOCIAL_SEND_MESSAGE, mapOf("target" to args.getString("target"), "message" to args.getString("message")))
            "read_visible_social_screen" -> AppCommand(AppCommand.SOCIAL_READ_SCREEN)
            "close_app" -> AppCommand(AppCommand.CLOSE_APP)
            "lookup_contact" -> AppCommand(AppCommand.LOOKUP_CONTACT, mapOf("target" to args.getString("target")))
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
            "open_email_inbox" -> AppCommand(AppCommand.OPEN_EMAIL_INBOX)
            "compose_email" -> AppCommand(AppCommand.EMAIL_DRAFT, buildMap { if (args.has("recipient")) put("recipient", args.optString("recipient")); if (args.has("subject")) put("subject", args.optString("subject")); put("body", args.getString("body")) })
            "send_whatsapp_message" -> AppCommand(AppCommand.WHATSAPP_MSG, mapOf("target" to args.getString("target"), "message" to args.getString("message")))
            "read_whatsapp_unread" -> AppCommand(AppCommand.WHATSAPP_UNREAD)
            "read_recent_notifications" -> AppCommand(AppCommand.READ_RECENT_NOTIFICATIONS, mapOf("limit" to args.optString("limit", "5")))
            "reply_to_notification" -> AppCommand(AppCommand.NOTIFICATION_REPLY, mapOf("target" to args.getString("target").trim(), "message" to args.getString("message").trim()))
            "manage_whatsapp_chat" -> AppCommand(AppCommand.WHATSAPP_CHAT_ACTION, mapOf("target" to args.getString("target"), "action" to args.getString("action").lowercase(), "limit" to args.optString("limit", "3")))
            "set_flashlight" -> AppCommand(if (args.getBoolean("enabled")) AppCommand.FLASHLIGHT_ON else AppCommand.FLASHLIGHT_OFF)
            "adjust_volume" -> AppCommand(if (args.getString("direction").lowercase() == "down") AppCommand.VOLUME_DOWN else AppCommand.VOLUME_UP)
            "open_connectivity_settings" -> AppCommand(if (args.getString("type").lowercase() == "bluetooth") AppCommand.BLUETOOTH_SETTINGS else AppCommand.WIFI_SETTINGS)
            "navigate_maps" -> AppCommand(AppCommand.NAVIGATE_MAPS, mapOf("destination" to args.getString("destination")))
            "search_nearby" -> AppCommand(AppCommand.SEARCH_NEARBY, mapOf("query" to args.getString("query").trim()))
            "get_current_location" -> AppCommand(AppCommand.GET_CURRENT_LOCATION)
            "get_local_network_status" -> AppCommand(AppCommand.GET_LOCAL_NETWORK_STATUS)
            "get_voice_reliability_status" -> AppCommand(AppCommand.GET_VOICE_RELIABILITY_STATUS)
            "run_security_monitor" -> AppCommand(AppCommand.RUN_SECURITY_MONITOR)
            "get_last_nethunter_task_result" -> AppCommand(AppCommand.GET_LAST_NETHUNTER_RESULT)
            "get_security_finding_history" -> AppCommand(AppCommand.GET_SECURITY_FINDING_HISTORY)
            "run_nethunter_lab_tool" -> AppCommand(
                AppCommand.RUN_NETHUNTER_LAB_TOOL,
                buildMap {
                    put("tool", args.getString("tool").trim().lowercase())
                    put("confirmed", args.getBoolean("confirmed").toString())
                    if (args.has("target")) put("target", args.optString("target").trim())
                    if (args.has("rules_path")) put("rules_path", args.optString("rules_path").trim())
                    if (args.has("apk_path")) put("apk_path", args.optString("apk_path").trim())
                },
            )
            "run_termux_clamav_downloads_scan" -> AppCommand(AppCommand.RUN_TERMUX_CLAMAV_DOWNLOADS_SCAN, mapOf("confirmed" to args.getBoolean("confirmed").toString()))
            "run_termux_tool_version_check" -> AppCommand(AppCommand.RUN_TERMUX_TOOL_VERSION_CHECK, mapOf("profile" to args.getString("profile").trim().lowercase()))
            "run_termux_local_network_diagnostics" -> AppCommand(AppCommand.RUN_TERMUX_LOCAL_DIAGNOSTICS, mapOf("profile" to args.getString("profile").trim().lowercase()))
            "run_termux_authorized_host_discovery" -> AppCommand(
                AppCommand.RUN_TERMUX_ALLOWLISTED_TASK,
                mapOf("cidr" to args.getString("cidr").trim(), "confirmed" to args.getBoolean("confirmed").toString()),
            )
            "run_termux_authorized_top_port_scan" -> AppCommand(
                AppCommand.RUN_TERMUX_AUTHORIZED_PORT_SCAN,
                mapOf("cidr" to args.getString("cidr").trim(), "confirmed" to args.getBoolean("confirmed").toString()),
            )
            "validate_authorized_network_scope" -> AppCommand(AppCommand.VALIDATE_NETWORK_SCOPE, mapOf("cidr" to args.getString("cidr").trim(), "confirmed" to args.getBoolean("confirmed").toString()))
            "open_gps_monitor" -> AppCommand(AppCommand.OPEN_GPS_MONITOR)
            "open_productivity_tools" -> AppCommand(AppCommand.OPEN_PRODUCTIVITY_TOOLS, mapOf("query" to args.optString("query").take(120)))
            "open_macro_automation" -> AppCommand(AppCommand.OPEN_MACRO_AUTOMATION)
            "open_location_settings" -> AppCommand(AppCommand.OPEN_LOCATION_SETTINGS)
            "automate_app_screen" -> AppCommand(
                AppCommand.AUTOMATE_APP_SCREEN,
                buildMap {
                    put("action", args.getString("action").lowercase())
                    if (args.has("target_app")) put("target_app", args.optString("target_app").trim())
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
            "browser_control" -> AppCommand(AppCommand.BROWSER_CONTROL, buildMap {
                put("action", args.getString("action").trim().lowercase())
                if (args.has("url")) put("url", args.optString("url").trim())
            })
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
            "create_calendar_event" -> AppCommand(AppCommand.CREATE_CALENDAR_EVENT, buildMap {
                put("title", args.getString("title").trim())
                put("start_time", args.getString("start_time"))
                put("end_time", args.getString("end_time"))
                if (args.has("description")) put("description", args.optString("description"))
                if (args.has("location")) put("location", args.optString("location"))
            })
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
            "set_recurring_reminder" -> AppCommand(AppCommand.SET_RECURRING_REMINDER, mapOf("title" to args.getString("title"), "delay_minutes" to args.getString("delay_minutes"), "repeat" to args.getString("repeat").lowercase()))
            "read_missed_calls" -> AppCommand(AppCommand.READ_MISSED_CALLS)
            "get_battery" -> AppCommand(AppCommand.DEVICE_STATUS)
            "get_device_status" -> AppCommand(AppCommand.DEVICE_STATUS)
            "send_to_pc_companion" -> AppCommand(AppCommand.SEND_TO_PC, mapOf("payload" to args.getString("payload")))
            else -> null
        }
    }
}
