@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.binbox.tv.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binbox.tv.BuildConfig
import com.binbox.tv.R
import com.binbox.tv.data.AppUpdater
import com.binbox.tv.data.ClockCorner
import com.binbox.tv.data.ClockSize
import com.binbox.tv.data.LoadStatus
import com.binbox.tv.data.RefreshIntervals
import com.binbox.tv.data.Settings
import com.binbox.tv.data.SourceType
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stampFormat = DateTimeFormatter.ofPattern("dd.MM HH:mm")

private fun stamp(millis: Long): String =
    if (millis <= 0) "—" else stampFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/** Input fields: quiet grey outline that turns blue on focus, softly rounded corners. */
private val FieldShape = RoundedCornerShape(10.dp)
private val QuietBorder = Color(0xFF3A3A40)
private val ChipFill = Color(0xFF141417)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HeartColor,
    unfocusedBorderColor = QuietBorder,
    focusedLabelColor = MaterialTheme.colorScheme.onSurface,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor = HeartColor,
)

private enum class Section(val titleRes: Int, val icon: ImageVector) {
    SOURCE(R.string.settings_section_source, Icons.Filled.Link),
    UPDATE(R.string.settings_section_update, Icons.Filled.Refresh),
    PLAYBACK(R.string.settings_section_playback, Icons.Filled.PlayArrow),
    CLOCK(R.string.settings_section_clock, Icons.Filled.Schedule),
    BACKUP(R.string.settings_section_backup, Icons.Filled.Backup),
    APP(R.string.settings_section_app, Icons.Filled.SystemUpdate),
}

