package com.binbox.tv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.binbox.tv.ui.AppRoot
import com.binbox.tv.ui.Screen
import com.binbox.tv.ui.TVViewModel

class MainActivity : ComponentActivity() {
    private val vm: TVViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyProvision(intent)
        setContent { AppRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyProvision(intent)
    }

    /**
     * Intent extras, used for provisioning over adb and for the boot autostart:
     *   am start --es playlist_url <url> --es epg_url <url>      write the source and reload
     *   am start --ez autoplay true                              open the last channel full-screen
     */
    private fun applyProvision(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(EXTRA_AUTOPLAY, false)) vm.requestAutoplay()
        val playlist = intent.getStringExtra(EXTRA_PLAYLIST)?.takeIf { it.isNotBlank() } ?: return
        vm.provision(playlist, intent.getStringExtra(EXTRA_EPG).orEmpty())
    }

    private val handler = Handler(Looper.getMainLooper())
    private var centerLongFired = false
    private val centerLongPress = Runnable {
        centerLongFired = true
        vm.focused.value?.let { vm.toggleFavorite(it) }
    }

    /**
     * Keys on a channel row are handled here, because Compose only recognises long presses from touch:
     *   OK, short          open the channel
     *   OK, held 500 ms    add / remove the favourite
     *   in "Порядок" mode: OK picks the row up and drops it, up/down move the carried row.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val onList = vm.screen.value == Screen.Channels && vm.listHasFocus.value
        if (onList) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        if (event.flags and KeyEvent.FLAG_LONG_PRESS != 0) {
                            handler.removeCallbacks(centerLongPress)
                            if (!centerLongFired && !vm.reorderMode.value) centerLongPress.run()
                        } else if (event.repeatCount == 0) {
                            centerLongFired = false
                            if (!vm.reorderMode.value) handler.postDelayed(centerLongPress, 500)
                        }
                    } else if (event.action == KeyEvent.ACTION_UP) {
                        handler.removeCallbacks(centerLongPress)
                        if (!centerLongFired) {
                            if (vm.reorderMode.value) vm.pickOrDrop() else vm.focused.value?.let { vm.open(it) }
                        }
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (vm.reorderMode.value && vm.carriedId.value != null) {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            vm.moveCarried(if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                        }
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (vm.screen.value == Screen.Player) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    vm.zap(-1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    vm.zap(1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    vm.zap(-1)
                    return true
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            vm.screen.value = Screen.Settings
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        vm.playback.setPlayWhenReady(true)
    }

    override fun onStop() {
        vm.playback.setPlayWhenReady(false)
        super.onStop()
    }

    companion object {
        const val EXTRA_PLAYLIST = "playlist_url"
        const val EXTRA_EPG = "epg_url"
        const val EXTRA_AUTOPLAY = "autoplay"
    }
}
