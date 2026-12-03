package com.synrg.pierr.ui.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synrg.pierr.R
import com.synrg.pierr.core.AppGraph
import com.synrg.pierr.core.Strings
import com.synrg.pierr.core.res
import com.synrg.pierr.data.HeroItem
import com.synrg.pierr.data.MediaItem
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.tmdb.CacheOnly
import com.synrg.pierr.tmdb.HomeRowSpec
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import com.synrg.pierr.update.UpdateState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

@Immutable
data class HomeRow(val key: String, @StringRes val title: Int, val items: List<MediaItem>)

@Immutable
data class HomeState(
    val hero: List<HeroItem> = emptyList(),
    val rows: List<HomeRow?> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** How long the app has been open before Home shows the card about Pierr for Windows. */
private const val WINDOWS_CARD_DELAY_MS = 2 * 60_000L

class HomeViewModel(private val graph: AppGraph) : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state

    val continueWatching: StateFlow<List<ProgressEntry>> =
        graph.progress.continueWatching.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var loadJob: Job? = null

    /** Until an account is linked (or the offer is dismissed), home offers it: one login brings everything. */
    val offerStremio: StateFlow<Boolean> = graph.settings.state
        .map { it.stremioAuthKey == null && !it.stremioPromptDismissed }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun dismissStremioOffer() = graph.settings.update { it.copy(stremioPromptDismissed = true) }

    /** Something left part-way on another device (Pierr on the computer, Stremio): offered first. */
    val handoff: StateFlow<ProgressEntry?> = graph.progress.handoffs.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun dismissHandoff(entry: ProgressEntry) = graph.progress.dismissHandoff(entry.key)

    /** The update card, unless this version's offer was dismissed. */
    val update: StateFlow<UpdateState> = combine(graph.updater.state, graph.settings.state) { state, settings ->
        if (state is UpdateState.Available && state.release.version == settings.dismissedUpdate) UpdateState.Idle else state
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdateState.Idle)

    /** Set a while after the app opens, so the Windows card doesn't greet people at the door. */
    private val windowsDue = MutableStateFlow(false)

    /**
     * The card about Pierr for Windows: once, a couple of minutes into a visit, and only when Home
     * has no other card (an update, the Stremio offer) to show.
     */
    val offerWindows: StateFlow<Boolean> = combine(windowsDue, graph.settings.state, update) { due, settings, update ->
        due && !settings.windowsPromptDone && update is UpdateState.Idle &&
            (settings.stremioAuthKey != null || settings.stremioPromptDismissed)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun windowsPromptDone() = graph.settings.update { it.copy(windowsPromptDone = true) }

    init {
        load()
        viewModelScope.launch {
            delay(WINDOWS_CARD_DELAY_MS)
            windowsDue.value = true
        }
        viewModelScope.launch { graph.addons.seedDefaultsIfNeeded() }
        // Reload when the metadata language or the TMDB key (which picks the source) changes in Settings.
        viewModelScope.launch {
            graph.settings.state.map { it.language to it.tmdbKey }.distinctUntilChanged().drop(1).collect { load() }
        }
    }

    /**
     * Two passes: first whatever the HTTP disk cache has (even stale) so the screen is full on
     * the first frames, then the network. Rows are replaced only if their content changed.
     */
    fun load() {
        loadJob?.cancel()
        val defs = graph.meta.homeRows()
        _state.value = HomeState(rows = List(defs.size) { null })
        loadJob = viewModelScope.launch {
            withContext(CacheOnly) { loadPass(defs, fromCache = true) }
            loadPass(defs, fromCache = false)
            _state.update { it.copy(loading = false) }
        }
    }

    private suspend fun loadPass(defs: List<HomeRowSpec>, fromCache: Boolean) = supervisorScope {
        // The hero keeps what it already shows: swapping slides under the user's finger is jarring.
        if (!fromCache || _state.value.hero.isEmpty()) launch { loadHero(fromCache) }
        defs.forEachIndexed { index, def ->
            launch {
                runCatching { def.load() }
                    .onSuccess { items ->
                        val row = HomeRow(def.key, def.title.res, items.filter { it.posterPath != null })
                        _state.update { s ->
                            if (s.rows.getOrNull(index) == row) s
                            else s.copy(rows = s.rows.toMutableList().also { it[index] = row })
                        }
                    }
                    .onFailure { if (!fromCache) onError(it) }
            }
        }
    }

    private suspend fun loadHero(fromCache: Boolean) {
        val shown = _state.value.hero
        if (!fromCache && shown.isNotEmpty() && shown.all { it.logoPath != null }) return
        runCatching {
            val meta = graph.meta
            val trending = meta.trending().filter { it.backdropPath != null }.take(6)
            val genres = runCatching { meta.genreNames() }.getOrDefault(emptyMap())
            val withoutLogos = trending.map { item ->
                HeroItem(item, null, item.genres.ifEmpty { item.genreIds.mapNotNull(genres::get) }.take(2))
            }
            val logos = supervisorScope {
                trending.map { item -> async { runCatching { meta.logo(item.type, item.id) }.getOrNull() } }.awaitAll()
            }
            _state.update { s -> s.copy(hero = withoutLogos.mapIndexed { i, h -> h.copy(logoPath = logos[i]) }) }
        }.onFailure { if (!fromCache) onError(it) }
    }

    private fun onError(t: Throwable) {
        _state.update { if (it.error == null) it.copy(error = t.message ?: Strings.get(R.string.home_error_offline)) else it }
    }
}
