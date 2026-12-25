package org.fossify.calendar.sync

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withContext
import org.fossify.calendar.BuildConfig
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.scheduleAllEvents
import org.fossify.calendar.extensions.scheduleNextEventReminder
import org.fossify.calendar.extensions.updateWidgets
import org.fossify.calendar.helpers.ACTION_EVENTS_CHANGED
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.Suscripciones
import org.fossify.calendar.helpers.Categorias
import org.fossify.calendar.helpers.LOCAL_CALENDAR_ID
import org.fossify.calendar.helpers.REMINDER_NOTIFICATION
import org.fossify.calendar.models.Event
import org.json.JSONObject

/**
 * El trabajo de verdad: sube lo pendiente y baja lo que cambió en el servidor.
 * Se llama de dos formas: desde el worker (app cerrada, cada 15 minutos) y directamente
 * al abrir la app, en un hilo aparte, sin pasar por la cola del sistema.
 * Sin cifrado: el servidor guarda los eventos en claro.
 */
internal object SyncRunner {
    private const val ETIQUETA = "CalendarioSync"
    const val MODE_PUSH = "push"
    const val MODE_PULL = "pull"

    /**
     * Bloquea el hilo que lo llama. Synchronized para que una bajada al abrir y el worker
     * de fondo no inserten el mismo evento dos veces.
     */
    @Synchronized
    fun run(context: Context, mode: String) {
        if (!SyncApi.isConfigured()) {
            return
        }
        val ctx = context.applicationContext
        // Sin llave no se baja nada: lo que viene del servidor esta cifrado.
        // La sesion guardada se abre aqui: el aviso de Google y la bajada de fondo corren con la
        // app cerrada y antes nadie abria la llave fuera de la pantalla principal.
        if (!Crypto.desbloqueado() && !Crypto.abrirSesion(ctx)) {
            return
        }
        flushDeletes(ctx)
        if (mode == MODE_PULL) {
            // Primera bajada tras actualizar la app: completa desde cero. Repara copias locales
            // viejas que el cursor ya dejo atras y que nunca se enteraron de un borrado.
            val versionCambiada = ctx.config.syncLastVersion != BuildConfig.VERSION_CODE
            // Los eventos de las suscripciones no vienen del servidor: no pueden forzar una bajada
            // completa ni borrarse por una lapida.
            val deSuscripcion = Suscripciones.ids(ctx)
            val hayHuerfanas = ctx.eventsDB.getAllEvents()
                .any { it.serverId.isEmpty() && !deSuscripcion.contains(it.calendarId) }
            // Copias guardadas con fechas imposibles (unidades viejas): tambien obligan a
            // una bajada completa, sin depender de acordarse de subir el numero de version.
            val hayFechasAbsurdas = ctx.eventsDB.getAllEvents().any { e ->
                val anio = Formatter.getDateTimeFromTS(e.startTS).year
                anio > 2100 || anio < 1900
            }
            val forzarCompleta = ctx.config.syncForzarCompleta
            if (forzarCompleta) {
                ctx.config.syncForzarCompleta = false
            }
            val completa = versionCambiada || hayHuerfanas || hayFechasAbsurdas || forzarCompleta
            val since = if (completa) 0L else ctx.config.syncLastTS
            val (serverNow, remote) = SyncApi.pull(since)
            ctx.config.syncLastVersion = BuildConfig.VERSION_CODE
            val minFailedUpdated = applyRemote(ctx, remote)
            if (minFailedUpdated != null) {
                CrashReporter.reportar("sincronizacion: eventos sin aplicar en la bajada. " + (ctx.config.syncFailedEvents ?: ""))
                val candidate = minFailedUpdated - 1L
                val lowerBound = serverNow - 1000L
                ctx.config.syncLastTS = if (candidate < lowerBound) candidate else maxOf(since, lowerBound)
            } else {
                ctx.config.syncLastTS = maxOf(since, serverNow - 1000L)
            }
            if (remote.isNotEmpty()) {
                // La vista abierta se dibujo antes de que terminara la bajada: hay que redibujarla.
                avisarPantalla(ctx)
            }
        }
        // Sube lo pendiente: al abrir, solo si un envío anterior quedó a medias (sin red).
        // Y cifra lo que haya quedado en claro: el cifrado es automatico, sin boton ni preguntas.
        val resultado = cifrarTodo(ctx)
        if (resultado.cifrados > 0) {
            avisarCifrado(ctx, resultado.cifrados)
        }
        pushLocal(ctx)
        ctx.updateWidgets()
    }

