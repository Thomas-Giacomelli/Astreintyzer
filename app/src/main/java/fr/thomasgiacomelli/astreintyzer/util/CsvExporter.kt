package fr.thomasgiacomelli.astreintyzer.util

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import fr.thomasgiacomelli.astreintyzer.data.entity.OnCallPeriodEntity
import fr.thomasgiacomelli.astreintyzer.data.entity.TaskEntity
import fr.thomasgiacomelli.astreintyzer.data.entity.UserEntity
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object CsvExporter {

    private const val ROUNDING_INTERVAL_MINUTES = 5
    private const val ROUNDING_THRESHOLD_MINUTES = 2

    /**
     * Résultat de la génération du CSV
     */
    data class CsvResult(
        val uri: Uri?,                    // URI FileProvider pour le partage
        val filePath: String?,            // Chemin local du fichier (sauvegarde permanente)
        val fileName: String,             // Nom du fichier
        val success: Boolean,             // Succès de la génération
        val errorMessage: String? = null  // Message d'erreur si échec
    )

    /**
     * Arrondit un timestamp à l'intervalle de 5 minutes le plus proche.
     * Règle : si plus de 2 minutes au-dessus d'une tranche de 5 min, on arrondit au supérieur,
     * sinon on arrondit à l'inférieur.
     * Exemples: 12:32 → 12:30 (2 min au-dessus, ≤2, arrondi inf), 12:33 → 12:35 (3 min, >2, arrondi sup)
     */
    private fun roundTimestampTo5Minutes(timestamp: Long): Long {
        val calendar = Calendar.getInstance(Locale.FRANCE)
        calendar.timeInMillis = timestamp
        
        val minutes = calendar[Calendar.MINUTE]
        val remainder = minutes % ROUNDING_INTERVAL_MINUTES
        
        val roundedMinutes = if (remainder > ROUNDING_THRESHOLD_MINUTES) {
            minutes + (ROUNDING_INTERVAL_MINUTES - remainder)
        } else {
            minutes - remainder
        }
        
        // Gérer le débordement d'heure
        calendar[Calendar.MINUTE] = roundedMinutes % 60
        calendar[Calendar.SECOND] = 0
        calendar[Calendar.MILLISECOND] = 0
        
        if (roundedMinutes >= 60) {
            calendar.add(Calendar.HOUR_OF_DAY, 1)
        }
        
        return calendar.timeInMillis
    }

    /**
     * Arrondit une durée en minutes à l'intervalle de 5 minutes le plus proche.
     * Règle : si plus de 2 minutes au-dessus d'une tranche de 5 min, on arrondit au supérieur,
     * sinon on arrondit à l'inférieur.
     * Exemples: 7 min → 5 min, 8 min → 10 min, 27 min → 25 min, 28 min → 30 min
     */
    private fun roundDurationTo5Minutes(durationMinutes: Int): Int {
        val remainder = durationMinutes % ROUNDING_INTERVAL_MINUTES
        
        return if (remainder > ROUNDING_THRESHOLD_MINUTES) {
            durationMinutes + (ROUNDING_INTERVAL_MINUTES - remainder)
        } else {
            durationMinutes - remainder
        }
    }

    fun generateCsvAndGetUri(
        context: Context,
        user: UserEntity?,
        period: OnCallPeriodEntity,
        tasks: List<TaskEntity>
    ): CsvResult {
        return try {
            val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
            val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE)

            val csvBuilder = StringBuilder()
            csvBuilder.append("Astreintier;${user?.fullName ?: "Inconnu"}\n")
            csvBuilder.append("Email;${user?.email ?: ""}\n")
            csvBuilder.append("Debut Periode;${dateFormat.format(Date(period.startDate))}\n")
            csvBuilder.append("Fin Periode;${dateFormat.format(Date(period.endDate))}\n\n")

            csvBuilder.append("Date/Heure Appel;Date de fin;Duree Appel (sec);Duree Tache (min);Nature;Deplacement necessaire;Resolut\n")

            for (task in tasks) {
                val callTimestamp = if (task.callTimestamp > 0) task.callTimestamp else task.createdAt
                
                // Arrondir la date de début
                val roundedStartTimestamp = roundTimestampTo5Minutes(callTimestamp)
                val dateStr = dateFormat.format(Date(roundedStartTimestamp))
                
                // Arrondir la durée de la tâche
                val roundedDuration = roundDurationTo5Minutes(task.taskDurationMinutes)
                
                // Calculer la date de fin arrondie : début arrondi + durée arrondie
                val roundedEndTimestamp = roundedStartTimestamp + (roundedDuration.toLong() * 60 * 1000)
                val endDateStr = dateFormat.format(Date(roundedEndTimestamp))
                
                val natureEscaped = task.nature.replace(";", ",").replace("\n", " ")
                val relocationStr = if (task.relocationNeeded) "Oui" else "Non"
                val resolvedStr = if (task.isResolved) "Oui" else "Non"

                csvBuilder.append("$dateStr;$endDateStr;${task.callDurationSeconds};$roundedDuration;$natureEscaped;$relocationStr;$resolvedStr\n")
            }

            val fileName = "astreinte_recap_${fileDateFormat.format(Date())}.csv"
            
            // 1. Sauvegarde permanente dans le dossier files de l'app (ne sera pas effacée)
            val backupDir = File(context.filesDir, "csv_exports").apply { mkdirs() }
            val backupFile = File(backupDir, fileName)
            
            // 2. Fichier temporaire pour le partage (dans cache)
            val cacheDir = File(context.cacheDir, "csv_exports").apply { mkdirs() }
            val cacheFile = File(cacheDir, fileName)
            
            // Écrire avec BOM UTF-8 pour compatibilité Excel
            val csvContent = csvBuilder.toString()
            val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) // UTF-8 BOM
            val contentBytes = csvContent.toByteArray(StandardCharsets.UTF_8)
            
            // Écrire dans les deux fichiers
            FileOutputStream(backupFile).use { it.write(bom); it.write(contentBytes) }
            FileOutputStream(cacheFile).use { it.write(bom); it.write(contentBytes) }
            
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, cacheFile)
            
            CsvResult(
                uri = uri,
                filePath = backupFile.absolutePath,
                fileName = fileName,
                success = true
            )
        } catch (e: Exception) {
            Log.e("CsvExporter", "Erreur lors de la génération du fichier CSV", e)
            CsvResult(
                uri = null,
                filePath = null,
                fileName = "",
                success = false,
                errorMessage = e.message
            )
        }
    }
}
