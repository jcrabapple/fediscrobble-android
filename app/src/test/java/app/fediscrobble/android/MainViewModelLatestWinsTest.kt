package app.fediscrobble.android

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelLatestWinsTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(mainDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            @Volatile
            var currentToken: String? = "test-token-latest-wins"

            override suspend fun getToken(): String? = currentToken
            override suspend fun clearToken() {
                currentToken = null
            }

            override suspend fun getProxyUsername(): String? = null
            override suspend fun getProxyPassword(): String? = null
            override suspend fun getAutomationSecret(): String? = null
        }
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)

        val origin = server.url("/").toString().trimEnd('/')
        settingsRepository.saveConnectedAccount(
            origin = origin,
            username = "alice",
            handle = "@alice@example.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "$origin/@alice",
            instanceDomain = "example.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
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
        server.shutdown()
        database.close()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    private fun buildContainer(): AppContainer = AppContainer(
        context = context,
        database = database,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        api = api,
        enqueueSyncOverride = {},
    )

    private fun createViewModel(): MainViewModel {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(buildContainer()) as T
            }
        }
        val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    @Test
    fun `search scope switch and query clear cancel stale search responses and reset loading`() = runBlocking {
        val meSearchStarted = CountDownLatch(1)
        val releaseMeSearch = CountDownLatch(1)
        val clearSearchStarted = CountDownLatch(1)
        val releaseClearSearch = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/search") && path.contains("q=boards") && path.contains("scope=me") -> {
                        meSearchStarted.countDown()
                        releaseMeSearch.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"query":"boards","scope":"me","artists":[{"artist":"Stale Personal Match","plays":3}]}"""
                        )
                    }
                    path.contains("/api/v1/search") && path.contains("q=boards") && path.contains("scope=global") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"query":"boards","scope":"global","artists":[{"artist":"Boards of Canada","plays":99}]}"""
                        )
                    }
                    path.contains("/api/v1/search") && path.contains("q=burial") -> {
                        clearSearchStarted.countDown()
                        releaseClearSearch.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(500).setBody("""{"error":"stale search error"}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"query":"","scope":"me"}""")
                }
            }
        }

        val vm = createViewModel()
        vm.executeSearch("boards")
        assertTrue(meSearchStarted.await(5, TimeUnit.SECONDS))

        // Switch scope while personal search is still slow in flight.
        vm.setSearchScope("global")
        val settled = withTimeout(5_000) {
            vm.searchState.first { !it.loading && it.results?.scope == "global" }
        }
        assertEquals("Boards of Canada", settled.results?.artists?.firstOrNull()?.artist)

        // Release stale personal search and confirm it does not overwrite global results.
        releaseMeSearch.countDown()
        delay(200)
        assertEquals("global", vm.searchState.value.results?.scope)
        assertEquals("Boards of Canada", vm.searchState.value.results?.artists?.firstOrNull()?.artist)
        assertNull(vm.searchState.value.error)

        // Start a new slow search that will fail, then clear the query before it finishes.
        vm.executeSearch("burial")
        assertTrue(clearSearchStarted.await(5, TimeUnit.SECONDS))
        assertTrue(vm.searchState.value.loading)

        vm.updateSearchQuery("   ")
        assertFalse(vm.searchState.value.loading)
        assertNull(vm.searchState.value.results)
        assertNull(vm.searchState.value.error)

        releaseClearSearch.countDown()
        delay(200)
        assertFalse(vm.searchState.value.loading)
        assertNull(vm.searchState.value.results)
        assertNull(vm.searchState.value.error)
    }

    @Test
    fun `rapid pickRandom calls apply only the latest pick or error`() = runBlocking {
        val firstPickStarted = CountDownLatch(1)
        val releaseFirstPick = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/mobile/random") && path.contains("period=7d") -> {
                        firstPickStarted.countDown()
                        releaseFirstPick.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"type":"track","artist":"Stale Pick Artist","track":"Stale Track","plays":2}"""
                        )
                    }
                    path.contains("/api/v1/mobile/random") && path.contains("period=30d") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"type":"album","artist":"Radiohead","album":"Kid A","plays":18}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":"not found"}""")
                }
            }
        }

        val vm = createViewModel()
        vm.pickRandom(type = "track", period = "7d")
        assertTrue(firstPickStarted.await(5, TimeUnit.SECONDS))

        vm.pickRandom(type = "album", period = "30d")
        val settled = withTimeout(5_000) {
            vm.searchState.first { !it.randomLoading && it.randomPick?.artist == "Radiohead" }
        }
        assertEquals("Kid A", settled.randomPick?.album)
        assertNull(settled.randomError)

        releaseFirstPick.countDown()
        delay(200)
        assertEquals("Radiohead", vm.searchState.value.randomPick?.artist)
        assertEquals("Kid A", vm.searchState.value.randomPick?.album)
        assertNull(vm.searchState.value.randomError)
    }

    @Test
    fun `closing and reopening entity info cancels prior target metadata, tags, and errors`() = runBlocking {
        val entityAStarted = CountDownLatch(1)
        val releaseEntityA = CountDownLatch(1)
        val entityCStarted = CountDownLatch(1)
        val releaseEntityC = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/entities/artist/Artist%20A") -> {
                        entityAStarted.countDown()
                        releaseEntityA.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"entity_type":"artist","artist":"Artist A","stats":{"total_plays":5},"viewer_tags":["stale-tag"]}"""
                        )
                    }
                    path.contains("/api/v1/entities/artist/Artist%20B") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"entity_type":"artist","artist":"Artist B","stats":{"total_plays":42},"viewer_tags":["fresh-tag"]}"""
                        )
                    }
                    path.contains("/api/v1/entities/artist/Artist%20C") -> {
                        entityCStarted.countDown()
                        releaseEntityC.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(500).setBody("""{"error":"stale entity error"}""")
                    }
                    path.contains("/api/v1/mobile/tags") && path.contains("Artist+B") -> {
                        MockResponse().setResponseCode(200).setBody("""{"tags":["fresh-tag","ambient"],"visibility":"public"}""")
                    }
                    path.contains("/api/v1/mobile/tags") && path.contains("Artist+A") -> {
                        MockResponse().setResponseCode(200).setBody("""{"tags":["stale-tag"],"visibility":"private"}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"tags":[],"visibility":"public"}""")
                }
            }
        }

        val vm = createViewModel()
        val targetA = EntityLookupTarget(entityType = "artist", artist = "Artist A")
        val targetB = EntityLookupTarget(entityType = "artist", artist = "Artist B")
        val targetC = EntityLookupTarget(entityType = "artist", artist = "Artist C")

        vm.openEntityInfo(targetA)
        assertTrue(entityAStarted.await(5, TimeUnit.SECONDS))

        vm.closeEntityInfo()
        assertNull(vm.entityInfoState.value.target)
        assertFalse(vm.entityInfoState.value.loading)

        vm.openEntityInfo(targetB)
        val settledB = withTimeout(5_000) {
            vm.entityInfoState.first { !it.loading && it.info?.artist == "Artist B" }
        }
        assertEquals(listOf("fresh-tag", "ambient"), settledB.personalTags)
        assertNull(settledB.error)

        // Release slow Entity A response and verify it cannot overwrite Entity B.
        releaseEntityA.countDown()
        delay(200)
        assertEquals(targetB, vm.entityInfoState.value.target)
        assertEquals("Artist B", vm.entityInfoState.value.info?.artist)
        assertEquals(listOf("fresh-tag", "ambient"), vm.entityInfoState.value.personalTags)
        assertNull(vm.entityInfoState.value.error)

        // Open Entity C (slow error), close sheet, and verify error never writes into closed state.
        vm.openEntityInfo(targetC)
        assertTrue(entityCStarted.await(5, TimeUnit.SECONDS))
        vm.closeEntityInfo()
        releaseEntityC.countDown()
        delay(200)
        assertNull(vm.entityInfoState.value.target)
        assertNull(vm.entityInfoState.value.info)
        assertNull(vm.entityInfoState.value.error)
        assertFalse(vm.entityInfoState.value.loading)
    }

    @Test
    fun `friends feed, friend detail charts, and taste comparison enforce latest-wins and closeFriendDetail cancels both`() = runBlocking {
        val friendsCallCount = AtomicInteger(0)
        val firstFriendsStarted = CountDownLatch(1)
        val releaseFirstFriends = CountDownLatch(1)
        val friendAChartsStarted = CountDownLatch(1)
        val releaseFriendACharts = CountDownLatch(1)
        val compare7dStarted = CountDownLatch(1)
        val releaseCompare7d = CountDownLatch(1)
        val closeChartsStarted = CountDownLatch(1)
        val releaseCloseCharts = CountDownLatch(1)
        val closeCompareStarted = CountDownLatch(1)
        val releaseCloseCompare = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/mobile/friends") -> {
                        if (friendsCallCount.incrementAndGet() == 1) {
                            firstFriendsStarted.countDown()
                            releaseFirstFriends.await(10, TimeUnit.SECONDS)
                            MockResponse().setResponseCode(200).setBody(
                                """{"following":[{"followId":"old","state":"accepted","handle":"@stale@example.social","displayName":"Stale"}]}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"following":[{"followId":"new","state":"accepted","handle":"@fresh@example.social","displayName":"Fresh"}]}"""
                            )
                        }
                    }
                    path.contains("/neighbors") -> MockResponse().setResponseCode(200).setBody("""{"neighbors":[]}""")
                    path.contains("/actors/%40bob%40example.social/charts") -> {
                        friendAChartsStarted.countDown()
                        releaseFriendACharts.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Bob Stale Artist","playCount":5}]}"""
                        )
                    }
                    path.contains("/actors/%40carol%40example.social/charts") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Carol Artist","playCount":33}]}"""
                        )
                    }
                    path.contains("/actors/%40dave%40example.social/charts") -> {
                        closeChartsStarted.countDown()
                        releaseCloseCharts.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(500).setBody("""{"error":"stale friend chart error"}""")
                    }
                    path.contains("/api/v1/taste/compare") && path.contains("period=7d") -> {
                        compare7dStarted.countDown()
                        releaseCompare7d.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"7d","score":12,"label":"Low"}"""
                        )
                    }
                    path.contains("/api/v1/taste/compare") && path.contains("period=30d") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"30d","score":87,"label":"Super"}"""
                        )
                    }
                    path.contains("/api/v1/taste/compare") && path.contains("period=90d") -> {
                        closeCompareStarted.countDown()
                        releaseCloseCompare.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(500).setBody("""{"error":"stale compare error"}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val vm = createViewModel()
        val bob = FollowingActorDto(followId = "f1", handle = "@bob@example.social", displayName = "Bob", state = "accepted")
        val carol = FollowingActorDto(followId = "f2", handle = "@carol@example.social", displayName = "Carol", state = "accepted")
        val dave = FollowingActorDto(followId = "f3", handle = "@dave@example.social", displayName = "Dave", state = "accepted")

        // 1) Friends feed latest-wins
        vm.loadFriends()
        assertTrue(firstFriendsStarted.await(5, TimeUnit.SECONDS))
        vm.loadFriends()
        val settledFriends = withTimeout(5_000) {
            vm.friendsState.first { !it.loading && it.feed?.following?.firstOrNull()?.handle == "@fresh@example.social" }
        }
        assertEquals("Fresh", settledFriends.feed?.following?.firstOrNull()?.displayName)
        releaseFirstFriends.countDown()
        delay(200)
        assertEquals("@fresh@example.social", vm.friendsState.value.feed?.following?.firstOrNull()?.handle)

        // 2) Switching friends & taste comparison periods
        vm.openFriendDetail(bob)
        assertTrue(friendAChartsStarted.await(5, TimeUnit.SECONDS))
        vm.openFriendDetail(carol)
        val settledCarol = withTimeout(5_000) {
            vm.friendsState.first { !it.friendChartsLoading && it.friendCharts?.items?.firstOrNull()?.artistName == "Carol Artist" }
        }
        assertEquals(carol.handle, settledCarol.selectedFriend?.handle)

        vm.compareTasteWith(carol.handle, "7d")
        assertTrue(compare7dStarted.await(5, TimeUnit.SECONDS))
        vm.compareTasteWith(carol.handle, "30d")
        val settledCompare = withTimeout(5_000) {
            vm.friendsState.first { !it.compareLoading && it.comparison?.period == "30d" }
        }
        assertEquals(87, settledCompare.comparison?.score)

        releaseFriendACharts.countDown()
        releaseCompare7d.countDown()
        delay(200)
        assertEquals("Carol Artist", vm.friendsState.value.friendCharts?.items?.firstOrNull()?.artistName)
        assertEquals(87, vm.friendsState.value.comparison?.score)
        assertNull(vm.friendsState.value.friendChartsError)
        assertNull(vm.friendsState.value.compareError)

        // 3) closeFriendDetail cancels both friend charts and taste comparison and resets loading flags
        vm.openFriendDetail(dave)
        assertTrue(closeChartsStarted.await(5, TimeUnit.SECONDS))
        vm.compareTasteWith(dave.handle, "90d")
        assertTrue(closeCompareStarted.await(5, TimeUnit.SECONDS))
        assertTrue(vm.friendsState.value.friendChartsLoading)
        assertTrue(vm.friendsState.value.compareLoading)

        vm.closeFriendDetail()
        assertNull(vm.friendsState.value.selectedFriend)
        assertFalse(vm.friendsState.value.friendChartsLoading)
        assertFalse(vm.friendsState.value.compareLoading)
        assertNull(vm.friendsState.value.friendCharts)
        assertNull(vm.friendsState.value.comparison)

        releaseCloseCharts.countDown()
        releaseCloseCompare.countDown()
        delay(200)
        assertNull(vm.friendsState.value.selectedFriend)
        assertFalse(vm.friendsState.value.friendChartsLoading)
        assertFalse(vm.friendsState.value.compareLoading)
        assertNull(vm.friendsState.value.friendChartsError)
        assertNull(vm.friendsState.value.compareError)
    }

    @Test
    fun `signOut resets account state and cancels all in-flight search, random, entity, and friends reads`() = runBlocking {
        val searchStarted = CountDownLatch(1)
        val randomStarted = CountDownLatch(1)
        val entityStarted = CountDownLatch(1)
        val friendsStarted = CountDownLatch(1)
        val friendChartsStarted = CountDownLatch(1)
        val compareStarted = CountDownLatch(1)
        val releaseAll = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/search") -> {
                        searchStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"query":"aphex","scope":"me","artists":[{"artist":"Aphex Twin","plays":10}]}"""
                        )
                    }
                    path.contains("/api/v1/mobile/random") -> {
                        randomStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"type":"track","artist":"Aphex Twin","track":"Xtal","plays":5}"""
                        )
                    }
                    path.contains("/api/v1/entities/artist/") -> {
                        entityStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"entity_type":"artist","artist":"Aphex Twin","stats":{"total_plays":50}}"""
                        )
                    }
                    path.contains("/api/v1/mobile/friends") -> {
                        friendsStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"following":[{"followId":"f1","state":"accepted","handle":"@bob@example.social","displayName":"Bob"}]}"""
                        )
                    }
                    path.contains("/actors/%40bob%40example.social/charts") -> {
                        friendChartsStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Bob Artist","playCount":12}]}"""
                        )
                    }
                    path.contains("/api/v1/taste/compare") -> {
                        compareStarted.countDown()
                        releaseAll.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"30d","score":75,"label":"High"}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val vm = createViewModel()
        val bob = FollowingActorDto(followId = "f1", handle = "@bob@example.social", displayName = "Bob", state = "accepted")

        vm.executeSearch("aphex")
        vm.pickRandom(type = "track", period = "all")
        vm.openEntityInfo(EntityLookupTarget(entityType = "artist", artist = "Aphex Twin"))
        vm.loadFriends()
        vm.openFriendDetail(bob)
        vm.compareTasteWith(bob.handle, "30d")

        assertTrue(searchStarted.await(5, TimeUnit.SECONDS))
        assertTrue(randomStarted.await(5, TimeUnit.SECONDS))
        assertTrue(entityStarted.await(5, TimeUnit.SECONDS))
        assertTrue(friendsStarted.await(5, TimeUnit.SECONDS))
        assertTrue(friendChartsStarted.await(5, TimeUnit.SECONDS))
        assertTrue(compareStarted.await(5, TimeUnit.SECONDS))

        // Sign out triggers resetInMemoryAccountState(), which must cancel all latest-wins slots.
        vm.signOut()

        // Release all delayed responses and ensure none of them repopulate cleared states.
        releaseAll.countDown()
        delay(250)

        assertNull(vm.searchState.value.results)
        assertNull(vm.searchState.value.randomPick)
        assertNull(vm.searchState.value.error)
        assertNull(vm.searchState.value.randomError)
        assertFalse(vm.searchState.value.loading)
        assertFalse(vm.searchState.value.randomLoading)

        assertNull(vm.entityInfoState.value.target)
        assertNull(vm.entityInfoState.value.info)
        assertNull(vm.entityInfoState.value.error)
        assertFalse(vm.entityInfoState.value.loading)

        assertNull(vm.friendsState.value.feed)
        assertNull(vm.friendsState.value.selectedFriend)
        assertNull(vm.friendsState.value.friendCharts)
        assertNull(vm.friendsState.value.comparison)
        assertNull(vm.friendsState.value.error)
        assertNull(vm.friendsState.value.friendChartsError)
        assertNull(vm.friendsState.value.compareError)
        assertFalse(vm.friendsState.value.loading)
        assertFalse(vm.friendsState.value.friendChartsLoading)
        assertFalse(vm.friendsState.value.compareLoading)
    }
}
