package com.myra.assistant.system

internal object CreativeStudioModePolicy {
    private val supportedModes = setOf("GREETING", "SKETCH", "ENHANCE", "CREATE")

    fun normalize(rawMode: String?): String =
        rawMode.orEmpty().trim().uppercase().takeIf { it in supportedModes } ?: "SKETCH"
}
