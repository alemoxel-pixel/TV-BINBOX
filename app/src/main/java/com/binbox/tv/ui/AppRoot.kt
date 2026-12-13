package com.binbox.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AppRoot(vm: TVViewModel) {
    BinboxTheme {
        val screen by vm.screen.collectAsStateWithLifecycle()
        BackHandler(enabled = screen != Screen.Channels) {
            if (screen == Screen.Player) vm.backToList() else vm.screen.value = Screen.Channels
        }
        // Surface supplies the default content colour: MaterialTheme alone no longer does in material3.
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (screen) {
                Screen.Channels -> ChannelsScreen(vm)
                Screen.Player -> PlayerScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
            }
        }
    }
}
