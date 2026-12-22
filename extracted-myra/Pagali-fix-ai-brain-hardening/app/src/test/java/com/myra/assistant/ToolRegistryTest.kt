package com.myra.assistant

import com.myra.assistant.ai.ToolRegistry
import com.myra.assistant.model.AppCommand
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolRegistryTest {

    @Test
    fun `all Gemini declarations have unique names and internally consistent schemas`() {
        val declarations = ToolRegistry.geminiToolDeclarationsJson()
        assertEquals(ToolRegistry.definitions.size, declarations.length())

        val names = mutableSetOf<String>()
        for (index in 0 until declarations.length()) {
            val declaration = declarations.getJSONObject(index)
            val name = declaration.getString("name")
            assertTrue("Duplicate declaration name: $name", names.add(name))

            if (declaration.has("parameters")) {
                val schema = declaration.getJSONObject("parameters")
                assertEquals("OBJECT", schema.getString("type"))
                val properties = schema.getJSONObject("properties")
                val required = schema.optJSONArray("required")
                if (required != null) {
                    for (i in 0 until required.length()) {
                        assertTrue("Required parameter must exist in properties", properties.has(required.getString(i)))
                    }
                }
                val keys = properties.keys()
                while (keys.hasNext()) {
                    val property = properties.getJSONObject(keys.next())
                    assertTrue(property.getString("type") in setOf("STRING", "BOOLEAN"))
                    assertFalse(property.optString("description").isBlank())
                }
            }
        }
        assertEquals(ToolRegistry.definitions.size, names.size)
    }

    @Test
    fun `rejects missing and malformed arguments before command mapping`() {
        assertNotNull(ToolRegistry.validationError("search_play_youtube", JSONObject()))
        assertNull(ToolRegistry.toAppCommand("search_play_youtube", JSONObject()))

        val badDirection = JSONObject().put("direction", "sideways")
        assertNotNull(ToolRegistry.validationError("adjust_volume", badDirection))
        assertNull(ToolRegistry.toAppCommand("adjust_volume", badDirection))

        val badType = JSONObject().put("type", "mobile_data")
        assertNotNull(ToolRegistry.validationError("open_connectivity_settings", badType))

        val extra = JSONObject().put("app_name", "Settings").put("execute_shell", "rm -rf")
        assertNotNull(ToolRegistry.validationError("open_app", extra))
    }

    @Test
    fun `validates reminder delay and maps reminder command`() {
        assertNotNull(ToolRegistry.validationError("set_reminder", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "set_reminder",
                JSONObject().put("title", "Call Papa").put("delay_minutes", "0"),
            ),
        )
        assertNotNull(
            ToolRegistry.validationError(
                "set_reminder",
                JSONObject().put("title", "Call Papa").put("delay_minutes", "10081"),
            ),
        )
        val reminder = ToolRegistry.toAppCommand(
            "set_reminder",
            JSONObject().put("title", "Call Papa").put("delay_minutes", "30"),
        )
        assertEquals(AppCommand.SET_REMINDER, reminder?.type)
        assertEquals("Call Papa", reminder?.params?.get("title"))
        assertEquals("30", reminder?.params?.get("delay_minutes"))
    }

    @Test
    fun `validates and maps explicit dual SIM call selection`() {
        assertNotNull(
            ToolRegistry.validationError(
                "make_call",
                JSONObject().put("target", "Papa").put("sim_slot", "3"),
            ),
        )
        val simOne = ToolRegistry.toAppCommand(
            "make_call",
            JSONObject().put("target", "Papa").put("sim_slot", "1"),
        )
        assertEquals(AppCommand.CALL, simOne?.type)
        assertEquals("1", simOne?.params?.get("sim_slot"))

        val simTwo = ToolRegistry.toAppCommand(
            "make_call",
            JSONObject().put("target", "Papa").put("sim_slot", "2"),
        )
        assertEquals("2", simTwo?.params?.get("sim_slot"))

        val defaultSim = ToolRegistry.toAppCommand(
            "make_call",
            JSONObject().put("target", "Papa"),
        )
        assertEquals(null, defaultSim?.params?.get("sim_slot"))
    }

    @Test
    fun `exposes SOS alert as a no-argument explicit action`() {
        assertNull(ToolRegistry.validationError("send_sos_alert", JSONObject()))
        val command = ToolRegistry.toAppCommand("send_sos_alert", JSONObject())
        assertEquals(AppCommand.SEND_SOS_ALERT, command?.type)
    }

    @Test
    fun `maps valid arguments and requires exact WhatsApp message content`() {
        val youtube = ToolRegistry.toAppCommand(
            "search_play_youtube",
            JSONObject().put("query", "Arijit Singh"),
        )
        assertEquals(AppCommand.YOUTUBE_SEARCH_PLAY, youtube?.type)
        assertEquals("Arijit Singh", youtube?.params?.get("query"))

        assertNotNull(ToolRegistry.validationError("send_whatsapp_message", JSONObject().put("target", "Papa")))
        val whatsapp = ToolRegistry.toAppCommand(
            "send_whatsapp_message",
            JSONObject().put("target", "Papa").put("message", "I will be late"),
        )
        assertEquals(AppCommand.WHATSAPP_MSG, whatsapp?.type)
        assertEquals("I will be late", whatsapp?.params?.get("message"))
    }
    @Test
    fun `registers explicit visible screen analysis without arbitrary parameters`() {
        assertNull(ToolRegistry.validationError("analyze_visible_screen", JSONObject()))
        assertNull(ToolRegistry.toAppCommand("analyze_visible_screen", JSONObject()))
        assertTrue(
            ToolRegistry.geminiToolDeclarationsJson().toString().contains("analyze_visible_screen"),
        )
    }

    @Test
    fun `registers Spotify play pause next media control`() {
        for (action in listOf("play", "pause", "next")) {
            val args = JSONObject().put("action", action)
            assertNull(ToolRegistry.validationError("control_spotify", args))
            val command = ToolRegistry.toAppCommand("control_spotify", args)
            assertEquals(AppCommand.SPOTIFY_MEDIA_CONTROL, command?.type)
            assertEquals(action, command?.params?.get("action"))
        }
        assertTrue(
            ToolRegistry.definitions.first { it.name == "control_spotify" }
                .description.contains("Notification Access"),
        )
    }

    @Test
    fun `registers explicit screenshot capture and maps it to native command`() {
        assertNull(ToolRegistry.validationError("capture_screenshot", JSONObject()))
        val command = ToolRegistry.toAppCommand("capture_screenshot", JSONObject())
        assertEquals(AppCommand.CAPTURE_SCREENSHOT, command?.type)
        assertTrue(
            ToolRegistry.definitions.first { it.name == "capture_screenshot" }
                .description.contains("explicitly asks"),
        )
    }

    @Test
    fun `registers user-approved file and folder pickers`() {
        assertNull(ToolRegistry.validationError("find_and_open_file", JSONObject()))
        val fileCommand = ToolRegistry.toAppCommand("find_and_open_file", JSONObject())
        assertEquals(AppCommand.FIND_AND_OPEN_FILE, fileCommand?.type)

        assertNull(ToolRegistry.validationError("pick_folder", JSONObject()))
        val folderCommand = ToolRegistry.toAppCommand("pick_folder", JSONObject())
        assertEquals(AppCommand.PICK_FOLDER, folderCommand?.type)
    }

    @Test
    fun `registers OCR and image to PDF document tools`() {
        assertNull(ToolRegistry.validationError("open_document_tools", JSONObject()))
        val command = ToolRegistry.toAppCommand("open_document_tools", JSONObject())
        assertEquals(AppCommand.OPEN_DOCUMENT_TOOLS, command?.type)
        assertTrue(
            ToolRegistry.definitions.first { it.name == "open_document_tools" }
                .description.contains("ML Kit text recognition"),
        )
    }

    @Test
    fun `registers visible screen reading as an explicit permission based tool`() {
        assertNull(ToolRegistry.validationError("read_visible_screen", JSONObject()))
        val command = ToolRegistry.toAppCommand("read_visible_screen", JSONObject())
        assertEquals(AppCommand.READ_VISIBLE_SCREEN, command?.type)
        assertTrue(
            ToolRegistry.definitions.first { it.name == "read_visible_screen" }
                .description.contains("explicitly asks"),
        )
    }

}
