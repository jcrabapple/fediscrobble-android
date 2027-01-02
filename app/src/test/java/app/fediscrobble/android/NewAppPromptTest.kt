package app.fediscrobble.android

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.FediScrobbleNotificationListener
import app.fediscrobble.android.scrobble.ListenerStateBus
import app.fediscrobble.android.scrobble.MediaSessionFilter
import app.fediscrobble.android.scrobble.NewAppPromptActionReceiver
import app.fediscrobble.android.scrobble.NewAppPromptNotificationManager
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.ScrobbleTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.PlaybackInfoBuilder
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NewAppPromptTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var promptManager: NewAppPromptNotificationManager
    private lateinit var container: AppContainer

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        settingsRepo = SettingsRepository(context)
        settingsRepo.saveConnectedAccount(
            origin = "https://fediscrobble.example",
            username = "alice",
            handle = "@alice@example.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "https://fediscrobble.example/@alice",
            instanceDomain = "example.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
        settingsRepo.setOnboardingCompleted(true)
        settingsRepo.setShowOngoingNotification(false)
        settingsRepo.saveActiveTrackCheckpointJson(null)
        promptManager = NewAppPromptNotificationManager(context)
        container = AppContainer(
            context = context,
            database = database,
            settingsRepository = settingsRepo,
            tokenStore = object : SecureTokenStore(context) {
                override suspend fun getToken(): String = "tok"
            },
            api = FediScrobbleApi(allowCleartextLocalhost = true),
            tracker = ScrobbleTracker { 1_700_000_000_000L },
            enqueueSyncOverride = {},
            ongoingNotificationManager = OngoingNotificationManager(context),
            newAppPromptNotificationManager = promptManager,
        )
    }

    @After
    fun tearDown() {
        NotificationChannels.resetForTest()
        database.close()
    }

    private fun grantPostNotifications() {
        Shadows.shadowOf(context as Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun createListener(dispatcher: kotlinx.coroutines.CoroutineDispatcher): Pair<org.robolectric.android.controller.ServiceController<FediScrobbleNotificationListener>, FediScrobbleNotificationListener> {
        val controller = Robolectric.buildService(FediScrobbleNotificationListener::class.java)
        val listener = controller.get()
        listener.containerOverride = container
        listener.workerDispatcherOverride = dispatcher
        controller.create()
        return controller to listener
    }

    private fun createMockMediaController(
        packageName: String,
        tag: String = "test-$packageName",
    ): Pair<MediaSession, MediaController> {
        val session = MediaSession(context, tag)
        val mediaController = MediaController(context, session.sessionToken)
        Shadows.shadowOf(mediaController).setPackageName(packageName)
        return session to mediaController
    }

    private fun buildMusicMetadata(
        artist: String = "Boards of Canada",
        title: String = "Roygbiv",
        album: String = "Music Has the Right to Children",
        durationMs: Long = 120_000L,
        advertisement: Long? = null,
    ): MediaMetadata = MediaMetadata.Builder().apply {
        putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
        putString(MediaMetadata.METADATA_KEY_TITLE, title)
        putString(MediaMetadata.METADATA_KEY_ALBUM, album)
        putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        if (advertisement != null) {
            putLong(MediaSessionFilter.METADATA_KEY_ADVERTISEMENT, advertisement)
        }
    }.build()

    private fun buildPlaybackState(state: Int, positionMs: Long = 0L): PlaybackState =
        PlaybackState.Builder()
            .setState(state, positionMs, if (state == PlaybackState.STATE_PLAYING) 1.0f else 0.0f)
            .build()

    private fun emitMetadataChanged(mediaController: MediaController, metadata: MediaMetadata?) {
        val shadow = Shadows.shadowOf(mediaController)
        shadow.setMetadata(metadata)
        assertTrue("Expected MediaController.Callback to be registered", shadow.callbacks.isNotEmpty())
        shadow.callbacks.forEach { it.onMetadataChanged(metadata) }
    }

    private fun emitPlaybackStateChanged(mediaController: MediaController, state: PlaybackState?) {
        val shadow = Shadows.shadowOf(mediaController)
        shadow.setPlaybackState(state)
        assertTrue("Expected MediaController.Callback to be registered", shadow.callbacks.isNotEmpty())
        shadow.callbacks.forEach { it.onPlaybackStateChanged(state) }
    }

    private suspend fun awaitCondition(
        pump: () -> Unit,
        timeoutMs: Long = 2_000L,
        predicate: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            pump()
            if (predicate()) return
            Thread.sleep(10L)
        }
        pump()
    }

    @Test
    fun `CHANNEL_NEW_APP is registered with IMPORTANCE_DEFAULT`() {
        NotificationChannels.resetForTest()
        NotificationChannels.ensureCreated(context)
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = notifMgr.notificationChannels.firstOrNull { it.id == NotificationChannels.CHANNEL_NEW_APP }
        assertNotNull("CHANNEL_NEW_APP must be registered", channel)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel!!.importance)
    }

    @Test
    fun `NewAppPromptActionReceiver is non-exported in manifest`() {
        val info = context.packageManager.getReceiverInfo(
            ComponentName(context, NewAppPromptActionReceiver::class.java),
            0,
        )
        assertFalse("NewAppPromptActionReceiver must be non-exported", info.exported)
    }

    @Test
    fun `unlisted package persists disabled and unreviewed, posts prompt once, and skips known or ignored packages`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (controller, listener) = createListener(testDispatcher)
        runCurrent()

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            // 1. Known music package -> auto-enabled, reviewed, NO prompt
            listener.ensurePlayerRuleRecorded("com.spotify.music")
            val spotify = database.playerRuleDao().getByPackage("com.spotify.music")!!
            assertTrue(spotify.enabled)
            assertTrue(spotify.reviewed)
            assertFalse(spotify.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            // 2. Known ignored non-music package -> disabled, reviewed, NO prompt
            listener.ensurePlayerRuleRecorded("com.google.android.youtube")
            val yt = database.playerRuleDao().getByPackage("com.google.android.youtube")!!
            assertFalse(yt.enabled)
            assertTrue(yt.reviewed)
            assertFalse(yt.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            // 3. Unlisted package -> disabled, unreviewed, posts ONE notification with Scrobble & Ignore
            listener.ensurePlayerRuleRecorded("org.example.customplayer")
            val customPlayer = database.playerRuleDao().getByPackage("org.example.customplayer")!!
            assertFalse(customPlayer.enabled)
            assertFalse(customPlayer.reviewed)
            assertTrue(customPlayer.prompted)
            assertEquals(1, shadowNotif.allNotifications.size)

            val notif = shadowNotif.allNotifications.first()
            assertEquals(NotificationChannels.CHANNEL_NEW_APP, notif.channelId)
            assertEquals("New media app detected", notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
            assertTrue(
                notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().contains("org.example.customplayer")
            )
            assertEquals(listOf("Scrobble", "Ignore"), notif.actions.map { it.title.toString() })

            // 4. Subsequent sessions for the same package do NOT re-prompt
            notifMgr.cancelAll()
            listener.ensurePlayerRuleRecorded("org.example.customplayer")
            assertEquals(0, shadowNotif.allNotifications.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `missing POST_NOTIFICATIONS permission fails silently while persisting unreviewed rule`() = runTest {
        // Do NOT grant POST_NOTIFICATIONS
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (controller, listener) = createListener(testDispatcher)
        runCurrent()

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            listener.ensurePlayerRuleRecorded("org.example.customplayer")
            val auxio = database.playerRuleDao().getByPackage("org.example.customplayer")!!
            assertFalse(auxio.enabled)
            assertFalse(auxio.reviewed)
            assertFalse(auxio.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `disabling promptNewMediaApps suppresses notifications while persisting unreviewed rule`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(false)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (controller, listener) = createListener(testDispatcher)
        runCurrent()

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            listener.ensurePlayerRuleRecorded("com.example.custommusic2")
            val rule = database.playerRuleDao().getByPackage("com.example.custommusic2")!!
            assertFalse(rule.enabled)
            assertFalse(rule.reviewed)
            assertFalse(rule.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `Scrobble action enables rule, dismisses notification, and requests session evaluation`() = runTest {
        grantPostNotifications()
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotif = Shadows.shadowOf(notifMgr)

        promptManager.showPrompt("org.oxycblt.auxio", "Auxio")
        assertEquals(1, shadowNotif.allNotifications.size)

        val evalRequests = AtomicInteger(0)
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            ListenerStateBus.sessionEvaluationRequests.collect {
                evalRequests.incrementAndGet()
            }
        }

        val receiver = NewAppPromptActionReceiver()
        val scrobbleIntent = Intent(NewAppPromptActionReceiver.ACTION_SCROBBLE).apply {
            putExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME, "org.oxycblt.auxio")
            putExtra(NewAppPromptNotificationManager.EXTRA_APP_NAME, "Auxio")
        }
        receiver.handleIntent(container, scrobbleIntent, NewAppPromptActionReceiver.ACTION_SCROBBLE)

        val rule = database.playerRuleDao().getByPackage("org.oxycblt.auxio")!!
        assertTrue(rule.enabled)
        assertTrue(rule.reviewed)
        assertTrue(rule.prompted)
        assertEquals("Auxio", rule.appName)
        assertEquals(0, shadowNotif.allNotifications.size)
        assertEquals(1, evalRequests.get())

        collectJob.cancel()
    }

    @Test
    fun `Ignore action keeps rule disabled, marks reviewed, and dismisses notification`() = runTest {
        grantPostNotifications()
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotif = Shadows.shadowOf(notifMgr)

        promptManager.showPrompt("com.example.videoplayer", "Video Player")
        assertEquals(1, shadowNotif.allNotifications.size)

        val receiver = NewAppPromptActionReceiver()
        val ignoreIntent = Intent(NewAppPromptActionReceiver.ACTION_IGNORE).apply {
            putExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME, "com.example.videoplayer")
            putExtra(NewAppPromptNotificationManager.EXTRA_APP_NAME, "Video Player")
        }
        receiver.handleIntent(container, ignoreIntent, NewAppPromptActionReceiver.ACTION_IGNORE)

        val rule = database.playerRuleDao().getByPackage("com.example.videoplayer")!!
        assertFalse(rule.enabled)
        assertTrue(rule.reviewed)
        assertTrue(rule.prompted)
        assertEquals("Video Player", rule.appName)
        assertEquals(0, shadowNotif.allNotifications.size)
    }

    @Test
    fun `paused unlisted session does not prompt until playback starts`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (controller, listener) = createListener(testDispatcher)
        runCurrent()

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            listener.ensurePlayerRuleRecorded("com.example.pausedplayer", isPlaying = false)
            val pausedRule = database.playerRuleDao().getByPackage("com.example.pausedplayer")!!
            assertFalse(pausedRule.enabled)
            assertFalse(pausedRule.reviewed)
            assertFalse(pausedRule.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            listener.ensurePlayerRuleRecorded("com.example.pausedplayer", isPlaying = true)
            val playingRule = database.playerRuleDao().getByPackage("com.example.pausedplayer")!!
            assertFalse(playingRule.enabled)
            assertFalse(playingRule.reviewed)
            assertTrue(playingRule.prompted)
            assertEquals(1, shadowNotif.allNotifications.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `buildNotification leaves deleteIntent null and keeps Scrobble and Ignore actions`() {
        val notification = promptManager.buildNotification("org.oxycblt.auxio", "Auxio")

        assertNull("Passive dismissal must not fire a deleteIntent", notification.deleteIntent)
        assertNotNull("Tapping notification should still open Players tab", notification.contentIntent)

        val actions = notification.actions
        assertEquals(listOf("Scrobble", "Ignore"), actions.map { it.title.toString() })

        val scrobbleSavedIntent = Shadows.shadowOf(actions[0].actionIntent).savedIntent
        assertEquals(NewAppPromptActionReceiver.ACTION_SCROBBLE, scrobbleSavedIntent.action)
        assertEquals(
            "org.oxycblt.auxio",
            scrobbleSavedIntent.getStringExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME),
        )

        val ignoreSavedIntent = Shadows.shadowOf(actions[1].actionIntent).savedIntent
        assertEquals(NewAppPromptActionReceiver.ACTION_IGNORE, ignoreSavedIntent.action)
        assertEquals(
            "org.oxycblt.auxio",
            ignoreSavedIntent.getStringExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME),
        )
    }

    @Test
    fun `passively clearing prompt keeps app unreviewed without re-prompting`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (controller, listener) = createListener(testDispatcher)
        runCurrent()

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            listener.ensurePlayerRuleRecorded("org.example.customplayer", isPlaying = true)
            assertEquals(1, shadowNotif.allNotifications.size)

            val postedNotification = shadowNotif.allNotifications.first()
            assertNull(postedNotification.deleteIntent)

            // Simulate user swiping away / clearing notifications (no deleteIntent broadcast fires)
            notifMgr.cancel(NewAppPromptNotificationManager.notificationIdForPackage("org.example.customplayer"))
            assertEquals(0, shadowNotif.allNotifications.size)

            val ruleAfterDismiss = database.playerRuleDao().getByPackage("org.example.customplayer")!!
            assertFalse(ruleAfterDismiss.enabled)
            assertFalse(ruleAfterDismiss.reviewed)
            assertTrue(ruleAfterDismiss.prompted)

            // Subsequent playback from the same app does not re-notify and stays unreviewed
            listener.ensurePlayerRuleRecorded("org.example.customplayer", isPlaying = true)
            assertEquals(0, shadowNotif.allNotifications.size)

            val ruleAfterReplay = database.playerRuleDao().getByPackage("org.example.customplayer")!!
            assertFalse(ruleAfterReplay.enabled)
            assertFalse(ruleAfterReplay.reviewed)
            assertTrue(ruleAfterReplay.prompted)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `unlisted player with delayed metadata and playback persists rule and posts single prompt`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val pkg = "org.example.delayedplayer"
        val (session, mediaController) = createMockMediaController(pkg)
        val shadowCtrl = Shadows.shadowOf(mediaController)

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            // 1. Register controller with null metadata and no playback state -> no rule, no prompt
            listener.syncControllers(listOf(mediaController))
            runCurrent()
            assertNull(database.playerRuleDao().getByPackage(pkg))
            assertEquals(0, shadowNotif.allNotifications.size)

            // 2. Player emits valid metadata and starts playing via MediaController callbacks
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)
            val validMetadata = buildMusicMetadata()
            shadowCtrl.setPlaybackState(playingState)
            emitMetadataChanged(mediaController, validMetadata)
            emitPlaybackStateChanged(mediaController, playingState)
            awaitCondition(pump = { runCurrent() }) {
                database.playerRuleDao().getByPackage(pkg)?.prompted == true
            }

            val rule = database.playerRuleDao().getByPackage(pkg)
            assertNotNull("Delayed metadata player must be persisted in player_rules", rule)
            assertFalse(rule!!.enabled)
            assertFalse(rule.reviewed)
            assertTrue(rule.prompted)
            assertEquals(1, shadowNotif.allNotifications.size)

            // 3. Follow-up evaluations (e.g. from playerRuleDao().observeAll()) do not post duplicates
            notifMgr.cancelAll()
            listener.evaluateActiveSessions()
            runCurrent()
            assertEquals(0, shadowNotif.allNotifications.size)
        } finally {
            session.release()
            serviceController.destroy()
        }
    }

    @Test
    fun `unlisted player loading metadata while paused persists unprompted and prompts when playback starts`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val pkg = "org.example.pauseddelayedplayer"
        val (session, mediaController) = createMockMediaController(pkg)
        val shadowCtrl = Shadows.shadowOf(mediaController)

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            // 1. Initial session registration with null metadata and STATE_PAUSED
            val pausedState = buildPlaybackState(PlaybackState.STATE_PAUSED)
            shadowCtrl.setPlaybackState(pausedState)
            listener.syncControllers(listOf(mediaController))
            runCurrent()
            assertNull(database.playerRuleDao().getByPackage(pkg))
            assertEquals(0, shadowNotif.allNotifications.size)

            // 2. Valid metadata arrives while still paused -> persisted with prompted = false, 0 notifications
            val validMetadata = buildMusicMetadata()
            emitMetadataChanged(mediaController, validMetadata)
            awaitCondition(pump = { runCurrent() }) {
                database.playerRuleDao().getByPackage(pkg) != null
            }

            val pausedRule = database.playerRuleDao().getByPackage(pkg)
            assertNotNull("Player with metadata while paused should be persisted", pausedRule)
            assertFalse(pausedRule!!.enabled)
            assertFalse(pausedRule.reviewed)
            assertFalse(pausedRule.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            // 3. Playing an advertisement for an existing unprompted rule does not post a prompt
            val adMetadata = buildMusicMetadata(artist = "Sponsor", title = "Ad Break", advertisement = 1L)
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)
            shadowCtrl.setPlaybackState(playingState)
            emitMetadataChanged(mediaController, adMetadata)
            emitPlaybackStateChanged(mediaController, playingState)
            runCurrent()
            assertFalse(database.playerRuleDao().getByPackage(pkg)!!.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            // 4. Valid music metadata while STATE_PLAYING -> posts one prompt and marks prompted = true
            emitMetadataChanged(mediaController, validMetadata)
            awaitCondition(pump = { runCurrent() }) {
                database.playerRuleDao().getByPackage(pkg)?.prompted == true
            }

            val playingRule = database.playerRuleDao().getByPackage(pkg)!!
            assertFalse(playingRule.enabled)
            assertFalse(playingRule.reviewed)
            assertTrue(playingRule.prompted)
            assertEquals(1, shadowNotif.allNotifications.size)
        } finally {
            session.release()
            serviceController.destroy()
        }
    }

    @Test
    fun `tapping Scrobble on delayed-metadata prompt immediately starts scrobbling active session`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val pkg = "org.example.scrobbleme"
        val (session, mediaController) = createMockMediaController(pkg)
        val shadowCtrl = Shadows.shadowOf(mediaController)

        try {
            listener.syncControllers(listOf(mediaController))
            runCurrent()

            val validMetadata = buildMusicMetadata(artist = "Aphex Twin", title = "Xtal")
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)
            shadowCtrl.setPlaybackState(playingState)
            emitMetadataChanged(mediaController, validMetadata)
            emitPlaybackStateChanged(mediaController, playingState)
            awaitCondition(pump = { runCurrent() }) {
                database.playerRuleDao().getByPackage(pkg)?.prompted == true
            }

            assertNull("Unlisted player must not scrobble before user approval", container.tracker.activeState.value)

            // Simulate user tapping Scrobble on the prompt notification
            val receiver = NewAppPromptActionReceiver()
            val scrobbleIntent = Intent(NewAppPromptActionReceiver.ACTION_SCROBBLE).apply {
                putExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME, pkg)
                putExtra(NewAppPromptNotificationManager.EXTRA_APP_NAME, "Scrobble Me")
            }
            receiver.handleIntent(container, scrobbleIntent, NewAppPromptActionReceiver.ACTION_SCROBBLE)
            awaitCondition(pump = { runCurrent() }) {
                container.tracker.activeState.value != null
            }

            val active = container.tracker.activeState.value
            assertNotNull("Approving prompt must immediately start tracking active session", active)
            assertEquals(pkg, active!!.packageName)
            assertEquals("Aphex Twin", active.artist)
            assertEquals("Xtal", active.track)
        } finally {
            session.release()
            serviceController.destroy()
        }
    }

    @Test
    fun `known music player with delayed metadata persists auto-enabled and scrobbles without prompt`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val pkg = "com.spotify.music"
        val (session, mediaController) = createMockMediaController(pkg)
        val shadowCtrl = Shadows.shadowOf(mediaController)

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)

            // 1. Registers with null metadata -> no rule yet
            listener.syncControllers(listOf(mediaController))
            runCurrent()
            assertNull(database.playerRuleDao().getByPackage(pkg))
            assertEquals(0, shadowNotif.allNotifications.size)

            // 2. Emits valid metadata + STATE_PLAYING -> auto-enabled, reviewed, no prompt, actively tracked
            val validMetadata = buildMusicMetadata(artist = "Autechre", title = "Bike")
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)
            shadowCtrl.setPlaybackState(playingState)
            emitMetadataChanged(mediaController, validMetadata)
            emitPlaybackStateChanged(mediaController, playingState)
            awaitCondition(pump = { runCurrent() }) {
                database.playerRuleDao().getByPackage(pkg) != null &&
                    container.tracker.activeState.value != null
            }

            val rule = database.playerRuleDao().getByPackage(pkg)
            assertNotNull(rule)
            assertTrue(rule!!.enabled)
            assertTrue(rule.reviewed)
            assertFalse(rule.prompted)
            assertEquals(0, shadowNotif.allNotifications.size)

            val active = container.tracker.activeState.value
            assertNotNull(active)
            assertEquals(pkg, active!!.packageName)
            assertEquals("Autechre", active.artist)
            assertEquals("Bike", active.track)
        } finally {
            session.release()
            serviceController.destroy()
        }
    }

    @Test
    fun `unlisted player with blank metadata, advertisement, or remote playback creates no rule and no prompt`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)
        settingsRepo.setScrobbleRemotePlayback(false)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val blankPkg = "org.example.blankplayer"
        val adPkg = "org.example.adplayer"
        val remotePkg = "org.example.remoteplayer"
        val (blankSession, blankCtrl) = createMockMediaController(blankPkg)
        val (adSession, adCtrl) = createMockMediaController(adPkg)
        val (remoteSession, remoteCtrl) = createMockMediaController(remotePkg)

        try {
            val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val shadowNotif = Shadows.shadowOf(notifMgr)
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)

            listener.syncControllers(listOf(blankCtrl, adCtrl, remoteCtrl))
            runCurrent()

            // Blank track metadata
            val blankMeta = buildMusicMetadata(artist = "Someone", title = "   ")
            Shadows.shadowOf(blankCtrl).setPlaybackState(playingState)
            emitMetadataChanged(blankCtrl, blankMeta)
            emitPlaybackStateChanged(blankCtrl, playingState)

            // Advertisement metadata
            val adMeta = buildMusicMetadata(artist = "Sponsor", title = "Ad Break", advertisement = 1L)
            Shadows.shadowOf(adCtrl).setPlaybackState(playingState)
            emitMetadataChanged(adCtrl, adMeta)
            emitPlaybackStateChanged(adCtrl, playingState)

            // Remote playback session
            val remoteMeta = buildMusicMetadata(artist = "Cast Artist", title = "Cast Track")
            val remoteInfo = PlaybackInfoBuilder.newBuilder()
                .setVolumeType(MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE)
                .build()
            Shadows.shadowOf(remoteCtrl).apply {
                setPlaybackInfo(remoteInfo)
                setPlaybackState(playingState)
            }
            emitMetadataChanged(remoteCtrl, remoteMeta)
            emitPlaybackStateChanged(remoteCtrl, playingState)

            runCurrent()

            assertNull(database.playerRuleDao().getByPackage(blankPkg))
            assertNull(database.playerRuleDao().getByPackage(adPkg))
            assertNull(database.playerRuleDao().getByPackage(remotePkg))
            assertEquals(0, shadowNotif.allNotifications.size)
        } finally {
            blankSession.release()
            adSession.release()
            remoteSession.release()
            serviceController.destroy()
        }
    }

    @Test
    fun `unlisted controller without metadata does not block already-enabled player from scrobbling`() = runTest {
        grantPostNotifications()
        settingsRepo.setPromptNewMediaApps(true)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val (serviceController, listener) = createListener(testDispatcher)
        runCurrent()

        val unlistedPkg = "org.example.emptysession"
        val spotifyPkg = "com.spotify.music"
        val (unlistedSession, unlistedCtrl) = createMockMediaController(unlistedPkg)
        val (spotifySession, spotifyCtrl) = createMockMediaController(spotifyPkg)

        try {
            val playingState = buildPlaybackState(PlaybackState.STATE_PLAYING)
            val spotifyMeta = buildMusicMetadata(artist = "Four Tet", title = "She Just Likes to Fight")

            Shadows.shadowOf(unlistedCtrl).setPlaybackState(playingState)
            Shadows.shadowOf(spotifyCtrl).apply {
                setPlaybackState(playingState)
                setMetadata(spotifyMeta)
            }

            listener.syncControllers(listOf(unlistedCtrl, spotifyCtrl))
            runCurrent()

            assertNull(database.playerRuleDao().getByPackage(unlistedPkg))
            val active = container.tracker.activeState.value
            assertNotNull("Already-enabled player must still be selected when unlisted controller has no metadata", active)
            assertEquals(spotifyPkg, active!!.packageName)
            assertEquals("Four Tet", active.artist)
            assertEquals("She Just Likes to Fight", active.track)
        } finally {
            unlistedSession.release()
            spotifySession.release()
            serviceController.destroy()
        }
    }
}
