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

    /** After a long press, the key release must not click whatever took focus (the menu's first item). */
    private var centerIgnoreUntilUp = false
    private val centerLongPress = Runnable {
        centerLongFired = true
        centerIgnoreUntilUp = true
        vm.focused.value?.let { vm.onRowLongPress(it) }
    }

    /**
     * Keys on a channel row are handled here, because Compose only recognises long presses from touch:
     *   OK, short          open the channel
     *   OK, held 500 ms    add to favourites, or open the menu on a favourite (reorder / remove)
     * While a favourite is being moved: up/down move it, OK or back drop it, other keys are swallowed.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER && centerIgnoreUntilUp) {
            if (event.action == KeyEvent.ACTION_UP) {
                centerIgnoreUntilUp = false
                centerLongFired = false
            }
            return true
        }
        if (vm.screen.value == Screen.Channels && vm.carriedId.value != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        vm.moveCarried(if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_UP) vm.dropCarried()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> return true
            }
        }
        val onList = vm.screen.value == Screen.Channels && vm.listHasFocus.value
        if (onList) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        if (centerLongFired) {
                            // repeats while the key is still held after the long press already fired
                        } else if (event.flags and KeyEvent.FLAG_LONG_PRESS != 0 || event.repeatCount > 0) {
                            // The remote repeats the key while it is held: the first repeat is the long press.
                            handler.removeCallbacks(centerLongPress)
                            centerLongPress.run()
                        } else {
                            handler.postDelayed(centerLongPress, 550)
                        }
                    } else if (event.action == KeyEvent.ACTION_UP) {
                        handler.removeCallbacks(centerLongPress)
                        if (!centerLongFired) vm.focused.value?.let { vm.open(it) }
                        centerLongFired = false
                    }
                    return true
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
