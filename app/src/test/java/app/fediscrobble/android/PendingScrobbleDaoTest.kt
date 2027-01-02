package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PendingScrobbleDaoTest {

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `listEligibleOldest skips rows at maxAttempts and returns newer queued rows`() = runTest {
        val dao = database.pendingScrobbleDao()
        val baseEpoch = 1_700_000_000L

        repeat(50) { index ->
            dao.insert(
                PendingScrobbleEntity(
                    artist = "Failed Artist $index",
                    track = "Failed Track $index",
                    album = "Album",
                    durationMs = 180_000L,
                    listenedAtEpochSec = baseEpoch + index,
                    visibilityOverride = null,
                    sourcePackage = "com.example.player",
                    attempts = 5,
                    lastError = "HTTP 422 Invalid tag",
                )
            )
        }

        val newerId1 = dao.insert(
            PendingScrobbleEntity(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                durationMs = 151_000L,
                listenedAtEpochSec = baseEpoch + 100,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 0,
            )
        )
        val newerId2 = dao.insert(
            PendingScrobbleEntity(
                artist = "Massive Attack",
                track = "Teardrop",
                album = "Mezzanine",
                durationMs = 329_000L,
                listenedAtEpochSec = baseEpoch + 200,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 2,
                lastError = "HTTP 400 Bad request",
            )
        )

        val batch = dao.listEligibleOldest(limit = 50)
        assertEquals(listOf(newerId1, newerId2), batch.map { it.id })
    }

    @Test
    fun `observeAll orders failed rows before queued rows and supports reset, edit, and delete`() = runTest {
        val dao = database.pendingScrobbleDao()
        val baseEpoch = 1_700_000_000L

        val queuedId = dao.insert(
            PendingScrobbleEntity(
                artist = "Massive Attack",
                track = "Teardrop",
                album = "Mezzanine",
                durationMs = 329_000L,
                listenedAtEpochSec = baseEpoch + 500,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 0,
            )
        )
        val failedId = dao.insert(
            PendingScrobbleEntity(
                artist = "Radiohead",
                track = "Everything In Its Right Place",
                album = "Kid A",
                durationMs = 251_000L,
                listenedAtEpochSec = baseEpoch + 100,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 5,
                lastError = "HTTP 422 Invalid artist tag",
            )
        )

        val initial = dao.observeAll().first()
        assertEquals(listOf(failedId, queuedId), initial.map { it.id })

        // Transient error records lastError without incrementing attempts
        dao.recordTransientError(queuedId, "HTTP 503 Service Unavailable")
        val afterTransient = dao.observeAll().first().first { it.id == queuedId }
        assertEquals(0, afterTransient.attempts)
        assertEquals("HTTP 503 Service Unavailable", afterTransient.lastError)

        // Update metadata resets attempts and clears lastError
        dao.updateMetadataAndReset(failedId, "Radiohead", "Kid A", "Kid A (Deluxe)")
        val afterEdit = dao.observeAll().first().first { it.id == failedId }
        assertEquals("Radiohead", afterEdit.artist)
        assertEquals("Kid A", afterEdit.track)
        assertEquals("Kid A (Deluxe)", afterEdit.album)
        assertEquals(0, afterEdit.attempts)
        assertNull(afterEdit.lastError)

        // Single delete removes only that row
        dao.deleteById(queuedId)
        val remaining = dao.observeAll().first()
        assertEquals(listOf(failedId), remaining.map { it.id })
    }

    @Test
    fun `resetAttempts and resetAllFailed clear attempts and lastError`() = runTest {
        val dao = database.pendingScrobbleDao()
        val id1 = dao.insert(
            PendingScrobbleEntity(
                artist = "Artist 1",
                track = "Track 1",
                album = "",
                durationMs = null,
                listenedAtEpochSec = 1_700_000_001L,
                visibilityOverride = null,
                sourcePackage = "pkg",
                attempts = 5,
                lastError = "HTTP 422",
            )
        )
        val id2 = dao.insert(
            PendingScrobbleEntity(
                artist = "Artist 2",
                track = "Track 2",
                album = "",
                durationMs = null,
                listenedAtEpochSec = 1_700_000_002L,
                visibilityOverride = null,
                sourcePackage = "pkg",
                attempts = 5,
                lastError = "HTTP 400",
            )
        )

        dao.resetAttempts(id1)
        val afterSingleReset = dao.observeAll().first().associateBy { it.id }
        assertEquals(0, afterSingleReset.getValue(id1).attempts)
        assertNull(afterSingleReset.getValue(id1).lastError)
        assertEquals(5, afterSingleReset.getValue(id2).attempts)

        dao.resetAllFailed()
        val afterBulkReset = dao.observeAll().first()
        assertTrue(afterBulkReset.all { it.attempts == 0 && it.lastError == null })
    }
}