    /** El aviso del canal trae el cambio dentro: se aplica tal cual, sin preguntar nada. */
    @Synchronized
    fun applyPush(context: Context, remote: List<RemoteEvent>) {
        if (!SyncApi.isConfigured() || remote.isEmpty()) {
            return
        }
        val ctx = context.applicationContext
        applyRemote(ctx, remote)
        avisarPantalla(ctx)
        ctx.updateWidgets()
        // Despues de aplicar hay que volver a armar la alarma exacta de cada evento:
        // hasta ahora solo se armaban al abrir la app.
        runCatching { ctx.scheduleAllEvents() }
    }

    /** Vuelve a programar la alarma de cada evento. Lo pide el vigilante al rearmar. */
    fun rearmar(context: Context) {
        runCatching { context.applicationContext.scheduleAllEvents() }
    }

    private fun avisarPantalla(context: Context) {
        try {
            context.sendBroadcast(Intent(ACTION_EVENTS_CHANGED).setPackage(context.packageName))
        } catch (t: Throwable) {
            // sin pantalla abierta no hay nadie escuchando: no pasa nada
        }
    }

    private fun flushDeletes(context: Context) {
        val pending = context.config.syncPendingDeletes
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (pending.isEmpty()) {
            return
        }
        val done = ArrayList<String>()
        for (id in pending) {
            try {
                SyncApi.tombstone(id)
                done.add(id)
            } catch (e: Exception) {
                // se reintenta en la próxima pasada
            }
        }
        if (done.isNotEmpty()) {
            context.config.syncPendingDeletes = pending.filterNot { done.contains(it) }.joinToString(",")
        }
    }

