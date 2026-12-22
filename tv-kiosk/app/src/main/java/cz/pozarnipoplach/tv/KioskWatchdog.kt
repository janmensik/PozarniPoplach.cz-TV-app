package cz.pozarnipoplach.tv

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log

/**
 * Restarts the kiosk when Android kills it while it should be running.
 *
 * The main case is an update of the system WebView: Android kills every app
 * that uses it and does not start them again. Alarms survive that kill, so an
 * alarm checks about once a minute that the activity still exists.
 *
 * If the user leaves the app (Home or Back), the watchdog stays quiet until
 * the kiosk is opened again.
 *
 * On Android 10+ the restart needs "Display over other apps", the same as
 * [BootReceiver].
 */
class KioskWatchdog : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!isEnabled(context)) return

        // Schedule first: if the start below fails, the next check tries again
        schedule(context)

        if (!activityAlive) {
            Log.w(TAG, "Kiosk is not running, restarting it")
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to restart the kiosk", e)
            }
        }
    }

    companion object {
        private const val TAG = "KioskWatchdog"
        private const val PREFS = "watchdog"
        private const val KEY_ENABLED = "enabled"
        private const val CHECK_INTERVAL_MS = 60_000L

        /** True while MainActivity exists. Resets to false when the process dies. */
        @Volatile
        var activityAlive = false

        /** The kiosk is on screen: watch it from now on. */
        fun enable(context: Context) {
            setEnabled(context, true)
            schedule(context)
        }

        /** The user left the kiosk on purpose: do not bring it back. */
        fun disable(context: Context) {
            setEnabled(context, false)
            alarmManager(context).cancel(pendingIntent(context))
        }

        private fun schedule(context: Context) {
            // Inexact and non-wakeup: never turns on a TV that is in standby
            alarmManager(context).set(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS,
                pendingIntent(context)
            )
        }

        private fun prefs(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)

        private fun setEnabled(context: Context, enabled: Boolean) {
            prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        }

        private fun alarmManager(context: Context) =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        private fun pendingIntent(context: Context) = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, KioskWatchdog::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
