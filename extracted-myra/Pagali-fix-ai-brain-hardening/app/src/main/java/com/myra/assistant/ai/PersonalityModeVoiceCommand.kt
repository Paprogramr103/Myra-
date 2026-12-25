package com.myra.assistant.ai

import com.myra.assistant.model.PersonalityMode

/** Recognizes explicit Hindi/Hinglish/English requests to change the active style of one Main Brain. */
object PersonalityModeVoiceCommand {
    fun parse(raw: String): PersonalityMode? {
        val text = raw.lowercase().replace('ё', 'е')
            .replace(Regex("""[,.!?;:]+"""), " ")
            .replace(Regex("""\s+"""), " ").trim()
        val activation = Regex(
            """(?i)(?:\b(?:on|activate|enable|switch|turn|set|start)\b|\b(?:chalu|karo|kar do|karna|lagao)\b|चालू|करो|कर दीजिए|एक्टिव|सक्रिय)""",
        )
        if (!activation.containsMatchIn(text)) return null
        val aliases = listOf(
            PersonalityMode.FRIENDLY to listOf("friendly", "friend mode", "फ्रेंडली", "दोस्ताना"),
            PersonalityMode.CARING to listOf("caring", "care mode", "caring mode", "केयरिंग", "देखभाल"),
            PersonalityMode.PROFESSIONAL to listOf("professional", "professional mode", "प्रोफेशनल", "व्यावसायिक"),
            PersonalityMode.ENERGETIC to listOf("energetic", "energy mode", "energetic mode", "एनर्जेटिक", "जोशीला"),
            PersonalityMode.CALM to listOf("calm", "calm mode", "शांत", "कैल्म"),
            PersonalityMode.PLAYFUL to listOf("playful", "play mode", "playful mode", "प्लेफुल", "मजाकिया"),
            PersonalityMode.STUDY to listOf("study", "study mode", "स्टडी", "पढ़ाई"),
            PersonalityMode.FOCUS to listOf("focus", "focus mode", "फोकस", "ध्यान"),
        )
        return aliases.firstOrNull { (_, words) ->
            words.any { alias ->
                Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(alias) + "(?![\\p{L}\\p{N}])").containsMatchIn(text)
            }
        }?.first
    }
}
