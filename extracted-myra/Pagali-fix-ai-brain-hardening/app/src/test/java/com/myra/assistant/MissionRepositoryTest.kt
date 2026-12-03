package com.myra.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.myra.assistant.data.db.MyraDatabase
import com.myra.assistant.data.repository.MyraRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MissionRepositoryTest {

    @Test
    fun concurrentEquivalentCreateRequestsPersistOnlyOneActiveMission() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, MyraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MyraRepository(database)
            val results = (1..20).map { index ->
                async(Dispatchers.IO) {
                    repository.createMission(
                        title = if (index % 2 == 0) "Daily Reminder" else "daily reminder",
                        goal = "Send the same reminder",
                    )
                }
            }.awaitAll()

            val persisted = repository.missions.first()
            assertEquals("Only one active equivalent mission should be persisted", 1, persisted.size)
            assertTrue("All concurrent callers should receive the same mission ID", results.map { it.missionId }.distinct().size == 1)
            assertEquals("READY", persisted.single().status)
        } finally {
            database.close()
        }
    }
    @Test
    fun missionLifecycleRejectsIllegalTransitionsAndAllowsCompletedGoalToBeCreatedAgain() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, MyraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MyraRepository(database)
            val first = repository.createMission("Prepare report", "Finish the weekly report")

            assertEquals(false, repository.transitionMission(first.missionId, "COMPLETED"))
            assertEquals(true, repository.transitionMission(first.missionId, "RUNNING"))
            assertEquals(true, repository.transitionMission(first.missionId, "PAUSED"))
            assertEquals(false, repository.transitionMission(first.missionId, "COMPLETED"))
            assertEquals(true, repository.transitionMission(first.missionId, "RUNNING"))
            assertEquals(true, repository.transitionMission(first.missionId, "COMPLETED"))
            assertEquals(false, repository.transitionMission(first.missionId, "RUNNING"))

            val second = repository.createMission("Prepare report", "Finish the weekly report")
            assertTrue("A completed mission must not block a new run of the same goal", second.missionId != first.missionId)
            assertEquals(2, repository.missions.first().size)
        } finally {
            database.close()
        }
    }

}
