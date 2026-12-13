@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.binbox.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.binbox.tv.player.PlaybackController

/**
 * Surface bound to the single ExoPlayer. The list screen (preview) and the player screen
 * each own one; only the composed one is attached, so switching screens never restarts playback.
 */
@Composable
fun PlayerSurface(controller: PlaybackController, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        modifier = modifier,
        update = { it.player = controller.player },
        onRelease = { it.player = null },
    )
}
