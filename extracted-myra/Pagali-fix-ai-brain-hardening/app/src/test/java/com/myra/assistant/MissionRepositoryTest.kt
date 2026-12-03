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
}
