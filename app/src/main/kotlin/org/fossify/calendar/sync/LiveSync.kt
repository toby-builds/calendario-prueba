package org.fossify.calendar.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.fossify.calendar.BuildConfig
import java.util.concurrent.TimeUnit

/**
 * Conexion viva con el servidor del calendario. Mientras la app esta abierta no se pregunta nada:
 * el servidor avisa por aqui cuando hay un cambio y entonces se hace una sola bajada.
 * Con la app cerrada no hay conexion ni procesos en segundo plano.
 */
object LiveSync {
    private var socket: WebSocket? = null
    private var client: OkHttpClient? = null

    @Volatile
    private var connected = false

    // Cierto entre stop() y el siguiente start(): el cierre del socket dispara onClosed, y sin
    // esta bandera el reintento automatico volveria a conectar justo cuando la app se cerro.
    @Volatile
    private var parado = false

    private val handler = Handler(Looper.getMainLooper())
    private var intentos = 0
    private var appCtx: Context? = null

    private fun httpClient(): OkHttpClient {
        client?.let { return it }
        val built = OkHttpClient.Builder()
            .pingInterval(25, TimeUnit.SECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
        client = built
        return built
    }

    private fun wsUrl(): String {
        val base = BuildConfig.SYNC_BASE_URL.trim().trimEnd('/')
        val secure = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        return "$secure/api/ws"
    }

    @Volatile
    private var socketDesde = 0L

    fun start(context: Context) {
        parado = false
        if (!SyncApi.isConfigured() || connected) {
            return
        }
        // Socket zombi: existe, lleva mas de un minuto sin conectar y nadie lo cerro.
        // El margen es importante: cancelar uno que aun esta conectando dispara onFailure,
        // que vuelve a llamar aqui, y eso se convierte en un bucle de reconexiones.
        if (socket != null) {
            val edad = System.currentTimeMillis() - socketDesde
            if (edad < 60_000L) {
                return
            }
            try {
                socket?.cancel()
            } catch (t: Throwable) {
                // ya estaba muerto
            }
            socket = null
        }
        socketDesde = System.currentTimeMillis()
        val appContext = context.applicationContext
        appCtx = appContext
        val request = Request.Builder()
            .url(wsUrl())
            .addHeader("Authorization", "Bearer " + BuildConfig.SYNC_TOKEN)
            .build()
        socket = httpClient().newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected = true
                intentos = 0
                // Puesta al dia: si mientras estaba desconectado llego algo, esto lo recoge.
                // pullOnOpen lleva su propio freno de 30 s, asi que un telefono que conecta y
                // desconecta en bucle no dispara una bajada por cada intento.
                try {
                    appContext?.let { SyncScheduler.pullOnOpen(it) }
                } catch (t: Throwable) {
                    // si falla, la siguiente bajada normal lo recoge
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                // Si el aviso trae el cambio dentro, se aplica en el acto.
                try {
                    val json = org.json.JSONObject(text)
                    val arr = json.optJSONArray("events")
                    if (arr != null && arr.length() > 0) {
                        val eventos = ArrayList<RemoteEvent>(arr.length())
                        for (i in 0 until arr.length()) {
                            eventos.add(RemoteEvent.fromJson(arr.getJSONObject(i)))
                        }
                        SyncRunner.applyPush(appContext, eventos)
                        return
                    }
                } catch (t: Throwable) {
                    // aviso raro: se cae al camino de siempre
                }
                if (text.contains("changed")) {
                    SyncScheduler.pullNow(appContext)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected = false
                socket = null
                reconectar()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected = false
                socket = null
                reconectar()
            }
        })
    }

    /** Reintenta con espera creciente: 2 s, 4 s, 8 s... hasta 2 minutos. Asi el aviso no se pierde si el socket cae. */
    private fun reconectar() {
        if (parado) {
            return
        }
        val ctx = appCtx ?: return
        intentos = (intentos + 1).coerceAtMost(7)
        val espera = minOf(120_000L, 2_000L * (1L shl (intentos - 1)))
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ start(ctx) }, espera)
    }

    fun isConnected(): Boolean = connected

    fun stop() {
        parado = true
        handler.removeCallbacksAndMessages(null)
        try {
            socket?.close(1000, "bye")
        } catch (t: Throwable) {
            // ya estaba cerrada
        }
        socket = null
        connected = false
    }
}
