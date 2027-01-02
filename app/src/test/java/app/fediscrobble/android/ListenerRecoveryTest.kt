package app.fediscrobble.android

import android.app.ApplicationExitInfo
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.ListenerRecoveryHelper
import app.fediscrobble.android.scrobble.ListenerStateBus
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ListenerRecoveryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    private class FakeTokenStore(context: Context) : SecureTokenStore(context) {
        override suspend fun getToken(): String? = null
        override suspend fun getProxyUsername(): String? = null
        override suspend fun getProxyPassword(): String? = null
        override suspend fun getAutomationSecret(): String? = null
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ListenerStateBus.update { ListenerDiagnostics() }
    }

    @After
    fun tearDown() {
        val jobs = createdViewModels.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        createdViewModels.clear()
        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (jobs.any { !it.isCompleted } && System.nanoTime() < deadlineNanos) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        ShadowLooper.idleMainLooper()
        ListenerStateBus.update { ListenerDiagnostics() }
        database.close()
    }

    private fun newViewModel(
        isNotificationAccessGranted: () -> Boolean,
        isBatteryUnrestrictedProvider: () -> Boolean,
        requestRebindAction: () -> Boolean,
        clockMs: () -> Long,
    ): MainViewModel {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(
                    container = newContainer(),
                    isNotificationAccessGranted = isNotificationAccessGranted,
                    isBatteryUnrestrictedProvider = isBatteryUnrestrictedProvider,
                    requestRebindAction = requestRebindAction,
                    clockMs = clockMs,
                ) as T
            }
        }
        val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    private fun newContainer(): AppContainer = AppContainer(
        context = context,
        database = database,
        tokenStore = FakeTokenStore(context),
        enqueueSyncOverride = {},
    )

    @Test
    fun `dontKillMyAppSlug maps known OEM manufacturers and aliases`() {
        assertEquals("samsung", ListenerRecoveryHelper.dontKillMyAppSlug("Samsung"))
        assertEquals("samsung", ListenerRecoveryHelper.dontKillMyAppSlug("  SAMSUNG  "))
        assertEquals("xiaomi", ListenerRecoveryHelper.dontKillMyAppSlug("Xiaomi"))
        assertEquals("xiaomi", ListenerRecoveryHelper.dontKillMyAppSlug("Redmi"))
        assertEquals("xiaomi", ListenerRecoveryHelper.dontKillMyAppSlug("POCO"))
        assertEquals("oneplus", ListenerRecoveryHelper.dontKillMyAppSlug("OnePlus"))
        assertEquals("huawei", ListenerRecoveryHelper.dontKillMyAppSlug("HUAWEI"))
        assertEquals("huawei", ListenerRecoveryHelper.dontKillMyAppSlug("HONOR"))
        assertEquals("oppo", ListenerRecoveryHelper.dontKillMyAppSlug("OPPO"))
        assertEquals("realme", ListenerRecoveryHelper.dontKillMyAppSlug("realme"))
        assertEquals("vivo", ListenerRecoveryHelper.dontKillMyAppSlug("vivo"))
        assertEquals("vivo", ListenerRecoveryHelper.dontKillMyAppSlug("iQOO"))
        assertEquals("nokia", ListenerRecoveryHelper.dontKillMyAppSlug("HMD Global"))
        assertEquals("motorola", ListenerRecoveryHelper.dontKillMyAppSlug("motorola"))
        assertEquals("lenovo", ListenerRecoveryHelper.dontKillMyAppSlug("Lenovo"))
        assertEquals("sony", ListenerRecoveryHelper.dontKillMyAppSlug("Sony"))
        assertEquals("asus", ListenerRecoveryHelper.dontKillMyAppSlug("asus"))
        assertEquals("nothing", ListenerRecoveryHelper.dontKillMyAppSlug("Nothing"))
        assertEquals("google", ListenerRecoveryHelper.dontKillMyAppSlug("Google"))
        assertEquals("tecno", ListenerRecoveryHelper.dontKillMyAppSlug("TECNO"))
        assertNull(ListenerRecoveryHelper.dontKillMyAppSlug("Fairphone"))
        assertNull(ListenerRecoveryHelper.dontKillMyAppSlug(""))
        assertNull(ListenerRecoveryHelper.dontKillMyAppSlug(null))
    }

    @Test
    fun `dontKillMyAppUrl appends slug for known OEM and falls back to root for unknown`() {
        assertEquals("https://dontkillmyapp.com/samsung", ListenerRecoveryHelper.dontKillMyAppUrl("Samsung"))
        assertEquals("https://dontkillmyapp.com/xiaomi", ListenerRecoveryHelper.dontKillMyAppUrl("Redmi"))
        assertEquals("https://dontkillmyapp.com/", ListenerRecoveryHelper.dontKillMyAppUrl("UnknownBrand"))
        assertEquals("https://dontkillmyapp.com/", ListenerRecoveryHelper.dontKillMyAppUrl(null))
    }

    @Test
    fun `formatProcessExitReason formats reason and manufacturer cleanly`() {
        assertEquals(
            "Background restriction on Samsung device",
            ListenerRecoveryHelper.formatProcessExitReason(
                reason = ApplicationExitInfo.REASON_OTHER,
                description = null,
                manufacturer = "samsung",
            ),
        )
        assertEquals(
            "Low memory on Xiaomi device",
            ListenerRecoveryHelper.formatProcessExitReason(
                reason = ApplicationExitInfo.REASON_LOW_MEMORY,
                description = null,
                manufacturer = "Xiaomi",
            ),
        )
        assertEquals(
            "Frozen in background",
            ListenerRecoveryHelper.formatProcessExitReason(
                reason = ApplicationExitInfo.REASON_FREEZER,
                description = null,
                manufacturer = "",
            ),
        )
    }

    @Test
    fun `MainViewModel recheckPermissions updates listenerGranted and batteryUnrestricted`() {
        var granted = false
        var batteryOk = false

        val vm = newViewModel(
            isNotificationAccessGranted = { granted },
            isBatteryUnrestrictedProvider = { batteryOk },
            requestRebindAction = { true },
            clockMs = { 1_000L },
        )

        assertFalse(vm.listenerGranted.value)
        assertFalse(vm.batteryUnrestricted.value)

        granted = true
        batteryOk = true
        vm.recheckPermissions()

        assertTrue(vm.listenerGranted.value)
        assertTrue(vm.batteryUnrestricted.value)
    }

    @Test
    fun `MainViewModel auto-rebind throttles within 30s cooldown and skips when bound or ungranted`() {
        var granted = false
        var nowMs = 10_000L
        var rebindCalls = 0

        val vm = newViewModel(
            isNotificationAccessGranted = { granted },
            isBatteryUnrestrictedProvider = { false },
            requestRebindAction = {
                rebindCalls += 1
                true
            },
            clockMs = { nowMs },
        )

        // Permission not granted -> no rebind
        vm.recheckPermissions()
        assertEquals(0, rebindCalls)

        // Permission granted & listener unbound -> triggers first rebind
        granted = true
        ListenerStateBus.update { it.copy(listenerBound = false) }
        vm.recheckPermissions()
        assertEquals(1, rebindCalls)

        // Within 30s cooldown -> suppressed
        nowMs += 15_000L
        vm.recheckPermissions()
        assertEquals(1, rebindCalls)

        // Still just under 30s cooldown -> suppressed
        nowMs += 14_999L
        vm.recheckPermissions()
        assertEquals(1, rebindCalls)

        // At 30s -> triggers again
        nowMs += 1L
        vm.recheckPermissions()
        assertEquals(2, rebindCalls)

        // Listener becomes bound -> does not rebind even after cooldown
        ListenerStateBus.update { it.copy(listenerBound = true) }
        nowMs += 60_000L
        vm.recheckPermissions()
        assertEquals(2, rebindCalls)
    }

    @Test
    fun `MainViewModel manual requestListenerRebind sets success and error banner feedback`() = runBlocking {
        var shouldSucceed = true
        var rebindCalls = 0
        val vm = newViewModel(
            isNotificationAccessGranted = { true },
            isBatteryUnrestrictedProvider = { false },
            requestRebindAction = {
                rebindCalls += 1
                shouldSucceed
            },
            clockMs = { 5_000L },
        )

        vm.requestListenerRebind()
        assertEquals(1, rebindCalls)
        val firstEvent = vm.activeFeedback.value
        assertNotNull(firstEvent)
        assertFalse(firstEvent!!.isError)
        assertTrue(firstEvent.message.contains("reconnect", ignoreCase = true))

        shouldSucceed = false
        vm.requestListenerRebind()
        assertEquals(2, rebindCalls)
        val secondEvent = vm.activeFeedback.value
        assertNotNull(secondEvent)
        assertTrue(secondEvent!!.isError)
        assertTrue(secondEvent.message.contains("Notification Access", ignoreCase = true))
    }
}
