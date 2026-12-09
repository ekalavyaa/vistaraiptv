package com.vistara.iptv

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vistara.iptv.playlist.RefreshPolicy
import com.vistara.iptv.ui.FreshnessUi
import kotlinx.coroutines.delay
import com.vistara.iptv.ui.AppTheme
import com.vistara.iptv.health.HealthSummary
import com.vistara.iptv.ui.ChannelListScreen
import com.vistara.iptv.ui.HealthUi
import com.vistara.iptv.ui.PlayerScreen
import com.vistara.iptv.ui.SourcesUi

class MainActivity : ComponentActivity() {

    private val viewModel: ChannelsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate: swaps the splash theme for Theme.VistaraTV.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            AppTheme {
                val list by viewModel.list.collectAsStateWithLifecycle()
                val rows by viewModel.rows.collectAsStateWithLifecycle()
                val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
                val query by viewModel.query.collectAsStateWithLifecycle()
                val tab by viewModel.tab.collectAsStateWithLifecycle()
                val favorites by viewModel.favorites.collectAsStateWithLifecycle()
                val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
                val health by viewModel.health.collectAsStateWithLifecycle()
                val brokenCount by viewModel.brokenCount.collectAsStateWithLifecycle()
                val showBroken by viewModel.showBroken.collectAsStateWithLifecycle()
                val progress by viewModel.checkProgress.collectAsStateWithLifecycle()
                val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
                val selected by viewModel.selected.collectAsStateWithLifecycle()
                val checkedAt by viewModel.checkedAt.collectAsStateWithLifecycle()
                val sources by viewModel.sources.collectAsStateWithLifecycle()
                val selectedSourceId by viewModel.selectedSourceId.collectAsStateWithLifecycle()
                val aspectMode by viewModel.aspectMode.collectAsStateWithLifecycle()
                val zapPosition by viewModel.zapPosition.collectAsStateWithLifecycle()
                val canRecall by viewModel.canRecall.collectAsStateWithLifecycle()

                val hideInsecure by viewModel.hideInsecure.collectAsStateWithLifecycle()
                val insecureCount by viewModel.insecureCount.collectAsStateWithLifecycle()

                val sourcesUi = SourcesUi(
                    sources = sources,
                    selectedId = selectedSourceId,
                    onSelect = viewModel::selectSource,
                    onAdd = viewModel::addSource,
                    onRemove = viewModel::removeSource,
                    hideInsecure = hideInsecure,
                    insecureCount = insecureCount,
                    onHideInsecureChange = viewModel::setHideInsecure,
                )

                val healthUi = HealthUi(
                    health = health,
                    brokenCount = brokenCount,
                    showBroken = showBroken,
                    onShowBrokenChange = viewModel::setShowBroken,
                    progress = progress,
                    refreshing = refreshing,
                )

                // Hoisted so scroll position survives while the player is shown.
                val gridState = rememberLazyGridState()

                // While the app is on screen: check once on return, then every 15 minutes. The loop
                // is tied to the STARTED state, so nothing runs in the background.
                val lifecycleOwner = LocalLifecycleOwner.current
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (true) {
                            viewModel.autoRefreshIfStale()
                            delay(RefreshPolicy.CHECK_INTERVAL_MS)
                        }
                    }
                }

                // Remembered so the list can put TV focus back on the channel that was playing.
                var lastPlayedKey by remember { mutableStateOf<String?>(null) }
                selected?.let { lastPlayedKey = it.id + "|" + it.streamUrl }

                Box(Modifier.fillMaxSize()) {
                    val channel = selected
                    if (channel == null) {
                        ChannelListScreen(
                            state = list,
                            rows = rows,
                            totalCount = totalCount,
                            query = query,
                            onQueryChange = viewModel::setQuery,
                            tab = tab,
                            onTabChange = viewModel::setTab,
                            favoriteCount = favoriteCount,
                            healthUi = healthUi,
                            sourcesUi = sourcesUi,
                            freshness = FreshnessUi(checkedAt),
                            gridState = gridState,
                            onChannelClick = viewModel::play,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onRefresh = viewModel::refresh,
                            restoreKey = lastPlayedKey,
                        )
                    } else {
                        // The list is not composed here, so D-pad focus cannot
                        // leak into an invisible list behind the player.
                        BackHandler(onBack = viewModel::closePlayer)
                        // Order once per channel so the URL list does not reshuffle mid-playback.
                        val urls = remember(channel.favoriteKey) {
                            HealthSummary.orderUrls(channel.allUrls, health)
                        }
                        PlayerScreen(
                            channel = channel,
                            urls = urls,
                            isFavorite = channel.favoriteKey in favorites,
                            onToggleFavorite = { viewModel.toggleFavorite(channel) },
                            onPlaybackResult = viewModel::reportPlayback,
                            aspectMode = aspectMode,
                            onCycleAspect = viewModel::cycleAspectMode,
                            zapPosition = zapPosition,
                            canRecall = canRecall,
                            onZap = viewModel::zap,
                            onRecall = viewModel::recallLast,
                            onBack = viewModel::closePlayer,
                        )
                    }
                }
            }
        }
    }
}
