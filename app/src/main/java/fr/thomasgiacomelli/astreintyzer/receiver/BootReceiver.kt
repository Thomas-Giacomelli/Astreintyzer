package fr.thomasgiacomelli.astreintyzer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import fr.thomasgiacomelli.astreintyzer.service.CallMonitoringService
import fr.thomasgiacomelli.astreintyzer.util.NotificationHelper

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                Log.i("BootReceiver", "Téléphone redémarré, démarrage du service de surveillance d'appel.")
                // Démarrer le service de surveillance
                CallMonitoringService.startMonitoring(context)
                // Afficher la notification de rappel pour que l'utilisateur sache que l'app est actif
                NotificationHelper.showStartupReminderNotification(context)
            }
        } catch (e: Exception) {
            Log.e("BootReceiver", "Erreur lors du traitement du boot completed", e)
        }
    }
}
