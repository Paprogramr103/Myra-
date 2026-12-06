package com.myra.assistant

import com.myra.assistant.service.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun keepsFutureOccurrenceUnchanged() {
        assertEquals(2_000_000L, ReminderScheduler.nextOccurrenceAt(1_000_000L, 2_000_000L, 1))
    }

    @Test
    fun advancesMissedDailyOccurrenceToNextFutureSlot() {
        val day = 24L * 60L * 60L * 1000L
        val now = 100_000_000L
        assertEquals(now + day, ReminderScheduler.nextOccurrenceAt(now, now - day, 1))
    }

    @Test
    fun advancesMissedWeeklyOccurrenceWithoutDriftingFromOriginalSchedule() {
        val week = 7L * 24L * 60L * 60L * 1000L
        val original = 1_000_000L
        val now = original + 3L * week + 10L
        assertEquals(original + 4L * week, ReminderScheduler.nextOccurrenceAt(now, original, 7))
    }

    @Test
    fun rejectsUnsupportedRepeatIntervalsAndInvalidBaseTime() {
        assertNull(ReminderScheduler.nextOccurrenceAt(10_000L, 1L, 2))
        assertNull(ReminderScheduler.nextOccurrenceAt(10_000L, 0L, 1))
    }
}
