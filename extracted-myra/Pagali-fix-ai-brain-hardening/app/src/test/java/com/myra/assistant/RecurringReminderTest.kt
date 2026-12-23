package com.myra.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.myra.assistant.service.ReminderScheduler
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecurringReminderTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("myra_local_reminders", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `daily recurring reminder is stored with repeat interval`() {
        assertTrue(ReminderScheduler.scheduleRecurring(context, "Daily medicine", 1))
        val items = storedItems()
        assertEquals(1, items.length())
        assertEquals(1, items.getJSONObject(0).getInt("repeatDays"))
        assertTrue(items.getJSONObject(0).getLong("at") > System.currentTimeMillis())
    }

    @Test
    fun `weekly recurring reminder is stored with seven day interval`() {
        assertTrue(ReminderScheduler.scheduleRecurring(context, "Weekly review", 7))
        assertEquals(7, storedItems().getJSONObject(0).getInt("repeatDays"))
    }

    @Test
    fun `invalid recurring interval and blank title are rejected`() {
        assertFalse(ReminderScheduler.scheduleRecurring(context, "Invalid", 0))
        assertFalse(ReminderScheduler.scheduleRecurring(context, "Invalid", 366))
        assertFalse(ReminderScheduler.scheduleRecurring(context, "   ", 1))
        assertEquals(0, storedItems().length())
    }

    @Test
    fun `saved reminder can be listed and cancelled`() {
        assertTrue(ReminderScheduler.scheduleRecurring(context, "Daily medicine", 1))
        val saved = ReminderScheduler.list(context).single()
        assertEquals("Daily medicine", saved.title)
        assertEquals(1, saved.repeatDays)

        assertTrue(ReminderScheduler.cancel(context, saved.id))
        assertTrue(ReminderScheduler.list(context).isEmpty())
        assertFalse(ReminderScheduler.cancel(context, saved.id))
    }

    @Test
    fun `overdue recurring reminder is advanced during restore`() {
        val overdueAt = System.currentTimeMillis() - 3L * 86_400_000L
        val item = JSONObject()
            .put("id", 4242)
            .put("title", "Weekly review")
            .put("at", overdueAt)
            .put("repeatDays", 7)
        context.getSharedPreferences("myra_local_reminders", Context.MODE_PRIVATE)
            .edit().putString("items", JSONArray().put(item).toString()).commit()

        ReminderScheduler.restore(context)

        val restored = storedItems().getJSONObject(0)
        assertEquals(4242, restored.getInt("id"))
        assertTrue(restored.getLong("at") > System.currentTimeMillis())
        assertEquals(7, restored.getInt("repeatDays"))
    }

    private fun storedItems(): JSONArray {
        val raw = context.getSharedPreferences("myra_local_reminders", Context.MODE_PRIVATE)
            .getString("items", "[]")
        return JSONArray(raw)
    }
}
