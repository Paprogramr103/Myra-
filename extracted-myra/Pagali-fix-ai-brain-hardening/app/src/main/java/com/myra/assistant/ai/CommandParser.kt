package com.myra.assistant.ai

import com.myra.assistant.model.AppCommand

/**
 * Fast local Hinglish + English command router.
 * Converts direct voice/text intents into structured AppCommands without waiting for cloud roundtrips.
 */
object CommandParser {

    fun parse(rawInput: String): AppCommand? {
        val text = rawInput.trim().replace(Regex("""^(?:hey\s+myra|hi\s+myra|hello\s+myra|ok\s+myra|suno\s+myra|hey\s*मायरा|hi\s*मायरा|hello\s*मायरा|ok\s*मायरा|हे\s*मायरा|सुनो\s*मायरा)[,،\s]*""", RegexOption.IGNORE_CASE), "").trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()

        // Chrome-directed searches: search the full query, open Chrome, and return sourced results.
        val chromeSearchPatterns = listOf(
            Regex("""^(?:chrome|google chrome|crom|क्रोम)\s+(?:par|pe|mein|me|पर|पे|में)\s+(.+?)\s+(?:search|सर्च)\s+(?:karo|kar do|karke batao|search karke batao|batao|bataiye|करो|कर दो|करके बताओ|बताओ|बताइए)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:search|सर्च)\s+(.+?)\s+(?:on|in|par|pe)\s+(?:chrome|google chrome|crom|क्रोम)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:open|launch|kholo|खोलो)\s+(?:chrome|google chrome|crom|क्रोम)\s+(?:and|aur|और)\s+(?:search|सर्च)\s+(.+?)(?:\s+(?:for me|mere liye))?$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:chrome|google chrome|crom|क्रोम)\s+(?:par|pe|mein|me|पर|पे|में)\s+(.+?)\s+(?:dhundo|ढूँढो|खोजो)$""", RegexOption.IGNORE_CASE),
        )
        chromeSearchPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 240 }
            ?.let { return AppCommand(AppCommand.WEB_SEARCH, mapOf("query" to it, "open_in_chrome" to "true")) }

