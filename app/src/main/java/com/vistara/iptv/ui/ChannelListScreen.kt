package com.vistara.iptv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.vistara.iptv.ListState
import com.vistara.iptv.health.ChannelHealth
import com.vistara.iptv.health.HealthProgress
import com.vistara.iptv.health.HealthStatus
import com.vistara.iptv.model.Channel
import com.vistara.iptv.playlist.HomeTab
import com.vistara.iptv.playlist.RefreshPolicy
import com.vistara.iptv.source.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Reliability info shown on the list: stream health, broken-channel toggle, check progress. */
data class HealthUi(
    val health: Map<String, ChannelHealth>,
    val brokenCount: Int,
    val showBroken: Boolean,
    val onShowBrokenChange: (Boolean) -> Unit,
    val progress: HealthProgress?,
    val refreshing: Boolean,
)

/** When the shown playlist was last confirmed current. The screen keeps its own clock for the age. */
data class FreshnessUi(val checkedAt: Long?)

/** Source dropdown state and actions. */
data class SourcesUi(
    val sources: List<Source>,
    val selectedId: String,
    val onSelect: (String) -> Unit,
    val onAdd: (name: String, url: String) -> String?,
    val onRemove: (String) -> Unit,
    val hideInsecure: Boolean,
    val insecureCount: Int,
    val onHideInsecureChange: (Boolean) -> Unit,
)

