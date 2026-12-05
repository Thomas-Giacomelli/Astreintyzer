package fr.thomasgiacomelli.astreintyzer.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import fr.thomasgiacomelli.astreintyzer.receiver.CallEndedNotificationReceiver
import fr.thomasgiacomelli.astreintyzer.service.CallMonitoringService

object AlarmScheduler {
    private const val REQUEST_CODE_NOTIFICATION = 1001
    private const val REQUEST_CODE_KEEP_ALIVE = 1002

    const val EXTRA_CALL_TIMESTAMP = "extra_call_timestamp"
    const val EXTRA_CALL_DURATION = "extra_call_duration"

    // Intervalle keep-alive : 30 minutes
    private const val KEEP_ALIVE_INTERVAL_MS = 30 * 60 * 1000L

    fun scheduleNotification(
        context: Context,
        delayMillis: Long = 1_000L,
        callTimestamp: Long = System.currentTimeMillis(),
        callDurationSeconds: Long = 60L
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CallEndedNotificationReceiver::class.java).apply {
            putExtra(EXTRA_CALL_TIMESTAMP, callTimestamp)
            putExtra(EXTRA_CALL_DURATION, callDurationSeconds)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_NOTIFICATION,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAtMillis = System.currentTimeMillis() + delayMillis

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.e("AlarmScheduler", "setAndAllowWhileIdle a échoué, tentative avec set", e)
            try {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } catch (ex: Exception) {
                Log.e("AlarmScheduler", "Impossible de programmer l'alarme", ex)
            }
        }
    }

    // Démarre l'alarme récurrente de keep-alive pour le service
    fun startKeepAliveAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CallMonitoringService::class.java).apply {
            action = CallMonitoringService.ACTION_KEEP_ALIVE
        }
        val pendingIntent = PendingIntent.getService(
            context,
            REQUEST_CODE_KEEP_ALIVE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAtMillis = System.currentTimeMillis() + KEEP_ALIVE_INTERVAL_MS

        try {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                KEEP_ALIVE_INTERVAL_MS,
                pendingIntent
            )
            Log.i("AlarmScheduler", "Alarme keep-alive démarrée (intervalle: 30 min)")
        } catch (e: Exception) {
            Log.e("AlarmScheduler", "Erreur démarrage alarme keep-alive", e)
        }
    }

    // Arrête l'alarme keep-alive
    fun stopKeepAliveAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CallMonitoringService::class.java).apply {
            action = CallMonitoringService.ACTION_KEEP_ALIVE
        }
        val pendingIntent = PendingIntent.getService(
            context,
            REQUEST_CODE_KEEP_ALIVE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.i("AlarmScheduler", "Alarme keep-alive arrêtée")
        } catch (e: Exception) {
            Log.e("AlarmScheduler", "Erreur arrêt alarme keep-alive", e)
        }
    }
}