    private fun registrarFalloDescifrado(context: Context, eventId: String, updatedAt: Long, motivo: String) {
        try {
            val ahora = System.currentTimeMillis()
            val json = JSONObject().apply {
                put("id", eventId)
                put("updatedAt", updatedAt)
                put("motivo", motivo)
                put("tiempo", ahora)
            }
            val actualStr = context.config.syncFailedEvents ?: ""
            val lista = actualStr.split("|||")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()
            lista.add(json.toString())
            if (lista.size > 20) {
                val recortada = lista.takeLast(20)
                context.config.syncFailedEvents = recortada.joinToString("|||")
            } else {
                context.config.syncFailedEvents = lista.joinToString("|||")
            }
            Log.w(ETIQUETA, "Fallo al aplicar evento id=$eventId updatedAt=$updatedAt motivo=$motivo")
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "Error guardando fallo de sincronizacion", t)
        }
    }

    private fun applyRemote(context: Context, remote: List<RemoteEvent>): Long? {
        var minFailedUpdated: Long? = null
        for (crudo in remote) {
            // El contenido llega cifrado: se abre aqui, en el telefono, con la llave guardada.
            val r = conClaro(context, crudo)
            if (r == null) {
                registrarFalloDescifrado(context, crudo.id, crudo.updatedAt, "conClaro devolvio null")
                if (minFailedUpdated == null || crudo.updatedAt < minFailedUpdated) {
                    minFailedUpdated = crudo.updatedAt
                }
                continue
            }
            val local = context.eventsDB.getEventWithServerId(r.id)
            if (r.deleted) {
                if (local != null) {
                    local.id?.let { context.eventsDB.deleteEvents(listOf(it)) }
                } else {
                    // Copias viejas sin identificador de servidor (de versiones anteriores):
                    // se reconocen por titulo y hora de inicio. Si no, no habria forma de borrarlas.
                    // Nunca se borra una copia local que este pendiente de subir: un evento
                    // recien creado por el no puede desaparecer porque llegue una lapida.
                    val huerfana = context.eventsDB.getAllEvents().firstOrNull {
                        it.serverId.isEmpty() && it.dirty == 0 && it.title == r.title &&
                            it.startTS == r.startTS / 1000L &&
                            !Suscripciones.esDeSuscripcion(context, it.calendarId)
                    }
                    huerfana?.id?.let { context.eventsDB.deleteEvents(listOf(it)) }
                }
                continue
            }
            val calendarId = resolveCalendarId(context, r.category)
            if (local == null) {
                val event = Event(
                    id = null,
                    // El servidor manda milisegundos; la app guarda segundos.
                    startTS = r.startTS / 1000L,
                    endTS = r.endTS / 1000L,
                    title = r.title,
                    location = r.location,
                    description = r.description,
                    reminder1Minutes = r.reminderMinutes,
                    reminder1Type = REMINDER_NOTIFICATION,
                    flags = r.flags,
                    scene = r.scene,
                    calendarId = calendarId,
                    lastUpdated = r.updatedAt,
                    serverId = r.id,
                    dirty = 0,
                )
                event.id = context.eventsDB.insertOrUpdate(event)
                // La alarma normal del evento (recordatorio) se programa igual que siempre.
                context.scheduleNextEventReminder(event, false)
                // Sin cortinilla al recibir un evento nuevo del servidor: la quito a peticion suya.
                // Los recordatorios de cada evento no se tocan.
            } else {
                local.startTS = r.startTS / 1000L
                local.endTS = r.endTS / 1000L
                local.title = r.title
                local.location = r.location
                local.description = r.description
                local.reminder1Minutes = r.reminderMinutes
                local.flags = r.flags
                local.scene = r.scene
                local.calendarId = calendarId
                local.lastUpdated = r.updatedAt
                local.serverId = r.id
                local.dirty = 0
                context.eventsDB.update(local)
                context.scheduleNextEventReminder(local, false)
            }
        }
        return minFailedUpdated
    }

    private fun pushLocal(context: Context) {
        val deSuscripcion = Suscripciones.ids(context)
        for (local in context.eventsDB.getDirtyEvents()) {
            // Lo que viene de un calendario de fuera no se sube nunca: es de solo lectura.
            if (deSuscripcion.contains(local.calendarId)) {
                local.dirty = 0
                context.eventsDB.update(local)
                continue
            }
            val sobre = sobreDe(context, local) ?: continue
            val saved = try {
                SyncApi.push(sobre)
            } catch (e: Exception) {
                null
            } ?: continue
            local.serverId = saved.id
            local.lastUpdated = saved.updatedAt
            local.dirty = 0
            context.eventsDB.update(local)
        }
    }

    /**
     * Arma el sobre que viaja al servidor: los datos en claro se convierten en un bloque
     * cifrado con la llave del telefono. El id y la fecha de cambio quedan a la vista porque
     * son lo que la sincronizacion necesita para saber que bajo.
     */
    private fun sobreDe(context: Context, local: Event): RemoteEvent? {
        val claro = RemoteEvent(
            id = local.serverId,
            // La app guarda segundos; el servidor trabaja en milisegundos.
            startTS = local.startTS * 1000L,
            endTS = local.endTS * 1000L,
            title = local.title,
            location = local.location,
            description = local.description,
            category = Categorias.nombreParaServidor(categoryName(context, local.calendarId)),
            reminderMinutes = local.reminder1Minutes,
            flags = local.flags,
            scene = local.scene,
            deleted = false,
            updatedAt = local.lastUpdated,
        )
        val cifrado = Crypto.cifrar(claro.toJson().toString()) ?: return null
        return claro.copy(enc = cifrado)
    }

    /** Abre el bloque que mando el servidor. Si viene sin cifrar (copias viejas), se usa tal cual. */
    private fun conClaro(context: Context, crudo: RemoteEvent): RemoteEvent? {
        val bloque = crudo.enc
        if (bloque.isNullOrBlank()) {
            return crudo
        }
        val claro = Crypto.descifrar(bloque) ?: return null
        return try {
            val o = JSONObject(claro)
            crudo.copy(
                startTS = o.optLong("startTS", crudo.startTS),
                endTS = o.optLong("endTS", crudo.endTS),
                title = o.optString("title", ""),
                location = o.optString("location", ""),
                description = o.optString("description", ""),
                category = o.optString("category", ""),
                reminderMinutes = o.optInt("reminderMinutes", 15),
                flags = o.optInt("flags", 0),
                scene = o.optString("scene", ""),
            )
        } catch (t: Throwable) {
            null
        }
    }

    /** Cuantos eventos del servidor siguen sin cifrar. Cero si ya se cifro todo o no hay llave. */
    fun cuantosSinCifrar(context: Context): Int {
        val ctx = context.applicationContext
        if (!Crypto.desbloqueado() || Crypto.migracionHecha(ctx)) {
            return 0
        }
        return try {
            ctx.eventsDB.getAllEvents().count { it.serverId.isNotEmpty() }
        } catch (t: Throwable) {
            0
        }
    }

    data class ResultadoCifrado(val cifrados: Int, val fallidos: Int, val pendientes: Int)

    /**
     * Cifra lo que ya estaba en el servidor en claro, en tandas de 40, y solo cuando el usuario
     * lo pide desde el boton. Devuelve el resumen. Si queda algo a medias no se marca como
     * hecho, para poder reintentarlo; volver a subir lo mismo no duplica nada porque el id manda.
     */
    fun cifrarTodo(context: Context, progreso: (hechos: Int, total: Int) -> Unit = { _, _ -> }): ResultadoCifrado {
        val ctx = context.applicationContext
        if (Crypto.migracionHecha(ctx)) {
            Log.i(ETIQUETA, "cifrar todo: ya estaba hecho")
            return ResultadoCifrado(0, 0, 0)
        }
        if (!Crypto.desbloqueado()) {
            Log.w(ETIQUETA, "cifrar todo: el calendario esta cerrado")
            return ResultadoCifrado(0, 0, cuantosSinCifrar(ctx))
        }
        val todos = ctx.eventsDB.getAllEvents().filter { it.serverId.isNotEmpty() }
        val total = todos.size
        Log.i(ETIQUETA, "cifrar todo: eventos con id de servidor = " + total)
        var subidos = 0
        var fallidos = 0
        var i = 0
        while (i < total) {
            val tanda = todos.subList(i, minOf(i + 40, total))
            val sobres = tanda.mapNotNull { local -> sobreDe(ctx, local) }
            if (sobres.isNotEmpty()) {
                try {
                    SyncApi.pushMany(sobres)
                    subidos += sobres.size
                } catch (e: Exception) {
                    Log.e(ETIQUETA, "cifrar todo: fallo el envio: " + e.message)
                    fallidos += tanda.size
                }
            }
            i += 40
            progreso(subidos, total)
        }
        val pendientes = total - subidos
        if (total > 0 && subidos == total) {
            Crypto.marcarMigracionHecha(ctx)
        }
        Log.i(ETIQUETA, "cifrar todo: terminado, cifrados=" + subidos + " fallidos=" + fallidos + " pendientes=" + pendientes)
        return ResultadoCifrado(subidos, fallidos, pendientes)
    }

    /** Un aviso corto, una sola vez y sin interrumpir: cuantos eventos quedaron cifrados. */
    private fun avisarCifrado(context: Context, cifrados: Int) {
        try {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(context, "Se cifraron " + cifrados + " eventos", android.widget.Toast.LENGTH_LONG).show()
            }
        } catch (t: Throwable) {
            // sin aviso en pantalla, el registro igual lo dice
        }
    }

    private fun resolveCalendarId(context: Context, category: String): Long {
        if (category.isBlank()) {
            return LOCAL_CALENDAR_ID
        }
        context.calendarsDB.getLocalCalendarIdWithTitle(category)?.let { return it }
        // Segundo intento sin el selector de variacion del emoji ni espacios de sobra: un emoji
        // escrito distinto no puede mandar todos los eventos al calendario Personal.
        val buscada = Categorias.claveConAlias(category)
        return context.calendarsDB.getCalendars()
            .firstOrNull { it.caldavCalendarId == 0 && Categorias.claveConAlias(it.title) == buscada }
            ?.id
            ?: LOCAL_CALENDAR_ID
    }

    private fun categoryName(context: Context, calendarId: Long): String =
        context.calendarsDB.getCalendarWithId(calendarId)?.title ?: ""
}

