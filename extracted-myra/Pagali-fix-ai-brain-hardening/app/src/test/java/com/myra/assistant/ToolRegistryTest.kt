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
    fun `every registered AI tool points to a declared native AppCommand type`() {
        val nativeCommandTypes = AppCommand::class.java.fields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .mapNotNull { runCatching { it.get(null) as? String }.getOrNull() }
            .toSet()
        val invalid = ToolRegistry.definitions
            .filter { it.commandType !in nativeCommandTypes }
            .map { "${it.name} -> ${it.commandType}" }
        assertTrue("Unmapped tool command types: ${invalid.joinToString()}", invalid.isEmpty())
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
    fun `validates and maps media session actions`() {
        assertNotNull(ToolRegistry.validationError("control_media", JSONObject()))
        assertNotNull(ToolRegistry.validationError("control_media", JSONObject().put("action", "shuffle")))
        val play = ToolRegistry.toAppCommand("control_media", JSONObject().put("action", "PLAY"))
        assertEquals(AppCommand.MEDIA_CONTROL, play?.type)
        assertEquals("play", play?.params?.get("action"))
        val next = ToolRegistry.toAppCommand("control_media", JSONObject().put("action", "next"))
        assertEquals("next", next?.params?.get("action"))
    }
    @Test
    fun `requires explicit confirmation for ClamAV Downloads scan`() {
        val unconfirmed = JSONObject().put("confirmed", false)
        assertNotNull(ToolRegistry.validationError("run_termux_clamav_downloads_scan", unconfirmed))
        assertNull(ToolRegistry.toAppCommand("run_termux_clamav_downloads_scan", unconfirmed))

        val confirmed = JSONObject().put("confirmed", true)
        assertNull(ToolRegistry.validationError("run_termux_clamav_downloads_scan", confirmed))
        val command = ToolRegistry.toAppCommand("run_termux_clamav_downloads_scan", confirmed)
        assertEquals(AppCommand.RUN_TERMUX_CLAMAV_DOWNLOADS_SCAN, command?.type)
        assertEquals("true", command?.params?.get("confirmed"))
    }

    @Test
    fun `requires exact confirmation for bounded Termux top port scan`() {
        val missing = JSONObject().put("cidr", "192.168.43.0/24")
        assertNotNull(ToolRegistry.validationError("run_termux_authorized_top_port_scan", missing))
        assertNull(ToolRegistry.toAppCommand("run_termux_authorized_top_port_scan", missing))

        val unconfirmed = JSONObject().put("cidr", "192.168.43.0/24").put("confirmed", false)
        assertNotNull(ToolRegistry.validationError("run_termux_authorized_top_port_scan", unconfirmed))

        val confirmed = JSONObject().put("cidr", "192.168.43.0/24").put("confirmed", true)
        assertNull(ToolRegistry.validationError("run_termux_authorized_top_port_scan", confirmed))
        val command = ToolRegistry.toAppCommand("run_termux_authorized_top_port_scan", confirmed)
        assertEquals(AppCommand.RUN_TERMUX_AUTHORIZED_PORT_SCAN, command?.type)
        assertEquals("192.168.43.0/24", command?.params?.get("cidr"))
        assertEquals("true", command?.params?.get("confirmed"))
    }

    @Test
    fun `maps fixed Termux tool version diagnostics and rejects arbitrary profiles`() {
        val valid = JSONObject().put("profile", "sqlmap-version")
        assertNull(ToolRegistry.validationError("run_termux_tool_version_check", valid))
        val command = ToolRegistry.toAppCommand("run_termux_tool_version_check", valid)
        assertEquals(AppCommand.RUN_TERMUX_TOOL_VERSION_CHECK, command?.type)
        assertEquals("sqlmap-version", command?.params?.get("profile"))

        val invalid = JSONObject().put("profile", "sqlmap https://example.com")
        assertNotNull(ToolRegistry.validationError("run_termux_tool_version_check", invalid))
        assertNull(ToolRegistry.toAppCommand("run_termux_tool_version_check", invalid))
    }

    @Test
    fun `maps read only local network status without arguments`() {
        assertNull(ToolRegistry.validationError("get_local_network_status", JSONObject()))
        assertEquals(
            AppCommand.GET_LOCAL_NETWORK_STATUS,
            ToolRegistry.toAppCommand("get_local_network_status", JSONObject())?.type,
        )
    }

    @Test
    fun `maps read only security monitor without arguments`() {
        assertNull(ToolRegistry.validationError("run_security_monitor", JSONObject()))
        assertEquals(
            AppCommand.RUN_SECURITY_MONITOR,
            ToolRegistry.toAppCommand("run_security_monitor", JSONObject())?.type,
        )
    }

    @Test
    fun `maps read only voice reliability status without arguments`() {
        assertNull(ToolRegistry.validationError("get_voice_reliability_status", JSONObject()))
        assertEquals(
            AppCommand.GET_VOICE_RELIABILITY_STATUS,
            ToolRegistry.toAppCommand("get_voice_reliability_status", JSONObject())?.type,
        )
    }

    @Test
    fun `requires exact user confirmation and maps authorized network scope validation`() {
        val missing = JSONObject().put("cidr", "192.168.43.0/24")
        assertNotNull(ToolRegistry.validationError("validate_authorized_network_scope", missing))
        assertNull(ToolRegistry.toAppCommand("validate_authorized_network_scope", missing))

        val unconfirmed = JSONObject()
            .put("cidr", "192.168.43.0/24")
            .put("confirmed", false)
        assertNotNull(ToolRegistry.validationError("validate_authorized_network_scope", unconfirmed))
        assertNull(ToolRegistry.toAppCommand("validate_authorized_network_scope", unconfirmed))

        val confirmed = JSONObject()
            .put("cidr", "192.168.43.0/24")
            .put("confirmed", true)
        val confirmedCommand = ToolRegistry.toAppCommand("validate_authorized_network_scope", confirmed)
        assertEquals(AppCommand.VALIDATE_NETWORK_SCOPE, confirmedCommand?.type)
        assertEquals("192.168.43.0/24", confirmedCommand?.params?.get("cidr"))
        assertEquals("true", confirmedCommand?.params?.get("confirmed"))
    }

    @Test
    fun `maps read-only missed call history tool`() {
        assertNull(ToolRegistry.validationError("read_missed_calls", JSONObject()))
        assertEquals(AppCommand.READ_MISSED_CALLS, ToolRegistry.toAppCommand("read_missed_calls", JSONObject())?.type)
    }

    @Test
    fun `maps read-only battery status tool`() {
        assertNull(ToolRegistry.validationError("get_battery", JSONObject()))
        assertEquals(AppCommand.DEVICE_STATUS, ToolRegistry.toAppCommand("get_battery", JSONObject())?.type)
    }

    @Test
    fun `validates and maps read-only contact lookup`() {
        assertNotNull(ToolRegistry.validationError("lookup_contact", JSONObject()))
        assertNotNull(ToolRegistry.validationError("lookup_contact", JSONObject().put("target", "x".repeat(81))))
        assertEquals(AppCommand.LOOKUP_CONTACT, ToolRegistry.toAppCommand("lookup_contact", JSONObject().put("target", "Raj"))?.type)
        assertEquals("Raj", ToolRegistry.toAppCommand("lookup_contact", JSONObject().put("target", "Raj"))?.params?.get("target"))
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
    fun `validates and maps nearby Maps search without claiming results`() {
        assertNotNull(ToolRegistry.validationError("search_nearby", JSONObject()))
        assertNotNull(
            ToolRegistry.validationError(
                "search_nearby",
                JSONObject().put("query", "x".repeat(101)),
            ),
        )
        val command = ToolRegistry.toAppCommand(
            "search_nearby",
            JSONObject().put("query", "ATM"),
        )
        assertEquals(AppCommand.SEARCH_NEARBY, command?.type)
        assertEquals("ATM", command?.params?.get("query"))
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
    fun `opens productivity workspace and carries optional spoken file search query`() {
        assertNull(ToolRegistry.validationError("open_productivity_tools", JSONObject()))
        val plain = ToolRegistry.toAppCommand("open_productivity_tools", JSONObject())
        assertEquals(AppCommand.OPEN_PRODUCTIVITY_TOOLS, plain?.type)
        assertEquals("", plain?.params?.get("query"))

        val search = ToolRegistry.toAppCommand("open_productivity_tools", JSONObject().put("query", "family photos"))
        assertEquals(AppCommand.OPEN_PRODUCTIVITY_TOOLS, search?.type)
        assertEquals("family photos", search?.params?.get("query"))
    }

    @Test
    fun `opens Macro Automation without starting or replaying a macro`() {
        assertNull(ToolRegistry.validationError("open_macro_automation", JSONObject()))
        val command = ToolRegistry.toAppCommand("open_macro_automation", JSONObject())
        assertEquals(AppCommand.OPEN_MACRO_AUTOMATION, command?.type)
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
    fun `maps bounded social feed scrolling and safe post caption staging`() {
        val scroll = JSONObject().put("direction", "down").put("steps", "3")
        assertNull(ToolRegistry.validationError("scroll_visible_social_feed", scroll))
        val scrollCommand = ToolRegistry.toAppCommand("scroll_visible_social_feed", scroll)
        assertEquals(AppCommand.SOCIAL_SCROLL_FEED, scrollCommand?.type)
        assertEquals("down", scrollCommand?.params?.get("direction"))
        assertEquals("3", scrollCommand?.params?.get("steps"))

        assertNotNull(ToolRegistry.validationError("scroll_visible_social_feed", JSONObject().put("direction", "sideways")))
        assertNotNull(ToolRegistry.validationError("scroll_visible_social_feed", JSONObject().put("direction", "down").put("steps", "20")))

        val caption = "A family celebration"
        val post = JSONObject().put("caption", caption)
        assertNull(ToolRegistry.validationError("prepare_social_post", post))
        val postCommand = ToolRegistry.toAppCommand("prepare_social_post", post)
        assertEquals(AppCommand.SOCIAL_PREPARE_POST, postCommand?.type)
        assertEquals(caption, postCommand?.params?.get("caption"))
        assertNotNull(ToolRegistry.validationError("prepare_social_post", JSONObject().put("caption", " ")))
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
    fun `composes email drafts without sending`() {
        assertNotNull(ToolRegistry.validationError("compose_email", JSONObject().put("body", "")))
        assertNotNull(ToolRegistry.validationError("compose_email", JSONObject().put("recipient", "not-an-email").put("body", "Hello")))
        assertNotNull(ToolRegistry.validationError("compose_email", JSONObject().put("recipient", "person@example.com").put("subject", "x".repeat(181)).put("body", "Hello")))

        val draft = ToolRegistry.toAppCommand(
            "compose_email",
            JSONObject().put("recipient", "person@example.com").put("subject", "Meeting").put("body", "I will join at 5."),
        )
        assertEquals(AppCommand.EMAIL_DRAFT, draft?.type)
        assertEquals("person@example.com", draft?.params?.get("recipient"))
        assertEquals("Meeting", draft?.params?.get("subject"))
        assertEquals("I will join at 5.", draft?.params?.get("body"))

        assertNull(ToolRegistry.validationError("open_email_inbox", JSONObject()))
        assertEquals(AppCommand.OPEN_EMAIL_INBOX, ToolRegistry.toAppCommand("open_email_inbox", JSONObject())?.type)
    }

    @Test
    fun `maps daily and weekly recurring reminders`() {
        assertNotNull(ToolRegistry.validationError(
            "set_recurring_reminder",
            JSONObject().put("title", "Take medicine").put("delay_minutes", "30").put("repeat", "monthly"),
        ))
        assertNotNull(ToolRegistry.validationError(
            "set_recurring_reminder",
            JSONObject().put("title", "").put("delay_minutes", "30").put("repeat", "daily"),
        ))
        val daily = ToolRegistry.toAppCommand(
            "set_recurring_reminder",
            JSONObject().put("title", "Read book").put("delay_minutes", "15").put("repeat", "DAILY"),
        )
        assertEquals(AppCommand.SET_RECURRING_REMINDER, daily?.type)
        assertEquals("daily", daily?.params?.get("repeat"))
        val weekly = ToolRegistry.toAppCommand(
            "set_recurring_reminder",
            JSONObject().put("title", "Call family").put("delay_minutes", "60").put("repeat", "weekly"),
        )
        assertEquals("weekly", weekly?.params?.get("repeat"))
    }

    @Test
    fun `validates and maps calendar event drafts`() {
        val missingOffset = JSONObject()
            .put("title", "Doctor appointment")
            .put("start_time", "2027-01-05T14:00:00")
            .put("end_time", "2027-01-05T15:00:00+05:30")
        assertNotNull(ToolRegistry.validationError("create_calendar_event", missingOffset))

        val reversed = JSONObject()
            .put("title", "Meeting")
            .put("start_time", "2027-01-05T15:00:00+05:30")
            .put("end_time", "2027-01-05T14:00:00+05:30")
        assertNotNull(ToolRegistry.validationError("create_calendar_event", reversed))

        val valid = JSONObject()
            .put("title", "Doctor appointment")
            .put("start_time", "2027-01-05T14:00:00+05:30")
            .put("end_time", "2027-01-05T15:00:00+05:30")
            .put("location", "Clinic")
        assertNull(ToolRegistry.validationError("create_calendar_event", valid))
        val command = ToolRegistry.toAppCommand("create_calendar_event", valid)
        assertEquals(AppCommand.CREATE_CALENDAR_EVENT, command?.type)
        assertEquals("Doctor appointment", command?.params?.get("title"))
        assertEquals("Clinic", command?.params?.get("location"))
    }


    @Test
    fun mapsNotificationReplyToConfirmationGatedCommand() {
        val args = JSONObject().put("target", "Amit").put("message", "I will call you back")
        assertNull(ToolRegistry.validationError("reply_to_notification", args))
        val command = ToolRegistry.toAppCommand("reply_to_notification", args)
        assertEquals(AppCommand.NOTIFICATION_REPLY, command?.type)
        assertEquals("Amit", command?.params?.get("target"))
        assertEquals("I will call you back", command?.params?.get("message"))
    }


    @Test
    fun mapsBrowserControlActionsWithoutExpandingPermissions() {
        val args = JSONObject().put("action", "open_url").put("url", "https://example.com")
        assertNull(ToolRegistry.validationError("browser_control", args))
        val command = ToolRegistry.toAppCommand("browser_control", args)
        assertEquals(AppCommand.BROWSER_CONTROL, command?.type)
        assertEquals("open_url", command?.params?.get("action"))
        assertEquals("https://example.com", command?.params?.get("url"))
    }


    @Test
    fun `routes app settings target through tool schema validation and command mapping`() {
        val args = JSONObject().put("action", "open_settings").put("target_app", "Instagram")
        assertNull(ToolRegistry.validationError("automate_app_screen", args))
        val command = ToolRegistry.toAppCommand("automate_app_screen", args)
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, command?.type)
        assertEquals("open_settings", command?.params?.get("action"))
        assertEquals("Instagram", command?.params?.get("target_app"))
    }

    @Test
    fun `requires target app for open settings and bounds app name`() {
        assertNotNull(ToolRegistry.validationError("automate_app_screen", JSONObject().put("action", "open_settings")))
        assertNotNull(ToolRegistry.validationError("automate_app_screen", JSONObject().put("action", "open_settings").put("target_app", "x".repeat(81))))
    }

    @Test
    fun mapsTermuxHostDiscoveryOnlyWithExplicitlyConfirmedScope() {
        val args = JSONObject()
            .put("cidr", "192.168.43.0/24")
            .put("confirmed", true)
        assertNull(ToolRegistry.validationError("run_termux_authorized_host_discovery", args))
        val command = ToolRegistry.toAppCommand("run_termux_authorized_host_discovery", args)
        assertEquals(AppCommand.RUN_TERMUX_ALLOWLISTED_TASK, command?.type)
        assertEquals("192.168.43.0/24", command?.params?.get("cidr"))
        assertEquals("true", command?.params?.get("confirmed"))
    }

    @Test
    fun rejectsTermuxHostDiscoveryWithoutExactScopeConfirmation() {
        val args = JSONObject()
            .put("cidr", "192.168.43.0/24")
            .put("confirmed", false)
        assertNotNull(ToolRegistry.validationError("run_termux_authorized_host_discovery", args))
    }

    @Test
    fun mapsSecurityFindingHistoryReadTool() {
        assertNull(ToolRegistry.validationError("get_security_finding_history", JSONObject()))
        val command = ToolRegistry.toAppCommand("get_security_finding_history", JSONObject())
        assertEquals(AppCommand.GET_SECURITY_FINDING_HISTORY, command?.type)
    }

}
