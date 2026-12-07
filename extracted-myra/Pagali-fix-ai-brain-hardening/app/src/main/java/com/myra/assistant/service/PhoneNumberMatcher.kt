package com.myra.assistant.service

/**
 * Conservative contact-name lookup for incoming caller IDs.
 * Compare full national significant numbers (last 10 digits when available),
 * never a short suffix that could belong to multiple people.
 */
internal object PhoneNumberMatcher {
    private fun comparableNumber(raw: String): String {
        val digits = raw.filter(Char::isDigit)
        return if (digits.length >= 10) digits.takeLast(10) else digits
    }

    fun matchUniqueContactName(
        incomingNumber: String?,
        contacts: Iterable<Pair<String, String>>,
    ): String? {
        val incoming = comparableNumber(incomingNumber.orEmpty())
        if (incoming.length < 7) return null

        val names = contacts.asSequence()
            .filter { (name, number) ->
                name.isNotBlank() && comparableNumber(number).length >= 7 &&
                    comparableNumber(number) == incoming
            }
            .map { it.first.trim() }
            .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            .toList()

        return names.singleOrNull()
    }
}
