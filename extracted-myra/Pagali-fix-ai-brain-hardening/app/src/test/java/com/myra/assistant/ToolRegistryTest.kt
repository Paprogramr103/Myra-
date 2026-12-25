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
    fun `maps explicit incoming call answer and reject actions without extra arguments`() {
        assertNull(ToolRegistry.validationError("answer_incoming_call", JSONObject()))
        assertNull(ToolRegistry.validationError("reject_incoming_call", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "answer_incoming_call",
                JSONObject().put("phone_number", "1234567890"),
            ),
        )
        assertEquals(AppCommand.ANSWER_CALL, ToolRegistry.toAppCommand("answer_incoming_call", JSONObject())?.type)
        assertEquals(AppCommand.REJECT_INCOMING_CALL, ToolRegistry.toAppCommand("reject_incoming_call", JSONObject())?.type)
    }

    @Test
    fun `validates and maps Spotify media controls`() {
        assertNotNull(ToolRegistry.validationError("control_spotify", JSONObject()))
        assertNotNull(ToolRegistry.validationError("control_spotify", JSONObject().put("action", "shuffle")))

        listOf("play_pause", "next", "previous").forEach { action ->
            val args = JSONObject().put("action", action)
            assertNull(ToolRegistry.validationError("control_spotify", args))
            val command = ToolRegistry.toAppCommand("control_spotify", args)
            assertEquals(AppCommand.SPOTIFY_CONTROL, command?.type)
            assertEquals(action, command?.params?.get("action"))
        }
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
    fun `validates and maps daily and weekly recurring reminders`() {
        assertNotNull(ToolRegistry.validationError("set_recurring_reminder", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "set_recurring_reminder",
                JSONObject().put("title", "Medicine").put("repeat_days", "0"),
            ),
        )
        assertNotNull(
            ToolRegistry.validationError(
                "set_recurring_reminder",
                JSONObject().put("title", "Medicine").put("repeat_days", "366"),
            ),
        )
        val daily = ToolRegistry.toAppCommand(
            "set_recurring_reminder",
            JSONObject().put("title", "Medicine").put("repeat_days", "1"),
        )
        assertEquals(AppCommand.SET_RECURRING_REMINDER, daily?.type)
        assertEquals("1", daily?.params?.get("repeat_days"))

        val weekly = ToolRegistry.toAppCommand(
            "set_recurring_reminder",
            JSONObject().put("title", "Weekly review").put("repeat_days", "7"),
        )
        assertEquals(AppCommand.SET_RECURRING_REMINDER, weekly?.type)
        assertEquals("7", weekly?.params?.get("repeat_days"))
    }

    @Test
    fun `lists reminders without arguments and validates exact cancellation id`() {
        assertNull(ToolRegistry.validationError("list_reminders", JSONObject()))
        assertEquals(AppCommand.LIST_REMINDERS, ToolRegistry.toAppCommand("list_reminders", JSONObject())?.type)

        assertNotNull(ToolRegistry.validationError("cancel_reminder", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "cancel_reminder",
                JSONObject().put("reminder_id", "0"),
            ),
        )
        val cancel = ToolRegistry.toAppCommand(
            "cancel_reminder",
            JSONObject().put("reminder_id", "1234"),
        )
        assertEquals(AppCommand.CANCEL_REMINDER, cancel?.type)
        assertEquals("1234", cancel?.params?.get("reminder_id"))
    }

    @Test
    fun `validates and maps alarm timer and clipboard tools safely`() {
        assertNotNull(ToolRegistry.validationError("set_alarm", JSONObject().put("hour", "24").put("minute", "0")))
        assertNotNull(ToolRegistry.validationError("set_alarm", JSONObject().put("hour", "7").put("minute", "60")))
        val alarm = ToolRegistry.toAppCommand("set_alarm", JSONObject().put("hour", "7").put("minute", "5").put("label", "Wake up"))
        assertEquals(AppCommand.SET_ALARM, alarm?.type)
        assertEquals("7", alarm?.params?.get("hour"))
        assertEquals("5", alarm?.params?.get("minute"))

        assertNotNull(ToolRegistry.validationError("set_timer", JSONObject().put("duration_seconds", "0")))
        assertNotNull(ToolRegistry.validationError("set_timer", JSONObject().put("duration_seconds", "86401")))
        val timer = ToolRegistry.toAppCommand("set_timer", JSONObject().put("duration_seconds", "600"))
        assertEquals(AppCommand.SET_TIMER, timer?.type)
        assertEquals("600", timer?.params?.get("duration_seconds"))

        assertNotNull(ToolRegistry.validationError("copy_to_clipboard", JSONObject()))
        val copy = ToolRegistry.toAppCommand("copy_to_clipboard", JSONObject().put("text", "Meeting at 5"))
        assertEquals(AppCommand.COPY_TO_CLIPBOARD, copy?.type)
        assertEquals("Meeting at 5", copy?.params?.get("text"))
    }

    @Test
    fun `opens productivity workspace without arguments`() {
        assertNull(ToolRegistry.validationError("open_productivity_tools", JSONObject()))
        val command = ToolRegistry.toAppCommand("open_productivity_tools", JSONObject())
        assertEquals(AppCommand.OPEN_PRODUCTIVITY_TOOLS, command?.type)
        assertTrue(command?.params?.isEmpty() == true)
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
    fun `validates and maps explicit WhatsApp chat actions`() {
        val open = ToolRegistry.toAppCommand(
            "manage_whatsapp_chat",
            JSONObject().put("target", "Papa").put("action", "open"),
        )
        assertEquals(AppCommand.WHATSAPP_CHAT_ACTION, open?.type)
        assertEquals("open", open?.params?.get("action"))

        val read = ToolRegistry.toAppCommand(
            "manage_whatsapp_chat",
            JSONObject().put("target", "Papa").put("action", "read"),
        )
        assertEquals("read", read?.params?.get("action"))

        assertNotNull(
            ToolRegistry.validationError(
                "manage_whatsapp_chat",
                JSONObject().put("target", "Papa").put("action", "delete"),
            ),
        )
    }

    @Test
    fun `maps WhatsApp chat read limit and rejects unsafe limits`() {
        val command = ToolRegistry.toAppCommand(
            "manage_whatsapp_chat",
            JSONObject().put("target", "Papa").put("action", "read").put("limit", "3"),
        )
        assertEquals(AppCommand.WHATSAPP_CHAT_ACTION, command?.type)
        assertEquals("3", command?.params?.get("limit"))
        assertNotNull(
            ToolRegistry.validationError(
                "manage_whatsapp_chat",
                JSONObject().put("target", "Papa").put("action", "read").put("limit", "100"),
            ),
        )
    }

    @Test
    fun `maps read-only WhatsApp notification preview request`() {
        assertNull(ToolRegistry.validationError("read_whatsapp_unread", JSONObject()))
        val command = ToolRegistry.toAppCommand("read_whatsapp_unread", JSONObject())
        assertEquals(AppCommand.WHATSAPP_UNREAD, command?.type)
    }

    @Test
    fun `business analysis tool validates all user supplied inputs and maps to native command`() {
        val missing = JSONObject()
        assertNotNull(ToolRegistry.validationError("analyze_business_numbers", missing))

        val invalid = JSONObject()
            .put("starting_budget_inr", "50000")
            .put("monthly_fixed_costs_inr", "10000")
            .put("unit_purchase_cost_inr", "50")
            .put("unit_selling_price_inr", "40")
            .put("expected_monthly_units", "500")
        assertNotNull(ToolRegistry.validationError("analyze_business_numbers", invalid))

        val valid = JSONObject()
            .put("starting_budget_inr", "50000")
            .put("monthly_fixed_costs_inr", "10000")
            .put("unit_purchase_cost_inr", "50")
            .put("unit_selling_price_inr", "80")
            .put("expected_monthly_units", "500")
        assertNull(ToolRegistry.validationError("analyze_business_numbers", valid))
        val command = ToolRegistry.toAppCommand("analyze_business_numbers", valid)
        assertEquals(AppCommand.BUSINESS_PLAN_ANALYSIS, command?.type)
        assertEquals("50000", command?.params?.get("starting_budget_inr"))
        assertEquals("500", command?.params?.get("expected_monthly_units"))
    }


    @Test
    fun `permission audit tool maps to read only command without arguments`() {
        assertNull(ToolRegistry.validationError("check_myra_permissions", JSONObject()))
        val command = ToolRegistry.toAppCommand("check_myra_permissions", JSONObject())
        assertEquals(AppCommand.CHECK_MYRA_PERMISSIONS, command?.type)
        assertTrue(command?.params?.isEmpty() == true)
    }
    @Test
    fun `requires a complete image brief and routes spoken image requests to Creative Studio`() {
        val missingPrompt = JSONObject().put("mode", "CREATE")
        assertNotNull(ToolRegistry.validationError("open_creative_studio", missingPrompt))

        val image = ToolRegistry.toAppCommand(
            "open_creative_studio",
            JSONObject().put("mode", "CREATE").put("prompt", "A peaceful mountain sunrise"),
        )
        assertEquals(AppCommand.CREATIVE_STUDIO, image?.type)
        assertEquals("CREATE", image?.params?.get("mode"))
        assertEquals("A peaceful mountain sunrise", image?.params?.get("prompt"))

        val greeting = ToolRegistry.toAppCommand(
            "open_creative_studio",
            JSONObject().put("mode", "GREETING").put("prompt", "जन्मदिन मुबारक हो"),
        )
        assertEquals("GREETING", greeting?.params?.get("mode"))
        val defaultImage = ToolRegistry.toAppCommand(
            "open_creative_studio",
            JSONObject().put("prompt", "Make a beautiful picture"),
        )
        assertEquals(AppCommand.CREATIVE_STUDIO, defaultImage?.type)
        assertEquals("CREATE", defaultImage?.params?.get("mode"))
        assertNull(ToolRegistry.validationError(
            "open_creative_studio",
            JSONObject().put("prompt", "Make a beautiful picture"),
        ))
    }


    @Test
    fun `maps generic app automation actions and rejects incomplete requests`() {
        assertNotNull(
            ToolRegistry.validationError(
                "automate_app_screen",
                JSONObject().put("action", "click"),
            ),
        )

        val inspect = ToolRegistry.toAppCommand(
            "automate_app_screen",
            JSONObject().put("action", "inspect"),
        )
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, inspect?.type)
        assertEquals("inspect", inspect?.params?.get("action"))

        val type = ToolRegistry.toAppCommand(
            "automate_app_screen",
            JSONObject().put("action", "type").put("text", "Arijit Singh"),
        )
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, type?.type)
        assertEquals("Arijit Singh", type?.params?.get("text"))

        val scroll = ToolRegistry.toAppCommand(
            "automate_app_screen",
            JSONObject().put("action", "scroll").put("direction", "down"),
        )
        assertEquals("down", scroll?.params?.get("direction"))

        val toggle = ToolRegistry.toAppCommand(
            "automate_app_screen",
            JSONObject().put("action", "toggle").put("label", "Notifications").put("enabled", true),
        )
        assertEquals("true", toggle?.params?.get("enabled"))
    }

    @Test
    fun `validates and maps Spotify media controls explicitly`() {
        assertNotNull(ToolRegistry.validationError("control_spotify", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "control_spotify",
                JSONObject().put("action", "delete"),
            ),
        )
        for (action in listOf("play_pause", "next", "previous")) {
            val args = JSONObject().put("action", action)
            assertNull(ToolRegistry.validationError("control_spotify", args))
            val command = ToolRegistry.toAppCommand("control_spotify", args)
            assertEquals(AppCommand.SPOTIFY_CONTROL, command?.type)
            assertEquals(action, command?.params?.get("action"))
        }
    }

}
