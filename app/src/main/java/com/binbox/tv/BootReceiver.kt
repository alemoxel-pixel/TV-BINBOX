package com.binbox.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.binbox.tv.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** After the TV finishes booting, open the app on the last channel when the user asked for it. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsRepository(appContext).current()
                if (settings.autostartOnBoot && settings.configured) {
                    appContext.startActivity(
                        Intent(appContext, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(MainActivity.EXTRA_AUTOPLAY, true)
                    )
                }
            } catch (e: Exception) {
                // A boot receiver must never crash the system; without settings there is simply nothing to start.
            } finally {
                pending.finish()
            }
        }
    }
}
