package cz.pozarnipoplach.tv

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log

/**
 * Brings the kiosk back when it should be on screen but is not.
 *
 * There are two main cases:
 *  - An update of the system WebView: Android kills every app that uses it and
 *    does not start them again.
 *  - Standby: a TV can wake up on its home screen, not in the last app.
 *
 * An alarm, which survives the kill, checks at least once a minute. MainActivity
 * also calls [check] when the screen turns on; that is faster, but Android may
 * delay it because it freezes apps that are not visible.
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
        check(context)
    }

    companion object {
        private const val TAG = "KioskWatchdog"
        private const val PREFS = "watchdog"
        private const val KEY_ENABLED = "enabled"
        private const val CHECK_INTERVAL_MS = 30_000L

        /** True while MainActivity is started. Resets to false when the process dies. */
        @Volatile
        var activityVisible = false

        /** Shows the kiosk if it is watched and not visible, but never during standby. */
        fun check(context: Context) {
            if (activityVisible || !isEnabled(context)) return
            // MainActivity turns the screen on, so starting it now would wake the TV
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!power.isInteractive) return

            Log.w(TAG, "Kiosk is not on screen, bringing it back")
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to bring the kiosk back", e)
            }
        }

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