@Composable
fun SettingsScreen(vm: TVViewModel) {
    val saved by vm.settings.collectAsStateWithLifecycle()
    val playlistStatus by vm.playlistStatus.collectAsStateWithLifecycle()
    val epgStatus by vm.epgStatus.collectAsStateWithLifecycle()
    val backup by vm.backupState.collectAsStateWithLifecycle()

    var type by remember(saved) { mutableStateOf(saved.sourceType) }
    var playlistUrl by remember(saved) { mutableStateOf(saved.playlistUrl) }
    var server by remember(saved) { mutableStateOf(saved.xtreamServer) }
    var user by remember(saved) { mutableStateOf(saved.xtreamUser) }
    var password by remember(saved) { mutableStateOf(saved.xtreamPassword) }
    var epgUrl by remember(saved) { mutableStateOf(saved.epgUrl) }
    var playlistHours by remember(saved) { mutableStateOf(saved.playlistRefreshHours) }
    var epgHours by remember(saved) { mutableStateOf(saved.epgRefreshHours) }
    var preview by remember(saved) { mutableStateOf(saved.previewEnabled) }
    var startLast by remember(saved) { mutableStateOf(saved.startOnLastChannel) }
    var autostartBoot by remember(saved) { mutableStateOf(saved.autostartOnBoot) }
    var clockOn by remember(saved) { mutableStateOf(saved.clockEnabled) }
    var corner by remember(saved) { mutableStateOf(saved.clockCorner) }
    var clockSize by remember(saved) { mutableStateOf(saved.clockSize) }

    var section by remember { mutableStateOf(Section.SOURCE) }
    var contentHasFocus by remember { mutableStateOf(false) }
    var sectionsHasFocus by remember { mutableStateOf(false) }
    val sectionsFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }

    // The section list must own focus on entry; on this box one early request is not enough, so retry until it sticks.
    LaunchedEffect(Unit) {
        repeat(12) {
            delay(100)
            try {
                sectionsFocus.requestFocus()
            } catch (e: IllegalStateException) {
                // not composed yet
            }
            if (sectionsHasFocus) return@LaunchedEffect
        }
    }

    // Back inside the content returns to the section list; back from the list leaves settings.
    // Left/right inside the content are NOT intercepted, so the leftmost chip stays reachable.
    BackHandler {
        if (contentHasFocus) sectionsFocus.requestFocus() else vm.screen.value = Screen.Channels
    }

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .width(300.dp)
                .fillMaxHeight()
                .background(GroupsPaneColor)
                .padding(top = 32.dp)
                .onFocusChanged { sectionsHasFocus = it.hasFocus }
                .focusRequester(sectionsFocus)
                .focusRestorer()
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                        contentFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            items(Section.entries) { s ->
                // Focusing a section shows it at once (like the categories pane); OK just moves into the content.
                SectionRow(label = stringResource(s.titleRes), icon = s.icon, selected = section == s, onFocus = { section = s }) {
                    contentFocus.requestFocus()
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .onFocusChanged { contentHasFocus = it.hasFocus }
                .focusRequester(contentFocus)
                .focusRestorer()
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(section.titleRes), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))

            when (section) {
                Section.SOURCE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChoiceChip(stringResource(R.string.settings_source_m3u), type == SourceType.M3U) { type = SourceType.M3U }
                        ChoiceChip(stringResource(R.string.settings_source_xtream), type == SourceType.XTREAM) { type = SourceType.XTREAM }
                    }
                    if (type == SourceType.M3U) {
                        Field(stringResource(R.string.settings_playlist_url), playlistUrl) { playlistUrl = it }
                    } else {
                        Field(stringResource(R.string.settings_xtream_server), server) { server = it }
                        Field(stringResource(R.string.settings_xtream_user), user) { user = it }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.settings_xtream_password)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = FieldShape,
                            colors = fieldColors(),
                            modifier = Modifier.fillMaxWidth(0.7f),
                        )
                    }
                    Field(stringResource(R.string.settings_epg_url), epgUrl) { epgUrl = it }
                }

                Section.UPDATE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FocusButton(stringResource(R.string.settings_update_now_playlist)) { vm.refreshPlaylist() }
                        FocusButton(stringResource(R.string.settings_update_now_epg)) { vm.refreshEpgNow() }
                    }
                    Text(
                        text = stringResource(R.string.settings_updated_at, stamp(saved.playlistUpdatedAt), stamp(saved.epgUpdatedAt)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(stringResource(R.string.settings_auto_playlist), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IntervalChips(playlistHours) { playlistHours = it }
                    Text(stringResource(R.string.settings_auto_epg), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IntervalChips(epgHours) { epgHours = it }
                }

                Section.PLAYBACK -> {
                    ToggleRow(stringResource(R.string.settings_preview), preview) { preview = it }
                    ToggleRow(stringResource(R.string.settings_start_last), startLast) { startLast = it }
                    ToggleRow(stringResource(R.string.settings_autostart_boot), autostartBoot) { autostartBoot = it }
                }

                Section.BACKUP -> {
                    val context = LocalContext.current
                    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
                    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                        if (granted) afterPermission?.invoke()
                    }
                    fun withStoragePermission(action: () -> Unit) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                            action()
                        } else {
                            afterPermission = action
                            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                    Text(stringResource(R.string.backup_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.backup_path, "Download/TV-BINBOX/backup.json"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FocusButton(stringResource(R.string.backup_export)) { withStoragePermission { vm.exportBackup() } }
                        FocusButton(stringResource(R.string.backup_import)) { withStoragePermission { vm.importBackup() } }
                    }
                    when (val b = backup) {
                        TVViewModel.BackupState.Idle -> Unit
                        is TVViewModel.BackupState.Exported -> Text(stringResource(R.string.backup_exported, b.path), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        is TVViewModel.BackupState.Imported -> Text(stringResource(R.string.backup_imported, b.favorites, b.channels), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is TVViewModel.BackupState.Failed -> Text(
                            text = if (b.missing) stringResource(R.string.backup_missing, b.message) else b.message,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                Section.APP -> {
                    val update by vm.updater.state.collectAsStateWithLifecycle()
                    Text(
                        text = stringResource(R.string.update_current, BuildConfig.VERSION_NAME),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    when (val s = update) {
                        AppUpdater.State.Idle -> FocusButton(stringResource(R.string.update_check)) { vm.checkForUpdate() }
                        AppUpdater.State.Checking -> Text(stringResource(R.string.update_checking), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AppUpdater.State.UpToDate -> {
                            Text(stringResource(R.string.update_uptodate), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FocusButton(stringResource(R.string.update_check)) { vm.checkForUpdate() }
                        }
                        is AppUpdater.State.Available -> {
                            Text(stringResource(R.string.update_available, s.release.version), color = MaterialTheme.colorScheme.onSurface)
                            if (s.release.notes.isNotBlank()) {
                                Text(s.release.notes.take(400), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            FocusButton(stringResource(R.string.update_download)) { vm.downloadUpdate() }
                        }
                        is AppUpdater.State.Downloading -> Text(stringResource(R.string.update_downloading, s.percent), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is AppUpdater.State.Ready -> FocusButton(stringResource(R.string.update_install)) { vm.installUpdate() }
                        is AppUpdater.State.Error -> {
                            Text(s.message, color = MaterialTheme.colorScheme.error)
                            FocusButton(stringResource(R.string.update_check)) { vm.checkForUpdate() }
                        }
                    }
                    Text(stringResource(R.string.update_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }

                Section.CLOCK -> {
                    ToggleRow(stringResource(R.string.settings_clock), clockOn) { clockOn = it }
                    if (clockOn) {
                        Text(stringResource(R.string.settings_clock_corner), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClockCorner.entries.forEach { c ->
                                ChoiceChip(cornerLabel(c), corner == c) { corner = c }
                            }
                        }
                        Text(stringResource(R.string.settings_clock_size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClockSize.entries.forEach { s ->
                                ChoiceChip(sizeLabel(s), clockSize == s) { clockSize = s }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FocusButton(stringResource(R.string.settings_save)) {
                    vm.saveSettings(
                        Settings(
                            sourceType = type,
                            playlistUrl = playlistUrl,
                            xtreamServer = server,
                            xtreamUser = user,
                            xtreamPassword = password,
                            epgUrl = epgUrl,
                            lastChannelId = saved.lastChannelId,
                            previewEnabled = preview,
                            clockEnabled = clockOn,
                            clockCorner = corner,
                            clockSize = clockSize,
                            autostartOnBoot = autostartBoot,
                            startOnLastChannel = startLast,
                            playlistRefreshHours = playlistHours,
                            epgRefreshHours = epgHours,
                            playlistUpdatedAt = saved.playlistUpdatedAt,
                            epgUpdatedAt = saved.epgUpdatedAt,
                        )
                    )
                }
                FocusButton(stringResource(R.string.settings_back)) { vm.screen.value = Screen.Channels }
            }

            StatusLine(playlistStatus)
            StatusLine(epgStatus)
        }
    }
}

/** Same focus look as everywhere else: dark plate, white bold text, blue bar on the left. */
@Composable
private fun SectionRow(label: String, icon: ImageVector, selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val background = when {
        focused -> FocusPlate
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val tint = if (focused || selected) colors.onSurface else colors.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .focusAccent(focused)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            color = tint,
            style = focusedStyle(focused),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Dark button; focus = blue outline + bold label. Material's white filled buttons showed no visible focus on TV. */
@Composable
private fun FocusButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Button(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (focused) 2.dp else 1.dp, if (focused) HeartColor else QuietBorder),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (focused) CarriedPlate else FocusPlate,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(label, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Chip with a visible focus ring and a blue-dark fill when selected. */
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal) },
        interactionSource = interaction,
        shape = RoundedCornerShape(10.dp),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            selectedBorderColor = if (focused) HeartColor else QuietBorder,
            borderColor = if (focused) HeartColor else QuietBorder,
            selectedBorderWidth = if (focused) 2.dp else 1.dp,
            borderWidth = if (focused) 2.dp else 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = ChipFill,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = CarriedPlate,
            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        shape = FieldShape,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth(0.7f),
    )
}

/** The whole row toggles and shows focus like the lists; the checkbox itself is display-only. */
@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth(0.7f)
            .background(if (focused) FocusPlate else Color.Transparent, RoundedCornerShape(6.dp))
            .focusOutline(focused)
            .onFocusChanged { focused = it.hasFocus }
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = HeartColor,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkmarkColor = Color.White,
            ),
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun IntervalChips(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RefreshIntervals.forEach { hours ->
            ChoiceChip(intervalLabel(hours), hours == selected) { onSelect(hours) }
        }
    }
}

@Composable
private fun intervalLabel(hours: Int): String = when (hours) {
    0 -> stringResource(R.string.interval_off)
    2 -> stringResource(R.string.interval_2h)
    6 -> stringResource(R.string.interval_6h)
    else -> stringResource(R.string.interval_24h)
}

@Composable
private fun cornerLabel(c: ClockCorner): String = when (c) {
    ClockCorner.TOP_LEFT -> stringResource(R.string.clock_top_left)
    ClockCorner.TOP_RIGHT -> stringResource(R.string.clock_top_right)
    ClockCorner.BOTTOM_LEFT -> stringResource(R.string.clock_bottom_left)
    ClockCorner.BOTTOM_RIGHT -> stringResource(R.string.clock_bottom_right)
}

@Composable
private fun sizeLabel(s: ClockSize): String = when (s) {
    ClockSize.SMALL -> stringResource(R.string.clock_small)
    ClockSize.MEDIUM -> stringResource(R.string.clock_medium)
    ClockSize.LARGE -> stringResource(R.string.clock_large)
}

@Composable
private fun StatusLine(status: LoadStatus) {
    when (status) {
        LoadStatus.Idle -> Unit
        LoadStatus.Loading -> Text(stringResource(R.string.status_loading_playlist), color = MaterialTheme.colorScheme.onSurfaceVariant)
        is LoadStatus.Loaded -> Text(stringResource(R.string.status_playlist_loaded, status.count), color = MaterialTheme.colorScheme.onSurfaceVariant)
        is LoadStatus.Error -> Text(status.message, color = MaterialTheme.colorScheme.error)
    }
}