        // Google-directed search requests: keep the whole topic and explicitly open the result in Chrome.
        val googleSearchPatterns = listOf(
            Regex("""^(?:google|गूगल)\s+(?:par|pe|mein|me|पर|पे|में)\s+(.+?)\s+(?:search|सर्च|dhundo|ढूंढो|ढूँढो|खोजो)\s*(?:karo|kar do|karke batao|batao|बताओ|बताइए|करो|कर दो)?$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:search|सर्च)\s+(.+?)\s+(?:on|in|par|pe|पर|पे|में)\s+(?:google|गूगल)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:google|गूगल)\s+(?:par|pe|mein|me|पर|पे|में)\s+(.+?)\s+(?:pata karo|batao|बताओ|पता करो)$""", RegexOption.IGNORE_CASE),
        )
        val expandedGoogleSearchPatterns = googleSearchPatterns + listOf(
            Regex("""^(?:google|गूगल)\s+(?:me|mein|में)\s+(?:search|सर्च)\s+(.+?)(?:\s+(?:karo|kar do|please|करो|कर दो))?$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:google|गूगल)\s+(?:par|pe|में|पर)\s+(?:search|सर्च)\s+(?:karo|kar do|करो|कर दो)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:google|गूगल)\s+(?:par|pe|में|पर)\s+(.+?)\s+(?:search|सर्च)\s+(?:karna|karna hai|karo|kar do|करना|करना है|करो|कर दो)$""", RegexOption.IGNORE_CASE),
        )
        expandedGoogleSearchPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 240 }
            ?.let { return AppCommand(AppCommand.WEB_SEARCH, mapOf("query" to it, "open_in_chrome" to "true", "search_provider" to "google")) }

        // 1. Prime Contacts
        if (lower.contains("close friend") || lower.contains("best friend") || lower.contains("first prime")) {
            return if (lower.contains("msg") || lower.contains("message")) {
                AppCommand(AppCommand.PRIME_MSG, mapOf("index" to "0"))
            } else {
                AppCommand(AppCommand.PRIME_CALL, mapOf("index" to "0"))
            }
        }
        if (lower.contains("second contact") || lower.contains("dusre contact") || lower.contains("second prime")) {
            return if (lower.contains("msg") || lower.contains("message")) {
                AppCommand(AppCommand.PRIME_MSG, mapOf("index" to "1"))
            } else {
                AppCommand(AppCommand.PRIME_CALL, mapOf("index" to "1"))
            }
        }
        if (lower.contains("meri jaan") || lower.contains("my love")) {
            return if (lower.contains("call") || lower.contains("phone") || lower.contains("कॉल") || lower.contains("फोन")) {
                AppCommand(AppCommand.PRIME_CALL, mapOf("index" to "0"))
            } else {
                AppCommand(AppCommand.PRIME_MSG, mapOf("index" to "0"))
            }
        }

        // 2. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light") ||
            lower.contains("light") || lower.contains("टॉर्च") || lower.contains("फ्लैशलाइट") || lower.contains("लाइट")
        ) {
            if (lower.contains("on") || lower.contains("chalu") || lower.contains("jalao") ||
                lower.contains("चालू") || lower.contains("जलाओ") || lower.contains("जला दो") || lower.contains("ऑन")
            ) return AppCommand(AppCommand.FLASHLIGHT_ON)
            if (lower.contains("off") || lower.contains("band") || lower.contains("bujhao") ||
                lower.contains("बंद") || lower.contains("बुझाओ") || lower.contains("बुझा दो") || lower.contains("ऑफ")
            ) return AppCommand(AppCommand.FLASHLIGHT_OFF)
        }

        // 3. Volume
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("sound") ||
            lower.contains("आवाज़") || lower.contains("आवाज") || lower.contains("ध्वनि")
        ) {
            if (lower.contains("up") || lower.contains("badhao") || lower.contains("increase") ||
                lower.contains("tez") || lower.contains("zyada") || lower.contains("बढ़ाओ") ||
                lower.contains("तेज") || lower.contains("ज़्यादा") || lower.contains("ज्यादा")
            ) return AppCommand(AppCommand.VOLUME_UP)
            if (lower.contains("down") || lower.contains("kam") || lower.contains("decrease") ||
                lower.contains("slow") || lower.contains("कम") || lower.contains("घटाओ") || lower.contains("धीमा")
            ) return AppCommand(AppCommand.VOLUME_DOWN)
        }

        // 4. Wi-Fi & Bluetooth: state-change intents must route to the verified toggle executor.
        val asksForSettingsScreen = listOf("setting", "settings", "kholo", "open", "सेटिंग", "खोलो", "खोलें")
            .any(lower::contains)
        val asksToEnable = listOf("on", "enable", "turn on", "chalu", "चालू", "ऑन", "शुरू")
            .any(lower::contains)
        val asksToDisable = listOf("off", "disable", "turn off", "band", "बंद", "ऑफ")
            .any(lower::contains)
        val wifiMentioned = listOf("wifi", "wi-fi", "वाई-फाई", "वाईफाई", "वाई फाई").any(lower::contains)
        val bluetoothMentioned = listOf("bluetooth", "ब्लूटूथ").any(lower::contains)
        if ((wifiMentioned || bluetoothMentioned) && (asksToEnable || asksToDisable)) {
            val setting = if (wifiMentioned) "wifi" else "bluetooth"
            return AppCommand(AppCommand.SET_DEVICE_SETTING, mapOf("setting" to setting, "enabled" to asksToEnable.toString()))
        }
        if (wifiMentioned && asksForSettingsScreen) return AppCommand(AppCommand.WIFI_SETTINGS)
        if (bluetoothMentioned && asksForSettingsScreen) return AppCommand(AppCommand.BLUETOOTH_SETTINGS)

        // 5. Parking Assistance
        if (lower.contains("parking") || lower.contains("parked") || lower.contains("gaadi") || lower.contains("car")) {
            if (lower.contains("save") || lower.contains("remember") || lower.contains("yaad") || lower.contains("mark")) {
                return AppCommand(AppCommand.SAVE_PARKING, mapOf("note" to text))
            }
            if (lower.contains("find") || lower.contains("kahan") || lower.contains("where") || lower.contains("locate")) {
                return AppCommand(AppCommand.FIND_PARKING)
            }
        }

        // 6. Camera Vision
        if (
            lower == "camera" ||
            lower.contains("camera kholo") ||
            lower.contains("open camera") ||
            lower.contains("take photo") ||
            lower.contains("photo lo") ||
            lower.contains("tasveer lo") ||
            lower.contains("capture photo") ||
            lower.contains("camera open") ||
            (lower.contains("कैमरा") && (lower.contains("खोलो") || lower.contains("खोल") || lower.contains("ओपन"))) ||
            lower.contains("फोटो लो") || lower.contains("तस्वीर लो") || lower.contains("फोटो खींचो")
        ) {
            return AppCommand(AppCommand.CAMERA_VISION)
        }

        // 7. Barcode / QR Scanner
        if (lower.contains("barcode") || lower.contains("qr code") || lower.contains("qr scan") || lower.contains("scan code") ||
            lower.contains("बारकोड") || lower.contains("क्यूआर कोड") || lower.contains("क्यूआर स्कैन") ||
            lower.contains("क्यू आर कोड")
        ) {
            return AppCommand(AppCommand.SCAN_BARCODE)
        }

        // 7. Maps Navigation
        Regex("""^(?:navigate|directions|route)\s+(?:to\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(text)?.let {
            val dest = it.groupValues[1].trim()
            if (dest.isNotEmpty()) return AppCommand(AppCommand.NAVIGATE_MAPS, mapOf("destination" to dest))
        }
        Regex("""^(.+?)\s+(?:ka\s+rasta|directions|navigate)\s+(?:dikhao|batao|chalo)$""", RegexOption.IGNORE_CASE).find(text)?.let {
            val dest = it.groupValues[1].trim()
            if (dest.isNotEmpty()) return AppCommand(AppCommand.NAVIGATE_MAPS, mapOf("destination" to dest))
        }

        Regex("""^(.+?)\s+का रास्ता\s+(?:दिखाओ|बताओ)$""").find(text)?.let {
            val dest = it.groupValues[1].trim()
            if (dest.isNotEmpty()) return AppCommand(AppCommand.NAVIGATE_MAPS, mapOf("destination" to dest))
        }

        if (
            lower.contains("read social screen") || lower.contains("what is on instagram") ||
            lower.contains("what is on facebook") || lower.contains("screen pe kya hai") ||
            lower.contains("screen par kya hai") || lower.contains("स्क्रीन पर क्या है") ||
            lower.contains("इंस्टाग्राम स्क्रीन पढ़ो") || lower.contains("फेसबुक स्क्रीन पढ़ो")
        ) {
            return AppCommand(AppCommand.SOCIAL_READ_SCREEN)
        }

        // Social-media Like is deliberately limited to the one unambiguous visible Like control.
        if (
            lower.contains("like this post") || lower.contains("like the post") ||
            lower.contains("post ko like") || lower.contains("post like karo") ||
            lower.contains("पोस्ट लाइक") || lower.contains("पोस्ट को लाइक") ||
            lower.contains("इस पोस्ट को लाइक")
        ) {
            return AppCommand(AppCommand.SOCIAL_LIKE_POST)
        }

        // Social DMs are accepted only for an already-open exact recipient conversation.
        val socialMessagePatterns = listOf(
            Regex("""^(?:send\s+)?(?:instagram|facebook|insta|fb)\s+(?:dm|message|msg)\s+to\s+(.+?)\s+(?:saying|that)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+ko\s+(?:instagram|facebook|insta|fb)\s+(?:par\s+)?(?:dm|message|msg)\s+(?:bhejo|bhej\s+do|send\s+karo)\s+(?:ki\s+)?(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:instagram|facebook|insta|fb)\s+(?:par|pe)\s+(.+?)\s+ko\s+(?:dm|message|msg)\s+(?:bhejo|bhej\s+do)\s+(?:ki\s+)?(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+को\s+(?:इंस्टाग्राम|फेसबुक)\s+पर\s+मैसेज\s+भेजो\s+कि\s+(.+)$"""),
        )
        socialMessagePatterns.firstNotNullOfOrNull { it.find(text) }?.let { match ->
            val target = match.groupValues[1].trim()
            val message = match.groupValues[2].trim()
            if (target.isNotBlank() && message.isNotBlank() && target.length <= 80 && message.length <= 2000) {
                return AppCommand(AppCommand.SOCIAL_SEND_MESSAGE, mapOf("target" to target, "message" to message))
            }
        }

        // 8. Accessibility Close / Back / Scroll
        if (lower.contains("band karo") || lower.startsWith("close ")) {
            if (!lower.contains("torch") && !lower.contains("wifi") && !lower.contains("bluetooth")) {
                return AppCommand(AppCommand.CLOSE_APP)
            }
        }
        if (lower == "go back" || lower == "back jao" || lower == "peeche jao") {
            return AppCommand(AppCommand.GO_BACK)
        }
        if (lower.contains("scroll down") || lower.contains("niche scroll")) {
            return AppCommand(AppCommand.SCROLL_DOWN)
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll") || lower.contains("ऊपर स्क्रॉल")) {
            return AppCommand(AppCommand.SCROLL_UP)
        }
        if (Regex("""^(?:swipe|flick)\\s+(?:to\\s+)?(?:the\\s+)?left$""", RegexOption.IGNORE_CASE).matches(text) ||
            lower in setOf("left swipe", "swipe left", "baaye swipe", "बाएं स्वाइप", "बाईं ओर स्वाइप")
        ) return AppCommand(AppCommand.SWIPE_LEFT)
        if (Regex("""^(?:swipe|flick)\\s+(?:to\\s+)?(?:the\\s+)?right$""", RegexOption.IGNORE_CASE).matches(text) ||
            lower in setOf("right swipe", "swipe right", "daye swipe", "दाएं स्वाइप", "दाईं ओर स्वाइप")
        ) return AppCommand(AppCommand.SWIPE_RIGHT)
        if (Regex("""^(?:swipe|flick)\\s+(?:to\\s+)?(?:the\\s+)?left$""", RegexOption.IGNORE_CASE).matches(text) ||
            lower in setOf("left swipe", "swipe left", "baaye swipe", "बाएं स्वाइप", "बाईं ओर स्वाइप")
        ) return AppCommand(AppCommand.SWIPE_LEFT)
        if (Regex("""^(?:swipe|flick)\\s+(?:to\\s+)?(?:the\\s+)?right$""", RegexOption.IGNORE_CASE).matches(text) ||
            lower in setOf("right swipe", "swipe right", "daye swipe", "दाएं स्वाइप", "दाईं ओर स्वाइप")
        ) return AppCommand(AppCommand.SWIPE_RIGHT)

        // 9. YouTube media intent must be checked BEFORE generic "open app" parsing.
        val youtubePatterns = listOf(
            Regex("""^(?:open|launch|start)\s+youtube\s+(?:and\s+)?(?:play|search|chalao|bajao)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^youtube\s+(?:par|pe)\s+(?:play|search|chalao|bajao)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:youtube|यूट्यूब)\s+(?:par|pe|पर|पे)\s+(.+?)\s+(?:gana|gaana|song|video)?\s*(?:chalao|bajao|play karo|चलाओ|बजाओ)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:play|chalao|bajao)\s+(.+?)\s+(?:on\s+youtube|youtube\s+(?:par|pe))$""", RegexOption.IGNORE_CASE),
            Regex("""^youtube\s+(.+?)\s+(?:play|chalao|bajao)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:यूट्यूब|youtube)\s+(?:पर|पे)\s+(.+?)\s+(?:चलाओ|बजाओ|प्ले करो)$"""),
            Regex("""^(.+?)\s+(?:यूट्यूब\s+(?:पर|पे)|youtube\s+(?:par|pe))\s+(?:चलाओ|बजाओ|play karo)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:का|की|के)?\s*(?:गाना|गाने)\s+(?:चलाओ|बजाओ)$"""),
            Regex("""^(.+?)\s+(?:ka|ki|ke)?\s*(?:gana|gaana|song)\s+(?:chalao|bajao|play karo)$""", RegexOption.IGNORE_CASE),
        )
        val youtubeQuery = youtubePatterns.firstNotNullOfOrNull {
            it.find(text)?.groupValues?.getOrNull(1)?.trim()
        }?.replace(Regex("""\b(?:ye|this|the|gana|gaana|video|ka|ki|ke)\b""", RegexOption.IGNORE_CASE), " ")
            ?.replace(Regex("""(?:यह|ये|इस|गाना|का|की|के)"""), " ")
            ?.replace(Regex("""\s+"""), " ")?.trim()
        youtubeQuery?.takeIf { it.isNotBlank() }
            ?.let { return AppCommand(AppCommand.YOUTUBE_SEARCH_PLAY, mapOf("query" to it)) }

        // App-specific Android App Info: opening is safe; Android still owns permission confirmation.
        val appSettingsPatterns = listOf(
            Regex("""^(?:open|show|kholo)\s+(.+?)\s+(?:app\s+)?settings$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:ki|ka)\s+(?:app\s+)?settings\s+(?:kholo|open\s+karo)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:open|show)\s+settings\s+for\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+की\s+सेटिंग्स\s+खोलो$"""),
        )
        appSettingsPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 80 }
            ?.let { return AppCommand(AppCommand.OPEN_APP_SETTINGS, mapOf("app_name" to it)) }

        // 10. Open App
        Regex("""^(?:open|launch|start)\s+(.+)$""", RegexOption.IGNORE_CASE).find(text)?.let {
            val appName = it.groupValues[1].trim()
            if (appName.isNotEmpty() && !appName.equals("settings", true)) {
                return AppCommand(AppCommand.OPEN_APP, mapOf("app_name" to appName))
            } else if (appName.equals("settings", true)) {
                return AppCommand(AppCommand.OPEN_APP, mapOf("app_name" to "settings"))
            }
        }
        Regex("""^(.+?)\s+(?:kholo|open\s+karo|chalu\s+karo)$""", RegexOption.IGNORE_CASE).find(text)?.let {
            val appName = it.groupValues[1].trim()
            if (appName.isNotEmpty()) {
                return AppCommand(AppCommand.OPEN_APP, mapOf("app_name" to appName))
            }
        }

        // 11. WhatsApp voice calls and messages. Parse this before generic SIM-call rules.
        if (lower.contains("whatsapp") || lower.contains("व्हाट्सऐप")) {
            val whatsappCallPatterns = listOf(
                Regex("""^whatsapp\s+(?:par|pe)\s+(.+?)\s+ko\s+(?:voice\s+)?call\s+(?:karo|lagao|kar\s+do)$""", RegexOption.IGNORE_CASE),
                Regex("""^(.+?)\s+ko\s+whatsapp\s+(?:par\s+)?(?:voice\s+)?call\s+(?:karo|lagao|kar\s+do)$""", RegexOption.IGNORE_CASE),
                Regex("""^(?:call|voice\s+call)\s+(.+?)\s+(?:on|via)\s+whatsapp$""", RegexOption.IGNORE_CASE),
                Regex("""^whatsapp\s+(?:call|voice\s+call)\s+(.+)$""", RegexOption.IGNORE_CASE),
                Regex("""^व्हाट्सऐप\s+पर\s+(.+?)\s+को\s+कॉल\s+करो$"""),
            )
            whatsappCallPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.trim() }
                ?.takeIf { it.isNotBlank() }
                ?.let { return AppCommand(AppCommand.WHATSAPP_CALL, mapOf("target" to it)) }

            if (text.contains("को") && text.contains("मैसेज") && text.contains("भेजो") && text.contains("कि")) {
                val target = text.substringBefore("को").trim()
                val message = text.substringAfter("कि").trim()
                if (target.isNotBlank() && message.isNotBlank()) {
                    return AppCommand(AppCommand.WHATSAPP_MSG, mapOf("target" to target, "message" to message))
                }
            }

            val whatsappMessagePatterns = listOf(
                Regex("""^(.+?)\s+ko\s+(?:whatsapp|व्हाट्सऐप)\s+(?:par|pe|पर)\s+(?:message|msg|मैसेज)\s+(?:bhejo|bhej\s+do|send\s+karo|send\s+kar\s+do)\s+(?:ki\s+)?(.+)$""", RegexOption.IGNORE_CASE),
                Regex("""^(?:whatsapp|व्हाट्सऐप)\s+(?:par|pe|पर)\s+(.+?)\s+ko\s+(?:message|msg|मैसेज)\s+(?:bhejo|bhej\s+do|send\s+karo|send\s+kar\s+do)\s+(?:ki\s+)?(.+)$""", RegexOption.IGNORE_CASE),
                Regex("""^(.+?)\s+को\s+(?:व्हाट्सऐप|whatsapp)\s+पर\s+मैसेज\s+भेजो\s+कि\s+(.+)$"""),
                Regex("""^(?:send\s+)?whatsapp\s+(?:message|msg)\s+to\s+(.+?)\s+(?:saying|that)\s+(.+)$""", RegexOption.IGNORE_CASE),
                Regex("""^whatsapp\s+(?:karo|message|msg)\s+(.+?)\s+ko\s+(.+)$""", RegexOption.IGNORE_CASE),
            )
            whatsappMessagePatterns.firstNotNullOfOrNull { it.find(text) }?.let { match ->
                val target = match.groupValues[1].trim()
                val message = match.groupValues[2].trim()
                if (target.isNotBlank() && message.isNotBlank()) {
                    return AppCommand(AppCommand.WHATSAPP_MSG, mapOf("target" to target, "message" to message))
                }
            }
        }

        // 11. SMS Draft
        Regex("""(?:sms|message|msg)\s+(?:bhejo|send(?:\s+to)?)\s+(.+?)\s+ko(?:\s+(.+))?$""", RegexOption.IGNORE_CASE)
            .find(text)?.let {
                val target = it.groupValues[1].trim()
                val msg = it.groupValues.getOrNull(2)?.trim().orEmpty()
                if (target.isNotEmpty()) return AppCommand(AppCommand.SMS, mapOf("target" to target, "message" to msg))
            }
        Regex("""^(?:send\s+)?sms\s+(?:to\s+)?(.+?)(?:\s+saying\s+(.+))?$""", RegexOption.IGNORE_CASE)
            .find(text)?.let {
                val target = it.groupValues[1].trim()
                val msg = it.groupValues.getOrNull(2)?.trim().orEmpty()
                if (target.isNotEmpty()) return AppCommand(AppCommand.SMS, mapOf("target" to target, "message" to msg))
            }

        // 12. SIM Phone Call: Hindi, Roman Hindi and English variants.
        val simCallPatterns = listOf(
            Regex("""^(.+?)\s+ko\s+(?:call|phone)\s+(?:karo|lagao|kar\s+do)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+ko\s+(?:phone\s+)?(?:lagao|milao)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:ko\s+)?call\s+karo$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+को\s+(?:कॉल|फोन)\s+(?:करो|लगाओ|मिला\s+दो)$"""),
            Regex("""^(?:कॉल|फोन)\s+(.+?)\s+को\s+(?:करो|लगाओ)$"""),
            Regex("""^(?:call|dial)\s+(.+)$""", RegexOption.IGNORE_CASE),
        )
        simCallPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() }
            ?.let { return AppCommand(AppCommand.CALL, mapOf("target" to it)) }

        // 13. Device Status
        if (lower.contains("battery") || lower.contains("ram usage") || lower.contains("device status")) {
            return AppCommand(AppCommand.DEVICE_STATUS)
        }

        return null
    }

    private fun extractTargetAfterKeywords(text: String, keywords: List<String>): String {
        var cleaned = text
        keywords.forEach { kw ->
            cleaned = cleaned.replace(Regex("\\b$kw\\b", RegexOption.IGNORE_CASE), " ")
        }
        return cleaned.trim().replace(Regex("\\s+"), " ")
    }
}
