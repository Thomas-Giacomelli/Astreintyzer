package fr.thomasgiacomelli.astreintyzer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import fr.thomasgiacomelli.astreintyzer.service.CallMonitoringService
import fr.thomasgiacomelli.astreintyzer.util.AlarmScheduler
import fr.thomasgiacomelli.astreintyzer.util.NotificationHelper
import fr.thomasgiacomelli.astreintyzer.worker.ServiceWatchdogWorker
import java.util.concurrent.TimeUnit

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                Log.i("BootReceiver", "Téléphone redémarré, démarrage de la surveillance complète.")
                startFullMonitoring(context)
            } else if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                Log.i("BootReceiver", "Application mise à jour, redémarrage de la surveillance.")
                startFullMonitoring(context)
            }
        } catch (e: Exception) {
            Log.e("BootReceiver", "Erreur lors du traitement du broadcast", e)
        }
    }

    private fun startFullMonitoring(context: Context) {
        // 1. Démarrer le service de surveillance d'appel
        CallMonitoringService.startMonitoring(context)

        // 2. Démarrer l'alarme keep-alive (toutes les 30 min)
        AlarmScheduler.startKeepAliveAlarm(context)

        // 3. Planifier le WorkManager watchdog (toutes les 15 min)
        scheduleWatchdogWorker(context)

        // 4. Afficher la notification de rappel
        NotificationHelper.showStartupReminderNotification(context)
    }

    private fun scheduleWatchdogWorker(context: Context) {
        val workRequest = PeriodicWorkRequest.Builder(ServiceWatchdogWorker::class.java, 15, TimeUnit.MINUTES)
            .setInitialDelay(5, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            ServiceWatchdogWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
        Log.i("BootReceiver", "WorkManager watchdog planifié (15 min)")
    }
}