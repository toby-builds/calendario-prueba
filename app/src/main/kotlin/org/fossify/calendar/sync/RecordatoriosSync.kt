package org.fossify.calendar.sync

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.recordatoriosDB
import org.fossify.calendar.extensions.updateWidgets
import org.fossify.calendar.models.Recordatorio
import org.fossify.commons.helpers.ensureBackgroundThread

/**
 * Los recordatorios dentro del calendario: solo ver y marcar hecho.
 *
 * Se leen del servidor de Recordatorios por la puerta del worker del calendario (la llave de
 * Recordatorios no viaja en el telefono) y se guardan como copia local para que el widget los
 * tenga aunque la app este cerrada.
 */
object RecordatoriosSync {
    /** El mismo tema de Firebase al que avisa el servidor de Recordatorios en cada cambio. */
    const val TEMA = "recordatorios"

    /** Apunta la app a ese tema: asi el aviso llega con la app cerrada y el telefono bloqueado. */
    fun suscribir() {
        try {
            FirebaseMessaging.getInstance().subscribeToTopic(TEMA)
        } catch (t: Throwable) {
            // sin servicios de Google (emulador) no hay tema: la bajada de los 15 minutos lo cubre
        }
    }

    /** Baja los cambios nuevos y los deja en la copia local. Nunca lanza. */
    fun pullAhora(context: Context) {
        if (!SyncApi.isConfigured()) {
            return
        }
        ensureBackgroundThread {
            try {
                val ctx = context.applicationContext
                val cursor = ctx.config.recordatoriosCursor
                val (nuevoCursor, cambios) = SyncApi.pullRecordatorios(cursor)
                val dao = ctx.recordatoriosDB
                for (cambio in cambios) {
                    if (cambio.id.isBlank()) {
                        continue
                    }
                    val actual = dao.getPorId(cambio.id)
                    if (actual != null && cambio.updatedAt in 1 until actual.updatedAt) {
                        continue
                    }
                    dao.insertOrUpdate(
                        Recordatorio(
                            id = cambio.id,
                            title = cambio.title,
                            dueAt = cambio.dueAt,
                            notes = cambio.notes,
                            kind = cambio.kind,
                            rule = cambio.rule,
                            rev = cambio.rev,
                            updatedAt = cambio.updatedAt,
                            borrado = if (cambio.borrado) 1 else 0
                        )
                    )
                }
                ctx.config.recordatoriosCursor = nuevoCursor
                ctx.updateWidgets()
            } catch (t: Throwable) {
                // sin red o sin llave: se queda lo que ya habia y se reintenta en la proxima
            }
        }
    }

    /**
     * Marca hecho desde el calendario. Si el recordatorio repite, se pasa a la proxima fecha
     * en vez de borrarlo (si no, se caeria la serie entera); si no repite, se borra.
     */
    fun marcarHecho(context: Context, recordatorio: Recordatorio, siguienteFecha: Long?): Boolean {
        val hecho = if (siguienteFecha != null) {
            SyncApi.moverRecordatorio(recordatorio.id, recordatorio.rev, siguienteFecha)
        } else {
            SyncApi.marcarRecordatorioHecho(recordatorio.id, recordatorio.rev)
        }
        if (hecho) {
            pullAhora(context)
        }
        return hecho
    }
}
