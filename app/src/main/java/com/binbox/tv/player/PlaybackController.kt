@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.binbox.tv.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.binbox.tv.data.PlaylistRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed class PlayerStatus {
    data object Idle : PlayerStatus()
    data object Buffering : PlayerStatus()
    data object Playing : PlayerStatus()
    data object Ended : PlayerStatus()
    data class Reconnecting(val attempt: Int) : PlayerStatus()
    data class Error(val message: String) : PlayerStatus()
}

/**
 * One ExoPlayer for the whole app: it feeds the small preview window in the list
 * and then simply re-attaches to the full-screen surface, so a zap from preview is instant.
 */
class PlaybackController(context: Context, private val scope: CoroutineScope) {

    val status = MutableStateFlow<PlayerStatus>(PlayerStatus.Idle)

    var currentUrl: String? = null
        private set

    private var retries = 0
    private var retryJob: Job? = null

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(PlaylistRepository.UA)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(8_000)
        .setAllowCrossProtocolRedirects(true)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 60_000, 500, 1_500)
                .build()
        )
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (status.value !is PlayerStatus.Reconnecting) status.value = PlayerStatus.Buffering
                    Player.STATE_READY -> {
                        retries = 0
                        status.value = PlayerStatus.Playing
                    }
                    Player.STATE_ENDED -> status.value = PlayerStatus.Ended
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (currentUrl != null && retries < MAX_RETRIES) {
                    retries++
                    status.value = PlayerStatus.Reconnecting(retries)
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(1_000L * retries)
                        player.prepare()
                        player.playWhenReady = true
                    }
                } else {
                    status.value = PlayerStatus.Error(error.errorCodeName)
                }
            }
        })
    }

    fun play(url: String) {
        retryJob?.cancel()
        currentUrl = url
        retries = 0
        status.value = PlayerStatus.Buffering
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
    }

    fun setMuted(muted: Boolean) {
        player.volume = if (muted) 0f else 1f
    }

    fun setPlayWhenReady(play: Boolean) {
        if (currentUrl != null) player.playWhenReady = play
    }

    fun stop() {
        retryJob?.cancel()
        player.stop()
        player.clearMediaItems()
        currentUrl = null
        status.value = PlayerStatus.Idle
    }

    fun release() {
        retryJob?.cancel()
        player.release()
    }

    companion object {
        private const val MAX_RETRIES = 3
    }
}
