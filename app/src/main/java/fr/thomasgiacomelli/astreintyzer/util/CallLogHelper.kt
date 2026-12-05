package fr.thomasgiacomelli.astreintyzer.util

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import android.util.Log
import fr.thomasgiacomelli.astreintyzer.data.entity.TaskEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object CallLogHelper {

    data class CallLogEntry(
        val number: String,
        val name: String,
        val date: Long,
        val duration: Long,
        val type: Int
    ) {
        val displayName: String
            get() = if (name.isNotBlank()) name else number

        val formattedDate: String
            get() = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(date))

        val formattedDuration: String
            get() {
                val min = duration / 60
                val sec = duration % 60
                return if (min > 0) "${min}min ${sec}s" else "${sec}s"
            }

        val isIncoming: Boolean
            get() = type == CallLog.Calls.INCOMING_TYPE

        val isOutgoing: Boolean
            get() = type == CallLog.Calls.OUTGOING_TYPE

        val isMissed: Boolean
            get() = type == CallLog.Calls.MISSED_TYPE
    }

    /**
     * Récupère tous les appels (entrants, sortants, manqués) pendant la période d'astreinte
     */
    fun getCallsForPeriod(
        context: Context,
        periodStart: Long,
        periodEnd: Long
    ): List<CallLogEntry> {
        val calls = mutableListOf<CallLogEntry>()

        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.TYPE
        )

        val selection = "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?"
        val selectionArgs = arrayOf(periodStart.toString(), periodEnd.toString())

        val sortOrder = "${CallLog.Calls.DATE} DESC"

        val cursor: Cursor? = try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )
        } catch (e: Exception) {
            Log.e("CallLogHelper", "Erreur lecture journal d'appels", e)
            null
        }

        cursor?.use { c ->
            val numberIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
            val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
            val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
            val durationIdx = c.getColumnIndex(CallLog.Calls.DURATION)
            val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)

            while (c.moveToNext()) {
                val number = c.getString(numberIdx) ?: ""
                val name = c.getString(nameIdx) ?: ""
                val date = c.getLong(dateIdx)
                val duration = c.getLong(durationIdx)
                val type = c.getInt(typeIdx)

                calls.add(CallLogEntry(number, name, date, duration, type))
            }
        }

        return calls
    }

    /**
     * Vérifie si un appel existe déjà en tant que tâche (même timestamp + durée)
     */
    fun isCallAlreadyImported(
        existingTasks: List<TaskEntity>,
        callTimestamp: Long,
        callDurationSeconds: Long
    ): Boolean {
        return existingTasks.any { task ->
            // Tolérance de 30 secondes pour le timestamp et durée exacte
            val timeDiff = abs(task.callTimestamp - callTimestamp)
            timeDiff <= 30_000 && task.callDurationSeconds == callDurationSeconds
        }
    }

    /**
     * Filtre les appels pour ne garder que ceux qui ne sont pas déjà importés
     */
    fun filterNewCalls(
        allCalls: List<CallLogEntry>,
        existingTasks: List<TaskEntity>
    ): List<CallLogEntry> {
        return allCalls.filter { call ->
            !isCallAlreadyImported(existingTasks, call.date, call.duration)
        }
    }

    /**
     * Filtre les appels pour identifier ceux déjà importés
     */
    fun filterAlreadyImportedCalls(
        allCalls: List<CallLogEntry>,
        existingTasks: List<TaskEntity>
    ): List<CallLogEntry> {
        return allCalls.filter { call ->
            isCallAlreadyImported(existingTasks, call.date, call.duration)
        }
    }
}
