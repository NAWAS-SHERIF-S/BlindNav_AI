package com.blindnavai.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blindnavai.app.accessibility.HapticIntensity
import com.blindnavai.app.data.local.TextSizePreference
import com.blindnavai.app.data.local.UserPreferencesRepository
import com.blindnavai.app.data.local.db.BlindNavDatabase
import com.blindnavai.app.data.local.db.EmergencyContactEntity
import com.blindnavai.app.data.local.db.ReadingHistoryEntity
import com.blindnavai.app.data.local.db.SavedDestinationEntity
import com.blindnavai.app.navigation.HapticTriggerMode
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.OfflineReadinessChecker
import com.blindnavai.app.utilities.ReadinessState
import com.blindnavai.app.utilities.TempStorageCleaner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Instrumented tests verifying Room persistence across reopen, history search & deletion,
 * Jetpack DataStore preference restoration, temporary capture file cleanup, and offline readiness.
 */
@RunWith(AndroidJUnit4::class)
class LocalStorageAndOfflineInstrumentedTest {

    private val testDbName = "test_blindnav_persistence.db"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDbName)
    }

    @After
    fun tearDown() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            context.deleteDatabase(testDbName)
            UserPreferencesRepository(context).clearAll()
            TempStorageCleaner.clearTemporaryCaches(context)
        }
    }

    @Test
    fun roomDatabase_persistsAllEntitiesAcrossCloseAndReopen_andSupportsSearch() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()

        // First open: insert ReadingHistory, SavedDestination, and EmergencyContact
        val db1 = Room.databaseBuilder(context, BlindNavDatabase::class.java, testDbName)
            .allowMainThreadQueries()
            .build()
        db1.readingHistoryDao().insertReading(
            ReadingHistoryEntity(
                recognizedText = "Central Station Platform 4",
                characterCount = 26,
                createdAtEpochMs = now
            )
        )
        db1.readingHistoryDao().insertReading(
            ReadingHistoryEntity(
                recognizedText = "Pharmacy Open Daily",
                characterCount = 19,
                createdAtEpochMs = now + 10
            )
        )
        db1.savedDestinationDao().insertWaypoint(
            SavedDestinationEntity(
                name = "City Library",
                notes = "Main entrance",
                addressQuery = "100 Library Way",
                latitude = 12.9716,
                longitude = 77.5946,
                accuracyMeters = 8f,
                hasCoordinates = true,
                createdAtEpochMs = now
            )
        )
        db1.emergencyContactDao().insertContact(
            EmergencyContactEntity(
                name = "Alice",
                phoneNumber = "+15551234567",
                relationship = "Sister",
                isPrimary = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        db1.close()

        // Reopen database (simulates app restart)
        val db2 = Room.databaseBuilder(context, BlindNavDatabase::class.java, testDbName)
            .allowMainThreadQueries()
            .build()
        try {
            val readings = db2.readingHistoryDao().observeRecentReadings().first()
            assertEquals(2, readings.size)

            val searchMatches = db2.readingHistoryDao().searchReadings("platform").first()
            assertEquals(1, searchMatches.size)
            assertEquals("Central Station Platform 4", searchMatches.first().recognizedText)

            val destinations = db2.savedDestinationDao().observeWaypoints().first()
            assertEquals(1, destinations.size)
            assertEquals("City Library", destinations.first().name)

            val contacts = db2.emergencyContactDao().observeContacts().first()
            assertEquals(1, contacts.size)
            assertEquals("Alice", contacts.first().name)

            // Verify deletion & clearAll
            db2.readingHistoryDao().deleteById(searchMatches.first().id)
            assertEquals(1, db2.readingHistoryDao().observeRecentReadings().first().size)

            db2.readingHistoryDao().clearAll()
            db2.savedDestinationDao().clearAll()
            db2.emergencyContactDao().clearAll()
            assertTrue(db2.readingHistoryDao().observeRecentReadings().first().isEmpty())
            assertTrue(db2.savedDestinationDao().observeWaypoints().first().isEmpty())
            assertTrue(db2.emergencyContactDao().observeContacts().first().isEmpty())
        } finally {
            db2.close()
        }
    }

    @Test
    fun dataStorePreferences_persistAndRestoreAllSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val writer = UserPreferencesRepository(context)

        writer.updateSpeechRate(1.35f)
        writer.updateSpeechPitch(1.15f)
        writer.updateTtsLanguageTag("en-GB")
        writer.updateObstacleConfidenceThreshold(0.65f)
        writer.updateAnnounceCooldownMs(4000L)
        writer.updateHapticFeedbackEnabled(false)
        writer.updateHapticIntensity(HapticIntensity.STRONG)
        writer.updateHapticTriggerMode(HapticTriggerMode.PROMINENT_ONLY)
        writer.updateHighContrastMode(true)
        writer.updateTextSizePreference(TextSizePreference.EXTRA_LARGE)
        writer.updateAutoReadScannedText(false)

        val restored = UserPreferencesRepository(context).preferencesFlow.first()
        assertEquals(1.35f, restored.speechRate, 0.01f)
        assertEquals(1.15f, restored.speechPitch, 0.01f)
        assertEquals("en-GB", restored.ttsLanguageTag)
        assertEquals(0.65f, restored.obstacleConfidenceThreshold, 0.01f)
        assertEquals(4000L, restored.announceCooldownMs)
        assertFalse(restored.hapticFeedbackEnabled)
        assertEquals(HapticIntensity.STRONG, restored.hapticIntensity)
        assertEquals(HapticTriggerMode.PROMINENT_ONLY, restored.hapticTriggerMode)
        assertTrue(restored.highContrastMode)
        assertEquals(TextSizePreference.EXTRA_LARGE, restored.textSizePreference)
        assertFalse(restored.autoReadScannedText)

        writer.clearAll()
        val cleared = writer.preferencesFlow.first()
        assertEquals("", cleared.ttsLanguageTag)
        assertEquals(TextSizePreference.NORMAL, cleared.textSizePreference)
    }

    @Test
    fun temporaryCacheCleanupAndOfflineReadiness_verifyModelsAndCleanCache() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tempFile = File(TempStorageCleaner.getTempCaptureDir(context), "temp_frame.jpg")
        tempFile.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertTrue(TempStorageCleaner.getTemporaryCacheBytes(context) > 0L)

        val removed = TempStorageCleaner.clearTemporaryCaches(context)
        assertTrue(removed >= 1)
        assertEquals(0L, TempStorageCleaner.getTemporaryCacheBytes(context))

        val container = AppContainer(context)
        val report = OfflineReadinessChecker.runFullCheck(container, context)
        val detectorCheck = report.items.first { it.id == "object_detection" }
        val ocrCheck = report.items.first { it.id == "ocr" }
        assertEquals(ReadinessState.READY, detectorCheck.state)
        assertEquals(ReadinessState.READY, ocrCheck.state)
    }
}
