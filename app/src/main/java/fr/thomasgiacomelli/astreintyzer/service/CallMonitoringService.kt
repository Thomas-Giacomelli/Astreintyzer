package fr.thomasgiacomelli.astreintyzer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import fr.thomasgiacomelli.astreintyzer.MainActivity
import fr.thomasgiacomelli.astreintyzer.R
import fr.thomasgiacomelli.astreintyzer.util.CallStateManager
import fr.thomasgiacomelli.astreintyzer.util.NotificationHelper

class CallMonitoringService : Service() {

    companion object {
        const val CHANNEL_ID = "call_monitoring_channel"
        const val NOTIFICATION_ID = 3001
        const val ACTION_START = "fr.thomasgiacomelli.astreintyzer.ACTION_START_MONITORING"
        const val ACTION_STOP = "fr.thomasgiacomelli.astreintyzer.ACTION_STOP_MONITORING"
        const val ACTION_KEEP_ALIVE = "fr.thomasgiacomelli.astreintyzer.ACTION_KEEP_ALIVE"

        fun startMonitoring(context: Context) {
            val intent = Intent(context, CallMonitoringService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopMonitoring(context: Context) {
            val intent = Intent(context, CallMonitoringService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun sendKeepAlive(context: Context) {
            val intent = Intent(context, CallMonitoringService::class.java).apply {
                action = ACTION_KEEP_ALIVE
            }
            context.startService(intent)
        }
    }

    private var telephonyManager: TelephonyManager? = null
    private var phoneStateListener: PhoneStateListener? = null
    private var isListenerRegistered = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        initPhoneStateListener()
        Log.i("CallMonitoringService", "Service créé")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_START -> {
                startForegroundMonitoring()
            }
            ACTION_STOP -> {
                stopForegroundMonitoring()
                stopSelf()
            }
            ACTION_KEEP_ALIVE -> {
                // Keep alive - juste vérifier que le listener est actif
                ensureListenerRegistered()
                Log.d("CallMonitoringService", "Keep alive reçu")
            }
            null -> {
                // Redémarrage système (START_STICKY)
                startForegroundMonitoring()
            }
        }
        return START_STICKY
    }

    private fun startForegroundMonitoring() {
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        ensureListenerRegistered()
        Log.i("CallMonitoringService", "Surveillance d'appel démarrée en foreground")
    }

    private fun stopForegroundMonitoring() {
        unregisterPhoneStateListener()
        stopForeground(true)
        stopSelf()
        Log.i("CallMonitoringService", "Surveillance d'appel arrêtée")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Surveillance d'appels d'astreinte",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Service en arrière-plan pour détecter les appels d'astreinte"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Astreintyzer - Surveillance active")
            .setContentText("Détection des appels d'astreinte en cours")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    private fun initPhoneStateListener() {
        phoneStateListener = object : PhoneStateListener() {
            private var callStartTime: Long = 0
            private var wasOffhook = false

            override fun onCallStateChanged(state: Int, incomingNumber: String?) {
                super.onCallStateChanged(state, incomingNumber)
                when (state) {
                    TelephonyManager.CALL_STATE_OFFHOOK -> {
                        if (!wasOffhook) {
                            wasOffhook = true
                            callStartTime = System.currentTimeMillis()
                            CallStateManager.onCallStarted(applicationContext)
                            Log.i("CallMonitoringService", "Appel détecté (OFFHOOK) - Début: $callStartTime")
                        }
                    }
                    TelephonyManager.CALL_STATE_IDLE -> {
                        if (wasOffhook) {
                            wasOffhook = false
                            val endTime = System.currentTimeMillis()
                            val durationSec = ((endTime - callStartTime) / 1000L).coerceAtLeast(1L)

                            CallStateManager.onCallEnded(applicationContext)

                            Log.i("CallMonitoringService", "Appel terminé (IDLE) - Durée: ${durationSec}s")

                            NotificationHelper.showCallEndedNotification(
                                context = applicationContext,
                                callTimestamp = callStartTime,
                                callDurationSeconds = durationSec
                            )
                        }
                    }
                    TelephonyManager.CALL_STATE_RINGING -> {
                        Log.i("CallMonitoringService", "Appel entrant (RINGING): $incomingNumber")
                    }
                }
            }
        }
    }

    private fun ensureListenerRegistered() {
        if (!isListenerRegistered) {
            registerPhoneStateListener()
        }
    }

    private fun registerPhoneStateListener() {
        telephonyManager?.let { tm ->
            tm.listen(phoneStateListener!!, PhoneStateListener.LISTEN_CALL_STATE)
            isListenerRegistered = true
            Log.d("CallMonitoringService", "PhoneStateListener enregistré")
        }
    }

    private fun unregisterPhoneStateListener() {
        if (isListenerRegistered) {
            telephonyManager?.listen(phoneStateListener!!, PhoneStateListener.LISTEN_NONE)
            isListenerRegistered = false
            Log.d("CallMonitoringService", "PhoneStateListener désenregistré")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // L'utilisateur a swipe l'app des recents - on redémarre le service
        Log.i("CallMonitoringService", "onTaskRemoved - Redémarrage du service")
        val restartIntent = Intent(this, CallMonitoringService::class.java).apply {
            action = ACTION_START
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(restartIntent)
        } else {
            startService(restartIntent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        // NE PAS désenregistrer le listener ici - on laisse START_STICKY le redémarrer
        // unregisterPhoneStateListener()  // COMMENTÉ VOLONTAIREMENT
        Log.i("CallMonitoringService", "Service détruit (START_STICKY va le redémarrer)")
    }
}