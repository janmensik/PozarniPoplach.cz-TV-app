package cz.pozarnipoplach.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receives the BOOT_COMPLETED broadcast and re-launches the kiosk.
 *
 * This means that after a power cycle (or forced reboot) the TV will
 * automatically return to the kiosk page without any manual intervention.
 *
 * Requires in the manifest:
 *   <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == QUICKBOOT_POWERON) {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(launch)
            } catch (e: Exception) {
                Log.w("BootReceiver", "Failed to auto-launch activity on boot", e)
            }
        }
    }

    companion object {
        private const val QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
