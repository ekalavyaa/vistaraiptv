package com.vistara.iptv

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vistara.iptv.favorites.FavoritesStore
import com.vistara.iptv.health.ChannelHealth
import com.vistara.iptv.health.HealthProgress
import com.vistara.iptv.health.HealthRepository
import com.vistara.iptv.health.HealthStatus
import com.vistara.iptv.health.HealthSummary
import com.vistara.iptv.health.ProbeResult
import com.vistara.iptv.model.Channel
import com.vistara.iptv.playlist.ChannelFilter
import com.vistara.iptv.playlist.FetchResult
import com.vistara.iptv.playlist.HomeTab
import com.vistara.iptv.playlist.PlaylistRepository
import com.vistara.iptv.playlist.RefreshPolicy
import com.vistara.iptv.playlist.SecurityPolicy
import com.vistara.iptv.settings.AspectMode
import com.vistara.iptv.settings.SettingsStore
import com.vistara.iptv.source.Source
import com.vistara.iptv.source.SourceStore
import com.vistara.iptv.source.SourceValidation
import com.vistara.iptv.source.SourceValidator
import com.vistara.iptv.source.Sources
import com.vistara.iptv.ui.ChannelRow
import com.vistara.iptv.zap.RecallTracker
import com.vistara.iptv.zap.ZapDirection
import com.vistara.iptv.zap.ZapLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

sealed interface ListState {
    data object Loading : ListState
    data class Error(val message: String) : ListState

    /** [notice] is set when the list is a saved copy because the refresh failed. */
    data class Loaded(val channels: List<Channel>, val notice: String? = null) : ListState
}

private const val HEALTH_RETENTION_MS = 30L * 24 * 60 * 60_000

class ChannelsViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = PlaylistRepository(app.filesDir)
    private val favoritesStore = FavoritesStore(app)
    private val healthRepository = HealthRepository(app)
    private val sourceStore = SourceStore(app)
    private val settingsStore = SettingsStore(app)

    private val _customSources = MutableStateFlow(sourceStore.loadCustom())

    /** Built-in sources first, then the user's own. */
    val sources: StateFlow<List<Source>> =
        combine(_customSources) { (custom) -> Sources.builtIn + custom }
            .stateIn(viewModelScope, SharingStarted.Eagerly, Sources.builtIn + _customSources.value)

    private val _selectedSourceId = MutableStateFlow(
        (Sources.builtIn + _customSources.value).firstOrNull { it.id == sourceStore.selectedId() }?.id
            ?: Sources.DEFAULT_ID,
    )
    val selectedSourceId: StateFlow<String> = _selectedSourceId.asStateFlow()

    private val _aspectMode = MutableStateFlow(settingsStore.loadAspectMode())
    val aspectMode: StateFlow<AspectMode> = _aspectMode.asStateFlow()

    private val _list = MutableStateFlow<ListState>(ListState.Loading)
    val list: StateFlow<ListState> = _list.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _tab = MutableStateFlow(HomeTab.ALL)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val _favorites = MutableStateFlow(favoritesStore.load())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _showBroken = MutableStateFlow(false)
    val showBroken: StateFlow<Boolean> = _showBroken.asStateFlow()

    private val _hideInsecure = MutableStateFlow(settingsStore.loadHideInsecure())
    val hideInsecure: StateFlow<Boolean> = _hideInsecure.asStateFlow()

    /** The list as the user sees it: with "hide insecure" on, only https streams remain. */
    private val visibleList: Flow<ListState> =
        combine(_list, _hideInsecure) { list, hide ->
            if (hide && list is ListState.Loaded) list.copy(channels = SecurityPolicy.secureOnly(list.channels)) else list
        }.flowOn(Dispatchers.Default)

    /** Channels the switch hides right now, for its label. */
    val insecureCount: StateFlow<Int> =
        _list.map { if (it is ListState.Loaded) SecurityPolicy.countHidden(it.channels) else 0 }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setHideInsecure(value: Boolean) {
        _hideInsecure.value = value
        settingsStore.saveHideInsecure(value)
    }

    val health: StateFlow<Map<String, ChannelHealth>> = healthRepository.health
    val checkProgress: StateFlow<HealthProgress?> = healthRepository.progress

    /**
     * Rows for the grid: channels after search, tab and health filter, each with its health status
     * and favorite flag already worked out, all off the main thread. Cards then only compare plain
     * values, so a health update redraws just the cards whose own status changed.
     */
    val rows: StateFlow<List<ChannelRow>> =
        combine(visibleList, _query, _tab, _favorites, healthRepository.health, _showBroken) { values ->
            val list = values[0] as ListState
            @Suppress("UNCHECKED_CAST")
            if (list is ListState.Loaded) {
                val favorites = values[3] as Set<String>
                val health = values[4] as Map<String, ChannelHealth>
                ChannelFilter.apply(
                    channels = list.channels,
                    query = values[1] as String,
                    tab = values[2] as HomeTab,
                    favorites = favorites,
                    health = health,
                    showBroken = values[5] as Boolean,
                ).map { channel ->
                    ChannelRow(
                        channel = channel,
                        status = HealthSummary.of(channel, health),
                        isFavorite = channel.favoriteKey in favorites,
                    )
                }
            } else {
                emptyList()
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All channels in the loaded playlist, before any filter, for the "N channels" label. */
    val totalCount: StateFlow<Int> =
        visibleList.map { if (it is ListState.Loaded) it.channels.size else 0 }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Favorites that exist in the loaded playlist, for the tab badge. */
    val favoriteCount: StateFlow<Int> =
        combine(visibleList, _favorites) { list, favorites ->
            if (list is ListState.Loaded) ChannelFilter.countFavorites(list.channels, favorites) else 0
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Channels hidden because every stream is dead; drives the "Show broken" toggle. */
    val brokenCount: StateFlow<Int> =
        combine(visibleList, healthRepository.health) { list, health ->
            if (list is ListState.Loaded) ChannelFilter.countBroken(list.channels, health) else 0
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _selected = MutableStateFlow<Channel?>(null)
    val selected: StateFlow<Channel?> = _selected.asStateFlow()

    private var refreshJob: Job? = null
    private var healthJob: Job? = null

    /** When the shown playlist was last confirmed current; null until known. Drives the age label. */
    private val _checkedAt = MutableStateFlow<Long?>(null)
    val checkedAt: StateFlow<Long?> = _checkedAt.asStateFlow()

    private var lastFailureAt: Long? = null

    init {
        viewModelScope.launch(Dispatchers.Default) { healthRepository.pruneOlderThan(HEALTH_RETENTION_MS) }
        refresh()
    }

    private fun currentSource(): Source =
        sources.value.firstOrNull { it.id == _selectedSourceId.value } ?: Sources.builtIn.first()

    /** User pressed refresh, or the source changed. Failures are shown. */
    fun refresh() = runRefresh(manual = true)

    /**
     * Called when the app returns to the foreground and every few minutes while it is open.
     * Refreshes only if the saved copy is stale, never mid-playback, and fails silently.
     */
    fun autoRefreshIfStale() {
        val now = System.currentTimeMillis()
        if (RefreshPolicy.shouldAutoRefresh(
                checkedAt = _checkedAt.value,
                now = now,
                refreshing = _refreshing.value,
                playing = _selected.value != null,
                lastFailureAt = lastFailureAt,
            )
        ) {
            runRefresh(manual = false)
        }
    }

    /** Shows the saved list immediately if there is one, then checks the network. */
    private fun runRefresh(manual: Boolean) {
        val source = currentSource()
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _refreshing.value = true
            try {
                if (_list.value !is ListState.Loaded) {
                    val cached = repository.loadCached(source.id)
                    if (cached != null) {
                        _list.value = ListState.Loaded(cached.channels)
                        _checkedAt.value = cached.checkedAt
                        startHealthCheck(cached.channels)
                    } else {
                        _list.value = ListState.Loading
                        _checkedAt.value = null
                    }
                }

                try {
                    val result = repository.fetch(source.id, source.url)
                    when (result) {
                        is FetchResult.Updated -> {
                            _list.value = ListState.Loaded(result.channels)
                            startHealthCheck(result.channels)
                        }
                        is FetchResult.NotModified -> {
                            // Same playlist, so keep the list as is and drop any old failure banner.
                            val shown = _list.value
                            if (shown is ListState.Loaded) {
                                _list.value = shown.copy(notice = null)
                                // Health results expire on their own clock, so re-check them anyway.
                                startHealthCheck(shown.channels)
                            }
                        }
                    }
                    _checkedAt.value = result.checkedAt
                    lastFailureAt = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastFailureAt = System.currentTimeMillis()
                    val shown = _list.value
                    when {
                        // Automatic checks stay quiet; the age label already says the copy is old.
                        !manual && shown is ListState.Loaded -> Unit
                        shown is ListState.Loaded ->
                            _list.value = shown.copy(
                                notice = "Could not refresh (${e.message ?: e.javaClass.simpleName}). Showing saved list.",
                            )
                        else -> _list.value = ListState.Error(e.message ?: e.javaClass.simpleName)
                    }
                }
            } finally {
                _refreshing.value = false
            }
        }
    }

    private fun startHealthCheck(channels: List<Channel>) {
        healthJob?.cancel()
        healthJob = viewModelScope.launch(Dispatchers.Default) {
            val favorites = _favorites.value
            val usable = if (_hideInsecure.value) SecurityPolicy.secureOnly(channels) else channels
            val ordered = usable.sortedBy { if (it.favoriteKey in favorites) 0 else 1 }
            healthRepository.checkAll(ordered.flatMap { it.targets }.distinctBy { it.url })
        }
    }

    // ---- Sources ----

    fun selectSource(id: String) {
        if (id == _selectedSourceId.value || sources.value.none { it.id == id }) return
        refreshJob?.cancel()
        healthJob?.cancel()
        _selectedSourceId.value = id
        sourceStore.saveSelectedId(id)
        // A different playlist: drop the old list and search so nothing stale is shown, and forget
        // the old source's age and failure pause so it cannot suppress or fake this source's refresh.
        _list.value = ListState.Loading
        _checkedAt.value = null
        lastFailureAt = null
        _query.value = ""
        refresh()
    }

    /** Adds a custom source and switches to it. Returns an error message, or null on success. */
    fun addSource(name: String, url: String): String? {
        return when (val result = SourceValidator.validate(name, url, sources.value)) {
            is SourceValidation.Invalid -> result.message
            is SourceValidation.Valid -> {
                _customSources.update { it + result.source }
                sourceStore.saveCustom(_customSources.value)
                selectSource(result.source.id)
                null
            }
        }
    }

    fun removeSource(id: String) {
        val source = _customSources.value.firstOrNull { it.id == id } ?: return
        _customSources.update { list -> list.filter { it.id != id } }
        sourceStore.saveCustom(_customSources.value)
        viewModelScope.launch(Dispatchers.IO) { repository.deleteCache(source.id) }
        if (_selectedSourceId.value == id) selectSource(Sources.DEFAULT_ID)
    }

    // ---- Settings ----

    fun cycleAspectMode() = setAspectMode(_aspectMode.value.next())

    fun setAspectMode(mode: AspectMode) {
        _aspectMode.value = mode
        settingsStore.saveAspectMode(mode)
    }

    // ---- Browsing ----

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setTab(value: HomeTab) {
        _tab.value = value
    }

    fun setShowBroken(value: Boolean) {
        _showBroken.value = value
    }

    fun toggleFavorite(channel: Channel) {
        val key = channel.favoriteKey
        val updated = _favorites.updateAndGet { if (key in it) it - key else it + key }
        favoritesStore.save(updated)
    }

    /** Real playback outcome for one stream URL; feeds the same health record as the probes. */
    fun reportPlayback(url: String, result: ProbeResult) {
        viewModelScope.launch { healthRepository.recordPlayback(url, result) }
    }

    // ---- Playing and zapping ----

    /**
     * The channels shown when playback started, in order. A snapshot, so a health update while you
     * watch cannot reshuffle the list or drop the channel you are on. Zapping stays within it, so
     * starting from Favorites or from a search keeps you in that list.
     */
    private var zapChannels: List<Channel> = emptyList()
    private val recall = RecallTracker<Channel> { it.favoriteKey }

    private val _zapPosition = MutableStateFlow<ZapPosition?>(null)

    /** "12 / 84" for the player's top bar; null when there is nothing to zap to. */
    val zapPosition: StateFlow<ZapPosition?> = _zapPosition.asStateFlow()

    private val _canRecall = MutableStateFlow(false)
    val canRecall: StateFlow<Boolean> = _canRecall.asStateFlow()

    /** Tap on a card. Snapshots what is currently shown as the zap list. */
    fun play(channel: Channel) {
        zapChannels = rows.value.map { it.channel }.ifEmpty { listOf(channel) }
        startPlaying(channel)
    }

    fun zap(direction: ZapDirection) {
        val current = _selected.value ?: return
        val health = healthRepository.health.value
        val target = ZapLogic.target(
            keys = zapChannels.map { it.favoriteKey },
            currentKey = current.favoriteKey,
            direction = direction,
            // Skip channels whose every stream is dead, judged now rather than when the list was built.
            skip = { key ->
                zapChannels.firstOrNull { it.favoriteKey == key }
                    ?.let { HealthSummary.of(it, health) == HealthStatus.DEAD } == true
            },
        ) ?: return
        zapChannels.firstOrNull { it.favoriteKey == target }?.let(::startPlaying)
    }

    /** Back to the channel watched before this one; calling again swaps back. */
    fun recallLast() {
        recall.recall()?.let(::startPlaying)
    }

    private fun startPlaying(channel: Channel) {
        recall.played(channel)
        _canRecall.value = recall.canRecall
        _selected.value = channel
        val keys = zapChannels.map { it.favoriteKey }
        val index = keys.indexOf(channel.favoriteKey)
        _zapPosition.value = if (index >= 0 && keys.size > 1) ZapPosition(index + 1, keys.size) else null
    }

    fun closePlayer() {
        _selected.value = null
        _zapPosition.value = null
        // Forget the history: "last channel" should not reach back into a previous viewing session.
        recall.clear()
        _canRecall.value = false
        zapChannels = emptyList()
    }
}

data class ZapPosition(val index: Int, val total: Int)
