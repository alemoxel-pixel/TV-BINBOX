@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.binbox.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.binbox.tv.R
import com.binbox.tv.TVApp
import com.binbox.tv.data.AppUpdater
import com.binbox.tv.data.BackupRepository
import com.binbox.tv.data.Channel
import com.binbox.tv.data.LoadStatus
import com.binbox.tv.data.NowNext
import com.binbox.tv.data.Settings
import com.binbox.tv.data.SourceType
import com.binbox.tv.player.PlaybackController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class Screen {
    data object Channels : Screen()
    data object Player : Screen()
    data object Settings : Screen()
}

object Groups {
    const val ALL = ""
    const val FAVORITES = "\u0001fav"
}

data class GroupItem(val key: String, val title: String?, val count: Int)

class TVViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as TVApp).container
    private val db = container.db
    private val settingsRepo = container.settings

    val playback = PlaybackController(app, viewModelScope)

    /** GitHub Releases updater; the state is rendered in Settings > "Обновление приложения". */
    val updater = AppUpdater(app, (app as TVApp).http)

    val screen = MutableStateFlow<Screen>(Screen.Channels)
    val playlistStatus = MutableStateFlow<LoadStatus>(LoadStatus.Idle)
    val epgStatus = MutableStateFlow<LoadStatus>(LoadStatus.Idle)
    val selectedGroup = MutableStateFlow(Groups.ALL)
    val focused = MutableStateFlow<Channel?>(null)

    /** Short message (string resource id) shown at the bottom of the list; null hides it. */
    val snackbar = MutableStateFlow<Int?>(null)

    /** Groups pane: whether it is expanded, plus one-shot requests that the UI consumes after composition. */
    val groupsOpen = MutableStateFlow(true)

    /** Incremented by openGroups(); the pane takes focus once for every increment. */
    val groupsFocusTicket = MutableStateFlow(0)
    private var pendingRowFocus: String? = null

    /** True while a channel row (not a group, header action or anything else) holds focus. */
    val listHasFocus = MutableStateFlow(false)

    /** Long-press menu on a favourite: reorder or remove. */
    val menuChannel = MutableStateFlow<Channel?>(null)

    /** The favourite being moved with up/down; OK drops it where it is. */
    val carriedId = MutableStateFlow<String?>(null)

    val settings: StateFlow<Settings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val channels: StateFlow<List<Channel>> = db.channelDao().observeAll()
        .map { list -> list.map { it.toModel() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val groups: StateFlow<List<GroupItem>> = channels
        .map { buildGroups(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val groupChannels: StateFlow<List<Channel>> = combine(channels, selectedGroup) { list, g -> filterGroup(list, g) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var promptedForSettings = false
    private var autoplayFromIntent = false
    private var autoplayPending = false
    private var settingsSeen = false

    /** Guide URL announced by the playlist itself (url-tvg), used when settings carry none. */
    private var lastEpgUrl: String = ""

    init {
        // Decisions ride on the real storage flows, never on the StateFlow placeholders emitted at start-up.
        viewModelScope.launch {
            combine(settingsRepo.settings, db.channelDao().observeAll()) { s, rows -> Triple(s, rows.size, rows) }
                .collect { (s, count, rows) ->
                    if (!settingsSeen) {
                        settingsSeen = true
                        autoplayPending = autoplayFromIntent || s.startOnLastChannel
                    }
                    if (s.configured && count == 0 && playlistStatus.value is LoadStatus.Idle) {
                        refreshPlaylist()
                    } else if (!s.configured && count == 0 && !promptedForSettings) {
                        promptedForSettings = true
                        screen.value = Screen.Settings
                    } else if (
                        s.configured && count > 0 && epgUrl().isNotBlank() &&
                        epgStatus.value is LoadStatus.Idle && !db.epgDao().hasUpcoming(System.currentTimeMillis())
                    ) {
                        refreshEpgNow()
                    }
                    if (autoplayPending && count > 0) {
                        autoplayPending = false
                        val last = rows.firstOrNull { it.id == s.lastChannelId }?.toModel()
                        last?.let { open(it) }
                    }
                }
        }
        // Periodic refreshes; each loop restarts when its interval changes, 0 hours means "off".
        viewModelScope.launch {
            settingsRepo.settings.map { it.playlistRefreshHours }.distinctUntilChanged().flatMapLatest { hours ->
                if (hours <= 0) flowOf() else flow { while (true) { delay(hours * 3600_000L); emit(Unit) } }
            }.collect { refreshPlaylist() }
        }
        viewModelScope.launch {
            settingsRepo.settings.map { it.epgRefreshHours }.distinctUntilChanged().flatMapLatest { hours ->
                if (hours <= 0) flowOf() else flow { while (true) { delay(hours * 3600_000L); emit(Unit) } }
            }.collect { refreshEpgNow() }
        }
    }

    fun requestAutoplay() {
        autoplayFromIntent = true
    }

    private fun epgUrl(): String = settings.value.epgUrl.ifBlank { lastEpgUrl }

    fun refreshPlaylist() {
        viewModelScope.launch {
            playlistStatus.value = LoadStatus.Loading
            try {
                val current = settingsRepo.current()
                val outcome = container.playlist.refresh(current)
                playlistStatus.value = LoadStatus.Loaded(outcome.count)
                settingsRepo.markUpdated(playlist = true)
                val epgUrl = current.epgUrl.ifBlank { outcome.epgUrl.orEmpty() }
                if (epgUrl.isNotBlank()) {
                    lastEpgUrl = epgUrl
                    refreshEpg(epgUrl)
                }
            } catch (e: Exception) {
                playlistStatus.value = LoadStatus.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun refreshEpg(url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            epgStatus.value = LoadStatus.Loading
            try {
                val outcome = container.epg.refresh(url)
                epgStatus.value = LoadStatus.Loaded(outcome.inserted)
                settingsRepo.markUpdated(epg = true)
            } catch (e: Exception) {
                epgStatus.value = LoadStatus.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Refresh with whichever guide URL is known: the one from settings, else the one announced by the playlist. */
    fun refreshEpgNow() = refreshEpg(epgUrl())

    /** Saves; the playlist is reloaded only when the source itself changed, not for cosmetic tweaks. */
    fun saveSettings(s: Settings) {
        viewModelScope.launch {
            val previous = settingsRepo.current()
            settingsRepo.save(s)
            if (previous.sourceKey != s.sourceKey) refreshPlaylist()
        }
    }

    /** Provisioning over adb: writes the playlist and (when given) the guide URL, then reloads. */
    fun provision(playlistUrl: String, epgUrl: String) {
        viewModelScope.launch {
            val current = settingsRepo.current()
            saveSettings(
                current.copy(
                    sourceType = SourceType.M3U,
                    playlistUrl = playlistUrl,
                    epgUrl = epgUrl.ifBlank { current.epgUrl },
                )
            )
            screen.value = Screen.Channels
        }
    }

    fun checkForUpdate() {
        viewModelScope.launch { updater.check() }
    }

    fun downloadUpdate() {
        val available = updater.state.value as? AppUpdater.State.Available ?: return
        viewModelScope.launch { updater.download(available.release) }
    }

    fun installUpdate() {
        val ready = updater.state.value as? AppUpdater.State.Ready ?: return
        updater.install(ready.file)
    }

    sealed class BackupState {
        data object Idle : BackupState()
        data class Exported(val path: String) : BackupState()
        data class Imported(val favorites: Int, val channels: Int) : BackupState()
        data class Failed(val missing: Boolean, val message: String) : BackupState()
    }

    val backupState = MutableStateFlow<BackupState>(BackupState.Idle)

    fun exportBackup() {
        viewModelScope.launch {
            backupState.value = try {
                BackupState.Exported(container.backup.export().absolutePath)
            } catch (e: Exception) {
                BackupState.Failed(missing = false, message = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun importBackup() {
        viewModelScope.launch {
            backupState.value = try {
                val result = container.backup.import()
                refreshEpgNow()
                BackupState.Imported(result.favorites, result.channels)
            } catch (e: BackupRepository.MissingFile) {
                BackupState.Failed(missing = true, message = e.message.orEmpty())
            } catch (e: Exception) {
                BackupState.Failed(missing = false, message = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun focus(channel: Channel?) {
        focused.value = channel
    }

    fun selectGroup(key: String) {
        selectedGroup.value = key
        if (key != Groups.FAVORITES) {
            menuChannel.value = null
            carriedId.value = null
        }
    }

    /** Long-press on a row: favourites get the menu, everything else is simply added to favourites. */
    fun onRowLongPress(channel: Channel) {
        if (channel.favorite) menuChannel.value = channel else toggleFavorite(channel)
    }

    fun dismissMenu() {
        menuChannel.value = null
    }

    fun startMoving(channel: Channel) {
        menuChannel.value = null
        carriedId.value = channel.id
    }

    fun dropCarried() {
        carriedId.value = null
    }

    fun removeFromFavorites(channel: Channel) {
        menuChannel.value = null
        viewModelScope.launch {
            db.channelDao().removeFavorite(channel.id)
            snackbar.value = R.string.favorites_removed
        }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch {
            if (channel.favorite) {
                db.channelDao().removeFavorite(channel.id)
                snackbar.value = R.string.favorites_removed
            } else {
                db.channelDao().addFavorite(channel.id, db.channelDao().maxFavoriteOrder() + 1)
                snackbar.value = R.string.favorites_added
            }
        }
    }

    /** Swaps the carried favourite with its neighbour; order values are normalised first so legacy rows never tie. */
    fun moveCarried(delta: Int) {
        val id = carriedId.value ?: return
        viewModelScope.launch {
            val list = filterGroup(channels.value, Groups.FAVORITES)
            val from = list.indexOfFirst { it.id == id }
            if (from < 0) return@launch
            val to = (from + delta).coerceIn(0, list.lastIndex)
            list.forEachIndexed { index, channel ->
                if (channel.favOrder != index) db.channelDao().setFavoriteOrder(channel.id, index)
            }
            if (to != from) {
                db.channelDao().setFavoriteOrder(list[from].id, to)
                db.channelDao().setFavoriteOrder(list[to].id, from)
            }
        }
    }

    fun open(channel: Channel) {
        focused.value = channel
        playback.setMuted(false)
        if (playback.currentUrl != channel.url) playback.play(channel.url)
        screen.value = Screen.Player
        viewModelScope.launch { settingsRepo.setLastChannel(channel.id) }
    }

    /** Switch to the previous (delta < 0) or next channel inside the current group, wrapping around. */
    fun zap(delta: Int) {
        val list = groupChannels.value
        if (list.isEmpty()) return
        val current = focused.value?.takeIf { it.url == playback.currentUrl } ?: list.first()
        val index = list.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val next = list[(index + delta).mod(list.size)]
        focused.value = next
        playback.play(next.url)
        viewModelScope.launch { settingsRepo.setLastChannel(next.id) }
    }

    /** Back to the list: the row of the channel that was watched takes focus. */
    fun backToList() {
        screen.value = Screen.Channels
        playback.setMuted(true)
        pendingRowFocus = focused.value?.id
        menuChannel.value = null
        carriedId.value = null
    }

    /** Row the list should focus when it composes; null means "the first row". */
    fun takePendingRowFocus(): String? = pendingRowFocus.also { pendingRowFocus = null }

    fun openGroups() {
        groupsOpen.value = true
        groupsFocusTicket.value++
    }

    fun closeGroups() {
        groupsOpen.value = false
    }

    suspend fun nowNext(channel: Channel?): NowNext? {
        channel ?: return null
        val list = db.epgDao().nowNext(channel.id, System.currentTimeMillis())
        return NowNext(list.getOrNull(0)?.toModel(), list.drop(1).map { it.toModel() })
    }

    override fun onCleared() {
        playback.release()
        super.onCleared()
    }

    companion object {
        fun buildGroups(list: List<Channel>): List<GroupItem> {
            val counts = LinkedHashMap<String, Int>()
            for (c in list) counts[c.group] = (counts[c.group] ?: 0) + 1
            val out = ArrayList<GroupItem>()
            out += GroupItem(Groups.ALL, null, list.size)
            out += GroupItem(Groups.FAVORITES, null, list.count { it.favorite })
            for ((group, count) in counts) out += GroupItem(group, group, count)
            return out
        }

        fun filterGroup(list: List<Channel>, key: String): List<Channel> = when (key) {
            Groups.ALL -> list
            Groups.FAVORITES -> list.filter { it.favorite }.sortedWith(compareBy({ it.favOrder }, { it.number }))
            else -> list.filter { it.group == key }
        }
    }
}
