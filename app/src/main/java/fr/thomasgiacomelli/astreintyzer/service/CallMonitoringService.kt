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
    }

    private var telephonyManager: TelephonyManager? = null
    private var phoneStateListener: PhoneStateListener? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        initPhoneStateListener()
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
        }
        return START_STICKY
    }

    private fun startForegroundMonitoring() {
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // API 29+ : utiliser le type dataSync
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        registerPhoneStateListener()
        Log.i("CallMonitoringService", "Surveillance d'appel démarrée en foreground")
    }

    private fun stopForegroundMonitoring() {
        unregisterPhoneStateListener()
        stopForeground(true)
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

    private fun registerPhoneStateListener() {
        telephonyManager?.let { tm ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // API 33+ : utiliser listen avec flags
                tm.listen(phoneStateListener!!, PhoneStateListener.LISTEN_CALL_STATE)
            } else {
                tm.listen(phoneStateListener!!, PhoneStateListener.LISTEN_CALL_STATE)
            }
        }
    }

    private fun unregisterPhoneStateListener() {
        telephonyManager?.let { tm ->
            tm.listen(phoneStateListener!!, PhoneStateListener.LISTEN_NONE)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        unregisterPhoneStateListener()
        Log.i("CallMonitoringService", "Service détruit")
    }
}