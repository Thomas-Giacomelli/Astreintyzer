package fr.thomasgiacomelli.astreintyzer.worker

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import fr.thomasgiacomelli.astreintyzer.service.CallMonitoringService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ServiceWatchdogWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val TAG = "ServiceWatchdogWorker"
        const val WORK_NAME = "ServiceWatchdogWorker"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val isServiceRunning = isCallMonitoringServiceRunning()
            
            if (!isServiceRunning) {
                Log.w(TAG, "Service CallMonitoringService arrêté, redémarrage...")
                restartCallMonitoringService()
                return@withContext Result.success()
            }
            
            // Vérifier aussi que le PhoneStateListener est bien enregistré
            val listenerActive = checkPhoneStateListenerActive()
            if (!listenerActive) {
                Log.w(TAG, "PhoneStateListener inactif, redémarrage du service...")
                restartCallMonitoringService()
                return@withContext Result.success()
            }
            
            Log.d(TAG, "Service watchdog OK - Service actif")
            return@withContext Result.success()
            
        } catch (e: Exception) {
            Log.e(TAG, "Erreur watchdog service", e)
            // En cas d'erreur, on essaie de redémarrer
            try {
                restartCallMonitoringService()
            } catch (ex: Exception) {
                Log.e(TAG, "Échec redémarrage service", ex)
            }
            return@withContext Result.retry()
        }
    }

    private fun isCallMonitoringServiceRunning(): Boolean {
        val manager = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val services = manager.getRunningServices(Integer.MAX_VALUE)
        return services.any { 
            it.service.className == "fr.thomasgiacomelli.astreintyzer.service.CallMonitoringService" 
        }
    }

    private fun checkPhoneStateListenerActive(): Boolean {
        // On vérifie simplement que le service tourne, le listener est géré par le service
        return isCallMonitoringServiceRunning()
    }

    private fun restartCallMonitoringService() {
        val intent = Intent(applicationContext, CallMonitoringService::class.java).apply {
            action = CallMonitoringService.ACTION_START
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            applicationContext.startForegroundService(intent)
        } else {
            applicationContext.startService(intent)
        }
    }
}