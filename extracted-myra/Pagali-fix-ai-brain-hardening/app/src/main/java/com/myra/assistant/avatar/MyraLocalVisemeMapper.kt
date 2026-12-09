package com.myra.assistant.avatar

import java.util.Locale

/** Offline Hindi/English grapheme-to-viseme timing estimate; not forced alignment. */
internal object MyraLocalVisemeMapper {
    private data class Segment(val viseme: MyraViseme, val durationMs: Long)

    fun visemeAt(text: String, elapsedMs: Long): MyraViseme {
        if (text.isBlank() || elapsedMs < 0L) return MyraViseme.REST
        var cursor = elapsedMs
        for (segment in segments(text)) {
            if (cursor < segment.durationMs) return segment.viseme
            cursor -= segment.durationMs
        }
        return MyraViseme.REST
    }

    private fun segments(text: String): List<Segment> {
        val result = ArrayList<Segment>(text.length)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val charCount = Character.charCount(cp)
            val ch = String(Character.toChars(cp)).lowercase(Locale.ROOT)
            i += charCount
            if (ch.all { it.isWhitespace() }) { result += Segment(MyraViseme.REST, 38L); continue }
            if (ch.all { !it.isLetterOrDigit() && it !in "ािीुूृेैोौंःँ्" }) { result += Segment(MyraViseme.REST, 65L); continue }
            val next = if (i < text.length) Character.codePointAt(text, i) else -1
            val pair = if (ch.length == 1 && ch[0] in 'a'..'z' && next in 0..127) ch + next.toChar().lowercaseChar() else ""
            val pairShape = when (pair) {
                "th", "sh", "ch" -> MyraViseme.TH
                "ph" -> MyraViseme.FV
                "wh", "qu" -> MyraViseme.WQ
                else -> null
            }
            if (pairShape != null) { i++; result += Segment(pairShape, 82L); continue }
            val shape = when (cp) {
                0x0905, 0x0906, 0x093E -> MyraViseme.AA
                0x0907, 0x0908, 0x093F, 0x0940, 0x090F, 0x0947, 0x0910, 0x0948 -> MyraViseme.EE
                0x0909, 0x090A, 0x0941, 0x0942 -> MyraViseme.OU
                0x0913, 0x094B, 0x0914, 0x094C -> MyraViseme.OH
                0x092A, 0x092C, 0x092E -> MyraViseme.MBP
                0x092B -> MyraViseme.FV
                0x0935, 0x092F -> MyraViseme.WQ
                0x0932, 0x0933, 0x0930 -> MyraViseme.L
                0x0924, 0x0925, 0x0926, 0x0927, 0x091F, 0x0920, 0x0921, 0x0922, 0x0938, 0x0936, 0x0937 -> MyraViseme.TH
                else -> when (ch.firstOrNull()) {
                    'a' -> MyraViseme.AA
                    'e', 'i', 'y' -> MyraViseme.EE
                    'o' -> MyraViseme.OH
                    'u' -> MyraViseme.OU
                    'm', 'b', 'p' -> MyraViseme.MBP
                    'f', 'v' -> MyraViseme.FV
                    'l', 'r' -> MyraViseme.L
                    'w', 'q' -> MyraViseme.WQ
                    else -> MyraViseme.TH
                }
            }
            val vowel = shape == MyraViseme.AA || shape == MyraViseme.EE || shape == MyraViseme.OH || shape == MyraViseme.OU
            result += Segment(shape, if (vowel) 92L else 68L)
        }
        return result
    }
}
