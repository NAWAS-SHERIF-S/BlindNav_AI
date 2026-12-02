package com.blindnavai.app.emergency

import android.content.Intent
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blindnavai.app.data.local.db.BlindNavDatabase
import com.blindnavai.app.data.local.db.EmergencyContactEntity
import com.blindnavai.app.location.LocationSnapshot
import com.blindnavai.app.utilities.EmergencyAssistanceHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests verifying local Room EmergencyContact CRUD operations and
 * Android dialer, SMS composer, and system share-sheet Intent construction.
 */
@RunWith(AndroidJUnit4::class)
class EmergencyModuleInstrumentedTest {

    private lateinit var database: BlindNavDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, BlindNavDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun emergencyContactDao_performsFullCrudAndPrimarySelection() = runBlocking {
        val dao = database.emergencyContactDao()
        val now = System.currentTimeMillis()

        // Create
        val id1 = dao.insertContact(
            EmergencyContactEntity(
                name = "Alice",
                phoneNumber = "+15551112222",
                relationship = "Sister",
                isPrimary = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        val id2 = dao.insertContact(
            EmergencyContactEntity(
                name = "Bob",
                phoneNumber = "+15553334444",
                relationship = "Neighbor",
                isPrimary = false,
                createdAtEpochMs = now,
                updatedAtEpochMs = now + 10
            )
        )

        var list = dao.observeContacts().first()
        assertEquals(2, list.size)
        assertEquals("Alice", list.first().name)

        // Update
        val alice = list.first { it.id == id1 }
        dao.updateContact(alice.copy(name = "Alice Cooper", phoneNumber = "+15559990000"))

        // Switch primary
        dao.setPrimaryContact(id2)
        list = dao.observeContacts().first()
        assertEquals("Bob", list.first().name)
        assertTrue(list.first().isPrimary)

        // Delete
        dao.deleteById(id1)
        list = dao.observeContacts().first()
        assertEquals(1, list.size)
        assertEquals(id2, list.first().id)
    }

    @Test
    fun intentBuilders_produceExpectedDialerSmsAndShareSheetIntents() {
        val dialIntent = EmergencyAssistanceHelper.createDialIntent("+1 (555) 123-4567")
        assertEquals(Intent.ACTION_DIAL, dialIntent.action)
        assertEquals("tel:+15551234567", dialIntent.dataString)

        val loc = LocationSnapshot(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 10f,
            provider = "gps",
            timestampMs = System.currentTimeMillis()
        )
        val msg = EmergencyAssistanceHelper.formatLocationSharingMessage(loc, "")

        val smsIntent = EmergencyAssistanceHelper.createSmsComposerIntent("+15551234567", msg)
        assertEquals(Intent.ACTION_SENDTO, smsIntent.action)
        assertEquals("smsto:+15551234567", smsIntent.dataString)
        assertTrue(smsIntent.getStringExtra("sms_body")?.contains("maps.google.com") == true)

        val shareIntent = EmergencyAssistanceHelper.createShareSheetIntent(msg)
        assertEquals(Intent.ACTION_CHOOSER, shareIntent.action)
        @Suppress("DEPRECATION")
        val target = shareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertTrue(target?.getStringExtra(Intent.EXTRA_TEXT)?.contains("12.971600, 77.594600") == true)
    }
}