/** Height below which the screen is treated as landscape-short and the header is compacted. */
private const val COMPACT_HEIGHT_DP = 480

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelListScreen(
    state: ListState,
    rows: List<ChannelRow>,
    totalCount: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    tab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    favoriteCount: Int,
    healthUi: HealthUi,
    sourcesUi: SourcesUi,
    freshness: FreshnessUi,
    gridState: LazyGridState,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onRefresh: () -> Unit,
    restoreKey: String? = null,
) {
    // New search, tab or source starts from the top of the results.
    LaunchedEffect(query, tab, sourcesUi.selectedId) { gridState.scrollToItem(0) }

    var showAdd by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<Source?>(null) }
    if (showAdd) AddSourceDialog(onDismiss = { showAdd = false }, onAdd = sourcesUi.onAdd)
    pendingRemove?.let { source ->
        RemoveSourceDialog(
            source = source,
            onConfirm = { sourcesUi.onRemove(source.id) },
            onDismiss = { pendingRemove = null },
        )
    }

    val config = LocalConfiguration.current
    val screenWidthDp = config.screenWidthDp
    val compact = config.screenHeightDp < COMPACT_HEIGHT_DP
    val insets = ScreenLayout.contentInsets(screenWidthDp, isTelevision())
    val scope = rememberCoroutineScope()
    val tv = isTelevision()

    // TV: a remote has no pointer, so put focus on a card as soon as the list shows. After the
    // player closes, return to the channel that was playing.
    val cardFocus = remember { FocusRequester() }
    val focusIndex = if (tv && state is ListState.Loaded) {
        ListFocus.targetIndex(rows.map { it.key }, restoreKey)
    } else {
        null
    }
    val focusKey = focusIndex?.let { rows[it].key }
    val headerItems = 2 + if ((state as? ListState.Loaded)?.notice != null) 1 else 0
    var focusHandled by remember { mutableStateOf(false) }
    LaunchedEffect(focusKey != null) {
        if (focusIndex != null && !focusHandled) {
            focusHandled = true
            gridState.scrollToItem(headerItems + focusIndex)
            // The card exists only after the scroll has laid it out.
            withFrameNanos { }
            runCatching { cardFocus.requestFocus() }
        }
    }

    // Stable callbacks: new lambdas per card would stop Compose skipping unchanged cards.
    val onClick = remember(onChannelClick) { onChannelClick }
    val onFavorite = remember(onToggleFavorite) { onToggleFavorite }

    // Read the clock when the check time changes and every 30 s, so "5 min ago" stays true.
    val now by produceState(System.currentTimeMillis(), freshness.checkedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000)
        }
    }

    val subtitle = when {
        state is ListState.Loaded -> buildString {
            append("$totalCount channels")
            if (rows.size != totalCount) append("  •  ${rows.size} shown")
            healthUi.progress?.let { append("  •  checking ${it.done}/${it.total}") }
            append("  •  ")
            append(RefreshPolicy.describeAge(freshness.checkedAt, now))
        }
        state == ListState.Loading -> "Loading channels..."
        else -> "Offline"
    }

    val sourcePicker: @Composable () -> Unit = {
        SourcePicker(
            sources = sourcesUi.sources,
            selectedId = sourcesUi.selectedId,
            onSelect = sourcesUi.onSelect,
            onAddRequest = { showAdd = true },
            onRemove = { pendingRemove = it },
            hideInsecure = sourcesUi.hideInsecure,
            insecureCount = sourcesUi.insecureCount,
            onHideInsecureChange = sourcesUi.onHideInsecureChange,
        )
    }

    val showToTop by remember { derivedStateOf { gridState.firstVisibleItemIndex > 12 } }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        when (state) {
            ListState.Loading -> Column(Modifier.padding(horizontal = insets.horizontalDp.dp)) {
                TopBar(compact, sourcePicker, subtitle, healthUi.refreshing, onRefresh)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            is ListState.Error -> Column(Modifier.padding(horizontal = insets.horizontalDp.dp)) {
                TopBar(compact, sourcePicker, subtitle, healthUi.refreshing, onRefresh)
                CenterMessage(
                    title = "Could not load playlist",
                    body = state.message,
                    actionLabel = "Retry",
                    onAction = onRefresh,
                )
            }

            is ListState.Loaded -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = ScreenLayout.gridMinWidthDp(screenWidthDp).dp),
                state = gridState,
                contentPadding = PaddingValues(
                    start = insets.horizontalDp.dp,
                    end = insets.horizontalDp.dp,
                    bottom = 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Header sections scroll away with the content and come back on scroll-up, so a
                // short landscape screen is not half covered by controls.
                item(key = "top", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    TopBar(compact, sourcePicker, subtitle, healthUi.refreshing, onRefresh)
                }
                if (state.notice != null) {
                    item(key = "notice", span = { GridItemSpan(maxLineSpan) }, contentType = "notice") {
                        Text(
                            state.notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item(key = "controls", span = { GridItemSpan(maxLineSpan) }, contentType = "controls") {
                    Controls(
                        compact = compact,
                        query = query,
                        onQueryChange = onQueryChange,
                        tab = tab,
                        onTabChange = onTabChange,
                        favoriteCount = favoriteCount,
                        healthUi = healthUi,
                        showBrokenRow = healthUi.brokenCount > 0 && tab == HomeTab.ALL,
                    )
                }

                if (rows.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                        val noFavorites = tab == HomeTab.FAVORITES && query.isBlank()
                        CenterMessage(
                            title = if (noFavorites) "No favorites yet" else "No channels found",
                            body = when {
                                noFavorites -> "Tap the heart on a channel to add it here."
                                query.isNotBlank() -> "Nothing matches \"$query\"."
                                else -> "Nothing to show."
                            },
                            actionLabel = if (noFavorites) "Browse all channels" else "Clear search",
                            onAction = {
                                onQueryChange("")
                                if (noFavorites) onTabChange(HomeTab.ALL)
                            },
                            modifier = Modifier.padding(vertical = 32.dp),
                        )
                    }
                } else {
                    items(rows, key = { it.key }, contentType = { "channel" }) { row ->
                        ChannelCard(
                            row = row,
                            compact = compact,
                            tv = tv,
                            onClick = onClick,
                            onToggleFavorite = onFavorite,
                            modifier = if (row.key == focusKey) Modifier.focusRequester(cardFocus) else Modifier,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showToTop,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Back to top")
            }
        }
    }
}

/** Title, source picker, status line and refresh. One slim row in compact (landscape) mode. */
@Composable
private fun TopBar(
    compact: Boolean,
    sourcePicker: @Composable () -> Unit,
    subtitle: String,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) {
            Text(
                "Vistara",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Box(Modifier.padding(start = 16.dp)) { sourcePicker() }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    "Vistara",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                sourcePicker()
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RefreshButton(refreshing, onRefresh)
    }
}

/** Fixed 48dp slot so the spinner and the icon never change layout or get clipped. */
@Composable
private fun RefreshButton(refreshing: Boolean, onRefresh: () -> Unit) {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (refreshing) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            IconButton(onClick = onRefresh, modifier = Modifier.focusRing(CircleShape, MaterialTheme.colorScheme.primary)) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Refresh playlist",
                    // Outside a Surface the default content colour is black: set it explicitly.
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

/** Search, tabs and the broken-channel switch. Search and tabs share a row in compact mode. */
@Composable
private fun Controls(
    compact: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    tab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    favoriteCount: Int,
    healthUi: HealthUi,
    showBrokenRow: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchField(query, onQueryChange, Modifier.weight(1f))
                TabRow(tab, onTabChange, favoriteCount, Modifier.padding(vertical = 0.dp))
                if (showBrokenRow) BrokenToggle(healthUi)
            }
        } else {
            SearchField(query, onQueryChange, Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabRow(tab, onTabChange, favoriteCount, Modifier.weight(1f))
                if (showBrokenRow) BrokenToggle(healthUi)
            }
        }
        healthUi.progress?.let {
            LinearProgressIndicator(
                progress = { it.done.toFloat() / it.total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
    }
}

/** Compact switch: "Broken (12)" plus the switch, short enough to share a row with the tabs. */
@Composable
private fun BrokenToggle(ui: HealthUi) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (ui.showBroken) "Broken ${ui.brokenCount} shown" else "Broken ${ui.brokenCount} hidden",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Switch(
            checked = ui.showBroken,
            onCheckedChange = ui.onShowBrokenChange,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun StatusDot(status: HealthStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        HealthStatus.OK -> Color(0xFF4CD964)
        HealthStatus.FAILING -> Color(0xFFFFB020)
        HealthStatus.DEAD -> Color(0xFFFF5C5C)
        HealthStatus.UNVERIFIED, HealthStatus.UNKNOWN -> return
    }
    Box(modifier.size(10.dp).background(color, CircleShape))
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text("Search channels") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabRow(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    favoriteCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HomeTab.entries.forEach { option ->
            val label = if (option == HomeTab.FAVORITES && favoriteCount > 0) {
                "${option.label} ($favoriteCount)"
            } else {
                option.label
            }
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label, maxLines = 1) },
                leadingIcon = if (option == HomeTab.FAVORITES) {
                    { Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelCard(
    row: ChannelRow,
    compact: Boolean,
    tv: Boolean,
    onClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val channel = row.channel
    val shape = remember { RoundedCornerShape(16.dp) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Scale only while focused (TV remote or keyboard). Touch scrolling does no per-card animation.
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "cardScale")
    val haptics = LocalHapticFeedback.current

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            // Visible focus ring for TV remotes and keyboards.
            .then(
                if (focused) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier,
            )
            .clip(shape)
            // Tap plays; long-press (or long OK on a remote) toggles favorite.
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = { onClick(channel) },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavorite(channel)
                },
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                // Shorter picture area in landscape, so more channels fit on a short screen.
                .aspectRatio(if (compact) 2f else 16f / 10f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            LogoOrInitials(channel)
            StatusDot(row.status, Modifier.align(Alignment.TopStart).padding(10.dp))
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                IconButton(
                    onClick = { onToggleFavorite(channel) },
                    // On TV one D-pad stop per card: long-press OK on the card toggles favorite.
                    modifier = Modifier.size(36.dp).focusProperties { canFocus = !tv },
                ) {
                    Icon(
                        imageVector = if (row.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (row.isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (row.isFavorite) Color(0xFFFF5C7A) else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp)) {
            Text(
                channel.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // Fixed line count keeps every card the same height, which keeps scrolling steady.
                maxLines = if (compact) 1 else 2,
                minLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!compact) {
                Text(
                    channel.groupTitle ?: " ",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Logos are decoded at thumbnail size and cached, so a fast scroll does not decode full-size PNGs. */
@Composable
private fun LogoOrInitials(channel: Channel) {
    var failed by remember(channel.logoUrl) { mutableStateOf(channel.logoUrl == null) }
    if (failed) {
        Text(
            initials(channel.name),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        val context = LocalContext.current
        val request = remember(channel.logoUrl) {
            ImageRequest.Builder(context)
                .data(channel.logoUrl)
                .size(LOGO_DECODE_PX, LOGO_DECODE_PX)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onError = { failed = true },
            modifier = Modifier.fillMaxSize().padding(16.dp),
        )
    }
}

private const val LOGO_DECODE_PX = 240

@Composable
private fun CenterMessage(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp).widthIn(max = 420.dp),
        )
        Button(onClick = onAction) { Text(actionLabel) }
    }
}

private fun initials(name: String): String =
    name.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }
