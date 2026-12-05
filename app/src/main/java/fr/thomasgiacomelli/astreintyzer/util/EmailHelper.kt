package fr.thomasgiacomelli.astreintyzer.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import fr.thomasgiacomelli.astreintyzer.R
import fr.thomasgiacomelli.astreintyzer.data.entity.OnCallPeriodEntity
import fr.thomasgiacomelli.astreintyzer.data.entity.TaskEntity
import fr.thomasgiacomelli.astreintyzer.data.entity.UserEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object EmailHelper {

    private const val CHANNEL_ID = "email_status_channel"
    private const val NOTIFICATION_ID = 4001

    /**
     * Envoie le récapitulatif d'astreinte par email avec notification de statut
     */
    fun sendOnCallRecapEmail(
        context: Context,
        user: UserEntity?,
        period: OnCallPeriodEntity,
        tasks: List<TaskEntity>,
        csvUri: Uri
    ) {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
        val startDateStr = dateFormat.format(Date(period.startDate))
        val endDateStr = dateFormat.format(Date(period.endDate))

        val subject = "Récapitulatif d'astreinte - ${user?.fullName ?: "Inconnu"} ($startDateStr - $endDateStr)"

        val body = StringBuilder().apply {
            append("Bonjour ${user?.prenom ?: ""},\n\n")
            append("Voici le récapitulatif de votre période d'astreinte du $startDateStr au $endDateStr.\n\n")
            append("Nombre de tâches enregistrées : ${tasks.size}\n")
            val totalMinutes = tasks.sumOf { it.taskDurationMinutes }
            append("Durée totale des tâches : $totalMinutes minutes\n\n")
            append("Vous trouverez en pièce jointe le fichier CSV détaillé.\n\n")
            append("Cordialement,\nL'application Astreintyzer")
        }.toString()

        // Récupérer l'email du destinataire
        val recipientEmail = user?.email?.trim() ?: ""

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            // Toujours mettre le destinataire même si vide (l'utilisateur pourra le saisir)
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            putExtra(Intent.EXTRA_STREAM, csvUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        // Créer le canal de notification pour le statut d'envoi
        createNotificationChannel(context)

        try {
            val chooser = Intent.createChooser(intent, "Envoyer le récapitulatif d'astreinte").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            
            // Notification de succès (l'utilisateur a choisi une app)
            showStatusNotification(context, true, "E-mail prêt à être envoyé", 
                "L'application de messagerie s'est ouverte. Vérifiez le destinataire : $recipientEmail")
            
        } catch (e: android.content.ActivityNotFoundException) {
            Log.e("EmailHelper", "Aucune application de messagerie trouvée", e)
            showStatusNotification(context, false, "Erreur d'envoi", 
                "Aucune application de messagerie installée. Le CSV est sauvegardé localement.")
            Toast.makeText(
                context,
                "Aucune application de messagerie trouvée. Le CSV est sauvegardé dans l'app.",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Log.e("EmailHelper", "Erreur lors de l'envoi", e)
            showStatusNotification(context, false, "Erreur d'envoi", 
                "Erreur : ${e.message}. Le CSV est sauvegardé localement.")
            Toast.makeText(
                context,
                "Erreur lors de l'ouverture de l'e-mail : ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Statut envoi e-mail astreinte",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications de statut pour l'envoi des récapitulatifs d'astreinte"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun showStatusNotification(context: Context, success: Boolean, title: String, message: String) {
        val iconRes = if (success) R.drawable.ic_launcher_foreground else R.drawable.ic_launcher_foreground
        
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(iconRes)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(if (success) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)

        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (e: Exception) {
            Log.e("EmailHelper", "Erreur affichage notification", e)
        }
    }
}
