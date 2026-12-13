package com.binbox.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binbox.tv.R
import com.binbox.tv.data.ClockCorner
import com.binbox.tv.data.ClockSize
import com.binbox.tv.player.PlayerStatus
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(vm: TVViewModel) {
    val channel by vm.focused.collectAsStateWithLifecycle()
    val status by vm.playback.status.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var overlayVisible by remember { mutableStateOf(true) }
    val tick by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val nowNext by produceState<com.binbox.tv.data.NowNext?>(null, channel?.id, tick) {
        value = vm.nowNext(channel)
    }

    LaunchedEffect(channel?.id, status) { overlayVisible = true }
    LaunchedEffect(overlayVisible, status) {
        if (overlayVisible && status is PlayerStatus.Playing) {
            delay(4_000)
            overlayVisible = false
        }
    }

    val busy = status !is PlayerStatus.Playing
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerSurface(vm.playback, Modifier.fillMaxSize())
        if (overlayVisible || busy) {
            Box(Modifier.fillMaxSize().background(if (busy) Color(0x66000000) else Color.Transparent)) {
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(32.dp)) {
                    Text(
                        text = channel?.name.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val now = nowNext?.now
                    if (now != null) {
                        val progress = ((tick - now.start).toFloat() / (now.stop - now.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                        Text(
                            text = "${clock(now.start)}–${clock(now.stop)}  ${now.title}",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        nowNext?.next?.firstOrNull()?.let { next ->
                            Text(
                                text = stringResource(R.string.epg_next, "${clock(next.start)} ${next.title}"),
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (busy) {
                        Text(
                            text = statusText(status),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        // The clock lives only on the full-screen player, on top of everything.
        if (settings.clockEnabled) {
            val alignment = when (settings.clockCorner) {
                ClockCorner.TOP_LEFT -> Alignment.TopStart
                ClockCorner.TOP_RIGHT -> Alignment.TopEnd
                ClockCorner.BOTTOM_LEFT -> Alignment.BottomStart
                ClockCorner.BOTTOM_RIGHT -> Alignment.BottomEnd
            }
            ClockOverlay(settings.clockSize, Modifier.align(alignment))
        }
    }
}

/** White HH:mm with a soft shadow, no seconds, in the corner and size chosen in settings. */
@Composable
private fun ClockOverlay(size: ClockSize, modifier: Modifier) {
    val text by produceState(clock(System.currentTimeMillis())) {
        while (true) {
            val now = System.currentTimeMillis()
            value = clock(now)
            delay(60_000L - now % 60_000L + 1_000L)
        }
    }
    val fontSize = when (size) {
        ClockSize.SMALL -> 18
        ClockSize.MEDIUM -> 26
        ClockSize.LARGE -> 36
    }
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Medium,
            shadow = Shadow(color = Color.Black.copy(alpha = 0.65f), blurRadius = 8f, offset = Offset(2f, 2f)),
        ),
        modifier = modifier.padding(28.dp),
    )
}

@Composable
private fun statusText(status: PlayerStatus): String = when (status) {
    PlayerStatus.Idle -> ""
    PlayerStatus.Buffering -> stringResource(R.string.status_connecting)
    PlayerStatus.Playing -> ""
    PlayerStatus.Ended -> stringResource(R.string.status_ended)
    is PlayerStatus.Reconnecting -> stringResource(R.string.status_reconnecting, status.attempt)
    is PlayerStatus.Error -> when (status.message) {
        "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", "ERROR_CODE_IO_BAD_HTTP_STATUS" -> stringResource(R.string.status_error_network)
        "ERROR_CODE_IO_FILE_NOT_FOUND" -> stringResource(R.string.status_error_network)
        else -> stringResource(R.string.status_error)
    }
}
