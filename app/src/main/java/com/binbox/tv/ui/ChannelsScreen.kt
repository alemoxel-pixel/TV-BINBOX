@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.binbox.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.binbox.tv.R
import com.binbox.tv.data.Channel
import com.binbox.tv.data.LoadStatus
import com.binbox.tv.data.NowNext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val HeartColor = Color(0xFF3B82F6)
internal val GroupsPaneColor = Color(0xFF050506)

/** Focus = a slightly lighter grey plate + white bold text. No outline, no bar (except the side columns). */
internal val FocusPlate = Color(0xFF1A1A1C)
private val FocusSubText = Color(0xFFB4B4B8)

/** The favourite being moved: lighter still, greyscale like everything else. */
internal val CarriedPlate = Color(0xFF262629)

/** Left columns (categories, settings sections): blue bar on the left edge. */
/** Left columns (categories, settings sections): blue bar on the left edge. */
internal fun Modifier.focusAccent(visible: Boolean): Modifier = drawBehind {
    if (visible) drawRect(HeartColor, size = Size(4.dp.toPx(), size.height))
}

/** Focus scrolls land at once; the default animated scroll looked like jerks on the TV's slow CPU. */
private val SnapBringIntoView = object : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float>
        get() = snap()
}

@Composable
fun ChannelsScreen(vm: TVViewModel) {
    val channels by vm.groupChannels.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selectedGroup.collectAsStateWithLifecycle()
    val status by vm.playlistStatus.collectAsStateWithLifecycle()
    val epgStatus by vm.epgStatus.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbar by vm.snackbar.collectAsStateWithLifecycle()
    val groupsOpen by vm.groupsOpen.collectAsStateWithLifecycle()
    val groupsFocusTicket by vm.groupsFocusTicket.collectAsStateWithLifecycle()
    val menuChannel by vm.menuChannel.collectAsStateWithLifecycle()
    val carriedId by vm.carriedId.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val listState = rememberLazyListState()
    val groupsState = rememberLazyListState()
    val listFocus = remember { FocusRequester() }
    val groupsFocus = remember { FocusRequester() }
    val rowFocus = remember { HashMap<String, FocusRequester>() }
    val minuteTick by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    // The row may not be composed yet on a slow box: retry for about a second before giving up.
    fun focusRowWhenReady(id: String?) {
        scope.launch {
            repeat(10) {
                delay(100)
                val requester = id?.let { rowFocus[it] } ?: return@launch
                try {
                    requester.requestFocus()
                    return@launch
                } catch (e: IllegalStateException) {
                    // not laid out yet, try again
                }
            }
            listFocus.requestFocus()
        }
    }

    // Entering the list always lands on its first row, shown at the top.
    fun focusFirstRow() {
        scope.launch {
            delay(150)
            listState.scrollToItem(0)
            focusRowWhenReady(vm.groupChannels.value.firstOrNull()?.id)
        }
    }

    // Back from the player: the row of the channel that was watched.
    fun focusRow(id: String) {
        scope.launch {
            val list = vm.groupChannels.value
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) {
                focusFirstRow()
                return@launch
            }
            listState.scrollToItem((index - 2).coerceAtLeast(0))
            focusRowWhenReady(id)
        }
    }

    // Preview with sound: play the focused channel after a short pause, so fast scrolling never opens a stream.
    LaunchedEffect(focused?.id, settings.previewEnabled) {
        val channel = focused ?: return@LaunchedEffect
        if (!settings.previewEnabled) return@LaunchedEffect
        delay(800)
        if (vm.screen.value == Screen.Channels && vm.playback.currentUrl != channel.url) {
            vm.playback.play(channel.url)
        }
    }

    var listFocused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(channels.isEmpty()) {
        if (channels.isNotEmpty() && !listFocused) {
            listFocused = true
            delay(250)
            val pending = vm.takePendingRowFocus()
            if (pending != null) focusRow(pending) else focusFirstRow()
        }
    }

    // Every openGroups() call moves focus into the pane once it has composed (0 = already composed at start-up).
    LaunchedEffect(groupsFocusTicket) {
        if (groupsFocusTicket > 0) {
            delay(120)
            groupsFocus.requestFocus()
        }
    }

    BackHandler(enabled = menuChannel != null || carriedId != null || groupsOpen || selected != Groups.ALL) {
        when {
            menuChannel != null -> vm.dismissMenu()
            carriedId != null -> vm.dropCarried()
            groupsOpen -> {
                vm.closeGroups()
                focusFirstRow()
            }
            else -> vm.selectGroup(Groups.ALL)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = groupsOpen, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                LazyColumn(
                    state = groupsState,
                    modifier = Modifier
                        .width(240.dp)
                        .fillMaxHeight()
                        .background(GroupsPaneColor)
                        .focusRequester(groupsFocus)
                        .focusRestorer()
                        .onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                                vm.closeGroups()
                                focusFirstRow()
                                true
                            } else {
                                false
                            }
                        },
                ) {
                    itemsIndexed(groups, key = { _, g -> g.key }) { _, g ->
                        var groupFocused by remember { mutableStateOf(false) }
                        val isSelected = selected == g.key
                        val colors = MaterialTheme.colorScheme
                        val background = when {
                            groupFocused -> FocusPlate
                            isSelected -> colors.surfaceVariant
                            else -> Color.Transparent
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(background)
                                .focusAccent(groupFocused)
                                .onFocusChanged {
                                    groupFocused = it.isFocused
                                    if (it.isFocused && g.key != selected) vm.selectGroup(g.key)
                                }
                                .combinedClickable(
                                    onClick = {
                                        vm.selectGroup(g.key)
                                        vm.closeGroups()
                                        focusFirstRow()
                                    },
                                )
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            val icon = when (g.key) {
                                Groups.ALL -> Icons.Filled.Tv
                                Groups.FAVORITES -> Icons.Filled.Favorite
                                else -> null
                            }
                            if (icon != null) {
                                val iconTint = if (g.key == Groups.FAVORITES) HeartColor else if (groupFocused || isSelected) colors.onSurface else colors.onSurfaceVariant
                                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(
                                text = groupTitle(g),
                                color = if (groupFocused || isSelected) colors.onSurface else colors.onSurfaceVariant,
                                style = focusedStyle(groupFocused),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                Header(selected, status, epgStatus, vm)
                Row(Modifier.weight(1f)) {
                    // The list stays mounted even while empty, so focus never falls through.
                    CompositionLocalProvider(LocalBringIntoViewSpec provides SnapBringIntoView) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(listFocus)
                                .focusRestorer()
                                .onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                                        vm.openGroups()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        ) {
                            itemsIndexed(channels, key = { _, c -> c.id }) { index, channel ->
                                ChannelRow(
                                    channel = channel,
                                    number = index + 1,
                                    vm = vm,
                                    tick = minuteTick,
                                    showHeart = selected != Groups.FAVORITES,
                                    carried = carriedId == channel.id,
                                    rowFocus = rowFocus,
                                )
                            }
                        }
                        if (channels.isEmpty()) {
                            Text(
                                text = if (status is LoadStatus.Loading) stringResource(R.string.status_loading_playlist) else stringResource(R.string.list_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                    }
                    SidePanel(vm, focused, minuteTick, settings.previewEnabled, carriedId != null)
                }
            }
        }

        menuChannel?.let { ChannelMenu(it, vm) }

        snackbar?.let { resId ->
            LaunchedEffect(resId) {
                delay(1500)
                vm.snackbar.value = null
            }
            Text(
                text = stringResource(resId),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
                    .background(FocusPlate, RoundedCornerShape(6.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** Focused rows are bold; the dark plate and the accent bar carry the focus, not an inversion. */
@Composable
internal fun focusedStyle(focused: Boolean): TextStyle =
    if (focused) MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.bodyLarge

@Composable
private fun Header(selected: String, status: LoadStatus, epgStatus: LoadStatus, vm: TVViewModel) {
    val title = when {
        selected == Groups.ALL -> stringResource(R.string.group_all)
        selected == Groups.FAVORITES -> stringResource(R.string.group_favorites)
        selected.isEmpty() -> stringResource(R.string.group_default)
        else -> selected
    }
    val statusLine = listOfNotNull(statusText(status), epgStatusText(epgStatus)).joinToString("  ·  ")
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (statusLine.isNotBlank()) {
            Text(
                text = statusLine,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 20.dp),
            )
        }
        HeaderAction(stringResource(R.string.action_settings), Icons.Filled.Settings) { vm.screen.value = Screen.Settings }
    }
}

@Composable
private fun HeaderAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val tint = if (focused) colors.onSurface else colors.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(start = 4.dp)
            .background(if (focused) FocusPlate else Color.Transparent, RoundedCornerShape(4.dp))
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = tint, style = focusedStyle(focused))
    }
}

@Composable
private fun statusText(status: LoadStatus): String? = when (status) {
    LoadStatus.Idle -> null
    LoadStatus.Loading -> stringResource(R.string.status_loading_playlist)
    is LoadStatus.Loaded -> stringResource(R.string.status_playlist_loaded, status.count)
    is LoadStatus.Error -> status.message
}

@Composable
private fun epgStatusText(status: LoadStatus): String? = when (status) {
    LoadStatus.Idle -> null
    LoadStatus.Loading -> stringResource(R.string.status_loading_epg)
    is LoadStatus.Loaded -> stringResource(R.string.status_epg_loaded, status.count)
    is LoadStatus.Error -> status.message
}

@Composable
private fun groupTitle(g: GroupItem): String = when {
    g.key == Groups.ALL -> stringResource(R.string.group_all)
    g.key == Groups.FAVORITES -> stringResource(R.string.group_favorites)
    g.title.isNullOrEmpty() -> stringResource(R.string.group_default)
    else -> g.title
}

@Composable
private fun ChannelRow(
    channel: Channel,
    number: Int,
    vm: TVViewModel,
    tick: Long,
    showHeart: Boolean,
    carried: Boolean,
    rowFocus: MutableMap<String, FocusRequester>,
) {
    var focused by remember { mutableStateOf(false) }
    val nowNext = rememberNowNext(vm, channel, tick)
    val requester = remember(channel.id) { FocusRequester().also { rowFocus[channel.id] = it } }
    val colors = MaterialTheme.colorScheme
    val sub = if (focused) FocusSubText else colors.onSurfaceVariant
    val background = when {
        carried -> CarriedPlate
        focused -> FocusPlate
        else -> Color.Transparent
    }
    Row(
        Modifier
            .focusRequester(requester)
            .fillMaxWidth()
            .height(56.dp)
            .background(background, RoundedCornerShape(6.dp))
            .onFocusChanged {
                focused = it.isFocused
                vm.listHasFocus.value = it.isFocused
                if (it.isFocused) vm.focus(channel)
            }
            .combinedClickable(onClick = { vm.open(channel) }, onLongClick = { vm.toggleFavorite(channel) })
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = number.toString(),
            color = sub,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp),
        )
        Spacer(Modifier.width(8.dp))
        if (showHeart) {
            Icon(
                imageVector = if (channel.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = null,
                tint = if (channel.favorite) HeartColor else sub,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Logo(channel, sub)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(channel.name, color = colors.onSurface, style = focusedStyle(focused), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val now = nowNext?.now
            if (now != null) {
                Text(
                    text = "${clock(now.start)}–${clock(now.stop)}  ${now.title}",
                    color = sub,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Logo(channel: Channel, color: Color) {
    val logo = channel.logo
    if (logo.isNullOrBlank()) {
        Box(Modifier.size(width = 72.dp, height = 40.dp), contentAlignment = Alignment.Center) {
            Text(channel.number.toString(), color = color, style = MaterialTheme.typography.labelMedium)
        }
    } else {
        AsyncImage(
            model = logo,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(width = 72.dp, height = 40.dp),
        )
    }
}

@Composable
private fun SidePanel(vm: TVViewModel, focused: Channel?, tick: Long, previewEnabled: Boolean, carrying: Boolean) {
    val nowNext = rememberNowNext(vm, focused, tick)
    Column(Modifier.width(380.dp).fillMaxHeight().padding(16.dp)) {
        if (previewEnabled) {
            PlayerSurface(vm.playback, Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black))
            Spacer(Modifier.height(14.dp))
        }
        // No channel name here: the focused row in the list already says it.
        NowNextView(nowNext, tick)
        Spacer(Modifier.weight(1f))
        Hints(carrying)
    }
}

@Composable
private fun NowNextView(nowNext: NowNext?, tick: Long) {
    val now = nowNext?.now
    if (now == null) {
        Text(stringResource(R.string.epg_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Text(now.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val progress = ((tick - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1)).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    )
    Text(
        text = "${clock(now.start)}–${clock(now.stop)}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    // A few upcoming programmes, so the right panel answers "what's on after this" without opening a guide.
    val upcoming = nowNext.next.take(3)
    if (upcoming.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.epg_upcoming), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        upcoming.forEach { programme ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${clock(programme.start)}  ${programme.title}",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Long-press menu on a favourite: focus lands on the first item, back closes it. */
@Composable
private fun ChannelMenu(channel: Channel, vm: TVViewModel) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            delay(100)
            try {
                firstFocus.requestFocus()
                return@LaunchedEffect
            } catch (e: IllegalStateException) {
                // not composed yet
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000))) {
        Column(
            Modifier.align(Alignment.Center).width(440.dp).background(FocusPlate, RoundedCornerShape(12.dp)).padding(20.dp),
        ) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            MenuRow(Icons.Filled.SwapVert, stringResource(R.string.menu_reorder), firstFocus) { vm.startMoving(channel) }
            MenuRow(Icons.Filled.HeartBroken, stringResource(R.string.menu_remove_favorite), null) { vm.removeFromFavorites(channel) }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, requester: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val tint = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = (if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .fillMaxWidth()
            .background(if (focused) FocusPlate else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = tint, style = focusedStyle(focused))
    }
}

@Composable
private fun Hints(carrying: Boolean) {
    val ids = if (carrying) {
        listOf(R.string.hint_carry_move, R.string.hint_carry_drop, R.string.hint_groups)
    } else {
        listOf(R.string.hint_ok, R.string.hint_long_ok, R.string.hint_groups)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ids.forEach { id ->
            Text(stringResource(id), color = Color(0xFF77777A), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun rememberNowNext(vm: TVViewModel, channel: Channel?, tick: Long): NowNext? {
    val state by produceState<NowNext?>(initialValue = null, channel?.id, tick) {
        value = vm.nowNext(channel)
    }
    return state
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

internal fun clock(millis: Long): String =
    clockFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
