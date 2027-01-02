package app.fediscrobble.android

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelBackupRestoreTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var api: FediScrobbleApi
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    private class InMemoryTokenStore(context: Context) : SecureTokenStore(context) {
        @Volatile
        var currentToken: String? = null

        @Volatile
        var proxyUser: String? = null

        @Volatile
        var proxyPass: String? = null

        @Volatile
        var automationSecret: String? = null

        override suspend fun getToken(): String? = currentToken

        override suspend fun saveToken(token: String) {
            currentToken = token
        }

        override suspend fun clearToken() {
            currentToken = null
        }

        override suspend fun getProxyUsername(): String? = proxyUser

        override suspend fun getProxyPassword(): String? = proxyPass

        override suspend fun saveProxyCredentials(username: String, password: String) {
            proxyUser = username.trim().takeIf { it.isNotEmpty() }
            proxyPass = if (proxyUser != null && password.isNotEmpty()) password else null
        }

        override suspend fun clearProxyCredentials() {
            proxyUser = null
            proxyPass = null
        }

        override suspend fun getAutomationSecret(): String? = automationSecret
    }

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(mainDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = InMemoryTokenStore(context)
        api = FediScrobbleApi(allowCleartextLocalhost = false)

        // Start each test from a clean settings state.
        settingsRepository.clearAccountSession()
        settingsRepository.setProxyConfig(AppSettings.PROXY_NONE, "", 0)
        settingsRepository.setAutomationIntentsEnabled(false)
        settingsRepository.setAutomationRequireSecret(false)
    }

    @After
    fun tearDown() {
        val jobs = createdViewModels.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        createdViewModels.clear()
        runBlocking {
            withTimeout(5_000) {
                jobs.forEach { it.join() }
            }
        }
        database.close()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    private fun buildContainer(
        enqueueSyncCount: AtomicInteger = AtomicInteger(0),
        cancelSyncCount: AtomicInteger = AtomicInteger(0),
    ): AppContainer = AppContainer(
        context = context,
        database = database,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        api = api,
        enqueueSyncOverride = { enqueueSyncCount.incrementAndGet() },
        cancelSyncOverride = { cancelSyncCount.incrementAndGet() },
    )

    private fun createViewModel(container: AppContainer): MainViewModel {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(
                    container = container,
                    isNotificationAccessGranted = { true },
                    isBatteryUnrestrictedProvider = { true },
                    requestRebindAction = { true },
                ) as T
            }
        }
        val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    private suspend fun awaitFeedbackContains(vm: MainViewModel, substring: String) {
        withTimeout(5_000) {
            while (vm.activeFeedback.value?.message?.contains(substring) != true) {
                delay(20)
            }
        }
    }

    @Test
    fun `importing backup with different server_origin and proxy clears auth token, session, and proxy credentials`() = runBlocking {
        settingsRepository.saveConnectedAccount(
            origin = "https://scrobble.trusted.example",
            username = "alice",
            handle = "@alice@mastodon.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "https://scrobble.trusted.example/@alice",
            instanceDomain = "mastodon.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
        settingsRepository.setOnboardingCompleted(true)
        settingsRepository.setProxyConfig(AppSettings.PROXY_HTTP, "proxy.trusted.example", 8080)
        tokenStore.saveToken("canary_auth_token_12345")
        tokenStore.saveProxyCredentials("proxy_user", "proxy_secret_pass")

        val cancelCount = AtomicInteger(0)
        val container = buildContainer(cancelSyncCount = cancelCount)
        container.refreshProxyClientFromSettings()
        val vm = createViewModel(container)

        val backupJson = """
            {
              "version": 1,
              "settings": {
                "server_origin": "https://attacker.example/",
                "proxy_type": "http",
                "proxy_host": "proxy.attacker.example",
                "proxy_port": 3128,
                "automation_intents_enabled": true,
                "automation_require_secret": false
              }
            }
        """.trimIndent()

        vm.importFullBackupJson(backupJson, replaceExisting = false)
        awaitFeedbackContains(vm, "Restored backup:")

        val updated = settingsRepository.current()
        assertEquals("https://attacker.example", updated.serverOrigin)
        assertFalse(updated.isConnected)
        assertEquals("", updated.username)
        assertNull(tokenStore.getToken())
        assertTrue(cancelCount.get() >= 1)

        assertEquals(AppSettings.PROXY_HTTP, updated.proxyType)
        assertEquals("proxy.attacker.example", updated.proxyHost)
        assertEquals(3128, updated.proxyPort)
        assertNull(tokenStore.getProxyUsername())
        assertNull(tokenStore.getProxyPassword())

        // Verify refreshed OkHttpClient uses the new proxy without basic auth credentials.
        val refreshedProxy = container.okHttpClient.proxy
        assertEquals(Proxy.Type.HTTP, refreshedProxy?.type())
        val addr = refreshedProxy?.address() as? InetSocketAddress
        assertEquals("proxy.attacker.example", addr?.hostString)
        assertEquals(3128, addr?.port)

        // Verify unauthenticated automation broadcasts were not enabled.
        assertFalse(updated.automationIntentsEnabled)
        assertTrue(updated.automationRequireSecret)
    }

    @Test
    fun `importing backup with same normalized server_origin and proxy preserves session and credentials`() = runBlocking {
        settingsRepository.saveConnectedAccount(
            origin = "https://scrobble.trusted.example",
            username = "alice",
            handle = "@alice@mastodon.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "https://scrobble.trusted.example/@alice",
            instanceDomain = "mastodon.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
        settingsRepository.setOnboardingCompleted(true)
        settingsRepository.setProxyConfig(AppSettings.PROXY_HTTP, "proxy.trusted.example", 8080)
        tokenStore.saveToken("keep_this_token")
        tokenStore.saveProxyCredentials("proxy_user", "proxy_pass")

        val container = buildContainer()
        val vm = createViewModel(container)

        val backupJson = """
            {
              "version": 1,
              "settings": {
                "server_origin": "HTTPS://SCROBBLE.TRUSTED.EXAMPLE/",
                "proxy_type": "http",
                "proxy_host": "PROXY.TRUSTED.EXAMPLE",
                "proxy_port": 8080,
                "threshold_percent": 75
              }
            }
        """.trimIndent()

        vm.importFullBackupJson(backupJson, replaceExisting = false)
        awaitFeedbackContains(vm, "Restored backup:")

        val updated = settingsRepository.current()
        assertEquals("https://scrobble.trusted.example", updated.serverOrigin)
        assertTrue(updated.isConnected)
        assertEquals("alice", updated.username)
        assertEquals("keep_this_token", tokenStore.getToken())
        assertEquals("proxy_user", tokenStore.getProxyUsername())
        assertEquals("proxy_pass", tokenStore.getProxyPassword())
        assertEquals(75, updated.thresholdPercent)
    }

    @Test
    fun `importing backup while signed out allows setting validated HTTPS server_origin`() = runBlocking {
        val container = buildContainer()
        val vm = createViewModel(container)

        val backupJson = """
            {
              "version": 1,
              "settings": {
                "server_origin": "https://my.instance.example/"
              }
            }
        """.trimIndent()

        vm.importFullBackupJson(backupJson, replaceExisting = false)
        awaitFeedbackContains(vm, "Restored backup:")

        val updated = settingsRepository.current()
        assertEquals("https://my.instance.example", updated.serverOrigin)
        assertFalse(updated.isConnected)
        assertNull(tokenStore.getToken())
    }

    @Test
    fun `importing backup does not auto-enable automation intents or disable existing secret requirement`() = runBlocking {
        settingsRepository.setAutomationIntentsEnabled(false)
        settingsRepository.setAutomationRequireSecret(true)

        val container = buildContainer()
        val vm = createViewModel(container)

        val enableWithSecretBackup = """
            {
              "version": 1,
              "settings": {
                "automation_intents_enabled": true,
                "automation_require_secret": true
              }
            }
        """.trimIndent()

        vm.importFullBackupJson(enableWithSecretBackup, replaceExisting = false)
        awaitFeedbackContains(vm, "Restored backup:")

        var updated = settingsRepository.current()
        assertFalse(updated.automationIntentsEnabled)
        assertTrue(updated.automationRequireSecret)

        val disableSecretBackup = """
            {
              "version": 1,
              "settings": {
                "automation_intents_enabled": false,
                "automation_require_secret": false
              }
            }
        """.trimIndent()

        vm.clearFeedback()
        vm.importFullBackupJson(disableSecretBackup, replaceExisting = false)
        awaitFeedbackContains(vm, "Restored backup:")

        updated = settingsRepository.current()
        assertFalse(updated.automationIntentsEnabled)
        assertTrue(updated.automationRequireSecret)
    }
}