/** Worker de fondo: la red de seguridad de cada 15 minutos con la app cerrada. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!SyncApi.isConfigured()) {
            return@withContext Result.success()
        }
        val mode = inputData.getString(MODE) ?: SyncRunner.MODE_PULL
        try {
            SyncRunner.run(applicationContext, mode)
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val MODE = "mode"
        const val MODE_PUSH = SyncRunner.MODE_PUSH
        const val MODE_PULL = SyncRunner.MODE_PULL
    }
}

object SyncScheduler {
    private const val PUSH_WORK = "calendario-push"
    private const val LEGACY_PERIODIC = "calendario-sync-periodic"
    private const val PERIODIC = "calendario-sync-periodic-v2"

    // Evita bajar dos veces si vuelve a primer plano varias veces seguidas.
    private const val PULL_MIN_GAP_MS = 30_000L

    @Volatile
    private var lastPullAt = 0L

    /** Quita el temporizador de 15 minutos que dejó la 1.1.0. */
    fun cancelLegacyPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_PERIODIC)
    }

    /**
     * Red de seguridad: una bajada cada 15 minutos (el minimo que permite Android), aunque la app
     * este cerrada. No sustituye a la conexion viva: es lo que recoge lo que se pierda si el
     * sistema mata el servicio.
     */
    fun ensurePeriodic(context: Context) {
        if (!SyncApi.isConfigured()) {
            return
        }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(SyncWorker.MODE to SyncWorker.MODE_PULL))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Sube solo cuando él crea, edita o borra algo.
     * Primero en el acto (hilo aparte) y ademas encolado como respaldo, por si cierran la app
     * en el mismo segundo. SyncRunner esta sincronizado, asi que no se pisan ni suben dos veces.
     */
    fun pushNow(context: Context) {
        enqueue(context, SyncWorker.MODE_PUSH, PUSH_WORK)
        if (!SyncApi.isConfigured()) {
            return
        }
        val app = context.applicationContext
        Thread {
            try {
                SyncRunner.run(app, SyncRunner.MODE_PUSH)
            } catch (e: Exception) {
                // lo recoge el trabajo encolado
            }
        }.start()
    }

    /**
     * Baja en el acto, en un hilo aparte, con su propia conexión.
     * Antes se encolaba como trabajo del sistema y Android podía tardar minutos (o no ejecutarlo):
     * abrir la app programaba una bajada en vez de hacerla.
     */
    fun pullOnOpen(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastPullAt < PULL_MIN_GAP_MS) {
            return
        }
        lastPullAt = now
        pullDirect(context)
    }

    /** Bajada pedida por un aviso del servidor: sin el limite de 30 s. */
    fun pullNow(context: Context) {
        lastPullAt = System.currentTimeMillis()
        pullDirect(context)
    }

    fun pullNowFull(context: Context) {
        context.applicationContext.config.syncForzarCompleta = true
        pullNow(context)
    }

    private fun pullDirect(context: Context) {
        if (!SyncApi.isConfigured()) {
            return
        }
        val app = context.applicationContext
        Thread {
            try {
                SyncRunner.run(app, SyncRunner.MODE_PULL)
                runCatching { app.scheduleAllEvents() }
            } catch (e: Exception) {
                // sin red: lo recoge la bajada periodica
            }
        }.start()
    }

    fun pendingDelete(context: Context, serverId: String) {
        if (serverId.isBlank()) {
            return
        }
        val current = context.config.syncPendingDeletes
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != serverId }
            .plus(serverId)
        context.config.syncPendingDeletes = current.joinToString(",")
        pushNow(context)
    }

    private fun enqueue(context: Context, mode: String, name: String) {
        if (!SyncApi.isConfigured()) {
            return
        }
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(SyncWorker.MODE to mode))
            .build()
        // APPEND_OR_REPLACE: nunca cancela un envío en curso (evita crear el evento dos veces en el servidor).
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
