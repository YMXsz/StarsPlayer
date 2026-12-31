package mx.starsplayer.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.neoruaa.glasmio.core.GlasmioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MediaHubPagesTest {
    @get:Rule val compose = createComposeRule()
    private val emptyData = HubPagesData(HubCatalog(emptyList()), emptyList(), emptyList())
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun homeDisplaysTracksWhenCatalogArrivesAfterNavigationEntryIsCreated() {
        val feed = androidx.compose.runtime.mutableStateOf(emptyData)
        val scanned = androidx.compose.runtime.mutableStateOf(false)
        val song = DeviceSong(1L, "Home regression fixture", listOf("Test artist"), 42_000L, 10L, "Home regression album", 1L)
        compose.setContent {
            val page = androidx.compose.runtime.rememberUpdatedState(feed.value)
            val ready = androidx.compose.runtime.rememberUpdatedState(scanned.value)
            val motion = androidx.compose.runtime.remember {
                io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion("home")
            }
            val scroll = rememberLazyListState()
            GlasmioTheme {
                SongPageNavDisplay(listOf("home"), motion, swipeBackEnabled = false, onBack = {}) { route ->
                    androidx.navigation3.runtime.NavEntry(route) {
                        if (showMediaCatalogLoading(true, ready.value, page.value.catalog.songs.isNotEmpty())) {
                            RootTabLoadingContent(scroll, 0.dp, 0.dp)
                        } else {
                            HubHome(page.value, scroll, Modifier.fillMaxSize(), 0.dp, 0.dp,
                                hasPermission = true, onPermission = {}, onOpen = {}, onRecommendation = {}, onArtistStation = { _, _ -> })
                        }
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.hub_loading_music)).assertExists()
        compose.onNodeWithText(context.getString(R.string.no_songs_found)).assertDoesNotExist()
        compose.runOnIdle {
            feed.value = emptyData.copy(catalog = HubCatalog(listOf(song)))
            scanned.value = true
        }
        compose.onNodeWithText(context.getString(R.string.home_featured_for_you)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.hub_home_albums)).assertExists()
        compose.onNodeWithText(song.album).assertExists()
        compose.onNodeWithText(context.getString(R.string.hub_loading_music)).assertDoesNotExist()
    }

    @Test fun emptyRecentlyPlayedSectionStaysHidden() {
        val track = DeviceSong(1L, "Home fixture", listOf("Artist"), 42_000L, 10L, "Album", 1L)
        val data = emptyData.copy(catalog = HubCatalog(listOf(track)))
        compose.setContent {
            GlasmioTheme {
                HubHome(data, rememberLazyListState(), Modifier.fillMaxSize(), 0.dp, 0.dp,
                    hasPermission = true, onPermission = {}, onOpen = {}, onRecommendation = {}, onArtistStation = { _, _ -> })
            }
        }
        compose.onNodeWithText(context.getString(R.string.home_featured_for_you)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.hub_home_albums)).assertExists()
        compose.onNodeWithText(context.getString(R.string.hub_recently_played)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.hub_no_recent)).assertDoesNotExist()
    }

    @Test fun recentShelfShowsTheNewSongFirstWhenAtTheStart() {
        val first = DeviceSong(1L, "First recent song", listOf("Artist"), 42_000L, 10L, "Album", 1L)
        val newer = first.copy(id = 2L, title = "New recent song")
        val tracks = androidx.compose.runtime.mutableStateOf(listOf(first))
        lateinit var row: LazyListState
        compose.setContent {
            row = rememberLazyListState()
            GlasmioTheme {
                HubTrackShelf(tracks.value, compact = true, modifier = Modifier.width(190.dp),
                    recentState = row, onPlay = {})
            }
        }
        var oldOffset = Int.MIN_VALUE
        compose.runOnIdle {
            oldOffset = row.layoutInfo.visibleItemsInfo.single().offset
            tracks.value = listOf(newer, first)
        }
        compose.runOnIdle {
            assertEquals(0, row.firstVisibleItemIndex)
            assertEquals(newer.id, row.layoutInfo.visibleItemsInfo.first { it.index == 0 }.key)
            assertEquals(oldOffset, row.layoutInfo.visibleItemsInfo.first { it.index == 0 }.offset)
            assertEquals(false, row.canScrollBackward)
        }
    }
    @Test fun searchTilesOpenLocalGenres() {
        var route: String? = null
        val track = DeviceSong(1L, "Fixture", listOf("Artist"), 0L, 0L, "", genre = "Dream Pop")
        val data = emptyData.copy(catalog = HubCatalog(listOf(track)))
        compose.setContent {
            GlasmioTheme {
                SearchLandingFixture(data, onActivate = {}, onOpen = { route = it })
            }
        }
        compose.onNodeWithText("Dream Pop").performClick()
        compose.onNodeWithText(context.getString(R.string.library_artists)).assertDoesNotExist()
        compose.runOnIdle { assertEquals("hubGenre:dream pop", route) }
    }

    @Test fun browseUsesMediaLibraryKicker() {
        compose.setContent {
            GlasmioTheme {
                HubBrowse(emptyData, BrowseDiscovery.Empty, rememberLazyListState(), rememberLazyListState(),
                    rememberLazyListState(), Modifier.fillMaxSize(), 0.dp, 0.dp,
                    hasPermission = true, onPermission = {}, onOpen = {}, onPlay = { _, _ -> }, catalogPending = false,
                    row = { _, _, _ -> })
            }
        }
        compose.onAllNodesWithText(context.getString(R.string.hub_media_library))[0].assertExists()
    }

    @Test fun searchBoxOpensFocusedSearchRatherThanFilteringTheGrid() {
        var opened = false
        compose.setContent {
            GlasmioTheme {
                SearchLandingFixture(emptyData, onActivate = { opened = true }, onOpen = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.hub_search_all_hint)).performClick()
        compose.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun focusedSearchUsesTheAppNameAndOffersLibraryScope() {
        var scope: Boolean? = null
        compose.setContent {
            GlasmioTheme {
                HubActiveSearch(query = "", onQuery = {}, inLibrary = false, onScope = { scope = it },
                    recent = emptyList(), onRemember = {}, onClearRecent = {}, results = HubSearchResults(emptyList(), emptyList()),
                    scanningLyrics = false, onOpenGroup = {}, keywordSuggestions = emptyList(), awaitingKeywordSuggestions = false,
                    list = rememberLazyListState(), recentList = rememberLazyListState(),
                    landingBackdrop = rememberLayerBackdrop(), landingMaterial = { 0f }, focusRequest = null,
                    hasPermission = true, onPermission = {}, onClose = {},
                    modifier = Modifier.fillMaxSize(), row = { _, _, _ -> })
            }
        }
        compose.onNodeWithText("Stars Player").assertExists()
        compose.onNodeWithText(context.getString(R.string.hub_no_search_history)).assertExists()
        compose.onNodeWithText(context.getString(R.string.tab_library)).performClick()
        compose.runOnIdle { assertEquals(true, scope) }
    }

    @Test fun searchResultMoreDismissesInputWithoutChangingSearch() {
        assertSearchMoreDismissesInput("song")
    }

    @Test fun recentSearchSongMoreDismissesInputWithoutChangingSearch() {
        assertSearchMoreDismissesInput("")
    }

    private fun assertSearchMoreDismissesInput(query: String) {
        val song = DeviceSong(1L, "More regression song", listOf("Artist"), 42_000L, 10L, "Album")
        val hit = HubSearchHit.Song(song, null)
        val focusRequest = androidx.compose.runtime.mutableStateOf<Int?>(1)
        val list = LazyListState()
        val recentList = LazyListState()
        var remembered = false
        var closed = false
        var queryChanged = false
        var submitted = false
        compose.setContent {
            GlasmioTheme {
                HubActiveSearch(query = query, onQuery = { queryChanged = true },
                    inLibrary = false, onScope = {},
                    recent = listOf(hit), onRemember = { remembered = true }, onClearRecent = {},
                    results = HubSearchResults(listOf(hit), emptyList()),
                    scanningLyrics = false, onOpenGroup = {}, keywordSuggestions = emptyList(),
                    awaitingKeywordSuggestions = false,
                    list = list, recentList = recentList,
                    landingBackdrop = rememberLayerBackdrop(), landingMaterial = { 0f },
                    focusRequest = focusRequest.value, onFocusConsumed = { focusRequest.value = null },
                    submitted = false, onSubmitted = { submitted = true },
                    hasPermission = true, onPermission = {}, onClose = { closed = true },
                    modifier = Modifier.fillMaxSize(), row = { entry, _, dismissInput ->
                        BasicText(entry.track.title, Modifier.clickable(onClick = dismissInput).padding(18.dp))
                    })
            }
        }
        compose.onNodeWithTag("active-search-input").assertIsFocused()
        compose.onNodeWithText(song.title).performClick()
        compose.onNodeWithTag("active-search-input").assertIsNotFocused()
        compose.onNodeWithText(song.title).assertExists()
        compose.runOnIdle {
            assertEquals(false, remembered)
            assertEquals(false, closed)
            assertEquals(false, queryChanged)
            assertEquals(false, submitted)
            assertEquals(null, focusRequest.value)
        }
    }
}

@Composable
private fun SearchLandingFixture(data: HubPagesData, onActivate: () -> Unit, onOpen: (String) -> Unit) {
    val list = rememberLazyListState()
    val density = LocalDensity.current
    val sidebarOpticalBackdrop = rememberLayerBackdrop()
    HubSearch(data, list, Modifier.fillMaxSize(), 0.dp, 0.dp,
        hasPermission = true, onPermission = {}, onActivate = onActivate, onOpen = onOpen,
        backdrop = rememberLayerBackdrop(), motion = remember(sidebarOpticalBackdrop) { SearchLandingMotion(sidebarOpticalBackdrop) },
        headingMotion = rememberRootHeaderMotion(list, 0.dp, density), pull = { 0f })
}