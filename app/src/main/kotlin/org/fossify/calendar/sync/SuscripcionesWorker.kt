package org.fossify.calendar.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fossify.calendar.helpers.Suscripciones
import java.util.concurrent.TimeUnit

/**
 * Baja las suscripciones de fuera cada 6 horas. Va aparte de la sincronizacion del calendario
 * propio a proposito: si una direccion de fuera esta caida, esto no puede tocar nada mas.
 */
class SuscripcionesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Suscripciones.actualizar(applicationContext, forzar = false)
            Result.success()
        } catch (t: Throwable) {
            // nunca en bucle: la proxima pasada lo recoge, y el calendario propio sigue igual
            Result.success()
        }
    }
}

object SuscripcionesScheduler {
    private const val PERIODICO = "calendario-suscripciones-6h"
    private const val AHORA = "calendario-suscripciones-ahora"

    fun ensurePeriodic(context: Context) {
        if (Suscripciones.todas(context).isEmpty()) {
            return
        }
        val request = PeriodicWorkRequestBuilder<SuscripcionesWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        try {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.UPDATE, request)
        } catch (t: Throwable) {
            // si WorkManager no esta listo, la revision al abrir la app lo cubre
        }
    }

    fun ahora(context: Context) {
        val request = OneTimeWorkRequestBuilder<SuscripcionesWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        try {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(AHORA, ExistingWorkPolicy.REPLACE, request)
        } catch (t: Throwable) {
            // nada
        }
    }
}
