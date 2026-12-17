package org.fossify.calendar.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2KtResult
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado del calendario con llave maestra y dos sobres.
 *
 * Los eventos se cifran con una llave maestra aleatoria que nunca cambia. Esa llave se guarda
 * dos veces, cifrada, en el telefono:
 *  - Sobre A: con la llave que sale de la contrasena del usuario (Argon2id).
 *  - Sobre B: con la llave que sale del codigo de recuperacion.
 *
 * Abrir con la contrasena usa el sobre A. Si la olvida, entra con el codigo, que abre el sobre B,
 * y pone una contrasena nueva: solo se reescribe el sobre A y los eventos no se vuelven a cifrar.
 *
 * Ni la contrasena ni el codigo se guardan. Solo se guardan las sales y los sobres.
 */
object Crypto {
    private const val ETIQUETA = "CalendarioCifrado"
    private const val PREFS = "cifrado_calendario"
    private const val SAL_A = "sal_contrasena"
    private const val SOBRE_A = "sobre_contrasena"
    private const val SAL_B = "sal_codigo"
    private const val SOBRE_B = "sobre_codigo"
    private const val SAL_A_ANTERIOR = "sal_contrasena_anterior"
    private const val SOBRE_A_ANTERIOR = "sobre_contrasena_anterior"
    private const val CODIGO_GUARDADO = "codigo_guardado"
    private const val KDF = "kdf"
    private const val MIGRACION = "migracion"
 private const val SESION = "sesion"
 private const val ALIAS_SESION = "calendario-sesion"
    private const val LARGO_LLAVE = 32
    private const val LARGO_SAL = 16
    private const val IV = 12
    private const val TAG_BITS = 128
    private const val ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // Crockford: sin I, L, O, U

    private const val ARGON_PASADAS = 3
    private const val ARGON_MEMORIA_KIB = 64 * 1024
    private const val ARGON_HILOS = 2
    private const val PBKDF2_VUELTAS = 1_000_000

    const val KDF_ARGON = "argon2id"
    const val KDF_PBKDF2 = "pbkdf2-sha256"
    const val LARGO_CODIGO = 52
    private const val FORMATO = "calendario-cifrado-v1"

    @Volatile
    private var maestra: ByteArray? = null

    @Volatile
    var ultimoTiempoKdfMs: Long = 0
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun configurada(context: Context): Boolean =
        prefs(context).getString(SOBRE_A, null) != null && prefs(context).getString(SOBRE_B, null) != null

    fun desbloqueado(): Boolean = maestra != null

    fun bloquear() {
        maestra = null
    }

    fun kdfEnUso(context: Context): String = prefs(context).getString(KDF, KDF_ARGON) ?: KDF_ARGON

    // ---------------------------------------------------------------- llaves y sobres

    private fun derivar(secreto: String, sal: ByteArray, kdf: String): Pair<ByteArray, String>? {
        val comienzo = System.currentTimeMillis()
        if (kdf == KDF_ARGON) {
            try {
                val resultado: Argon2KtResult = Argon2Kt().hash(
                    mode = Argon2Mode.ARGON2_ID,
                    password = secreto.toByteArray(Charsets.UTF_8),
                    salt = sal,
                    tCostInIterations = ARGON_PASADAS,
                    mCostInKibibyte = ARGON_MEMORIA_KIB,
                    parallelism = ARGON_HILOS,
                    hashLengthInBytes = LARGO_LLAVE,
                    version = Argon2Version.V13
                )
                ultimoTiempoKdfMs = System.currentTimeMillis() - comienzo
                return Pair(resultado.rawHashAsByteArray(), KDF_ARGON)
            } catch (t: Throwable) {
                Log.w(ETIQUETA, "Argon2id no va en este telefono, se usa PBKDF2: " + t.message)
            }
        }
        val fabrica = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val especificacion = PBEKeySpec(secreto.toCharArray(), sal, PBKDF2_VUELTAS, LARGO_LLAVE * 8)
        val bytes = fabrica.generateSecret(especificacion).encoded
        especificacion.clearPassword()
        ultimoTiempoKdfMs = System.currentTimeMillis() - comienzo
        return Pair(bytes, KDF_PBKDF2)
    }

    private fun envolver(llave: ByteArray, datos: ByteArray): String {
        val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
        cifrado.init(Cipher.ENCRYPT_MODE, SecretKeySpec(llave, "AES"))
        cifrado.updateAAD(FORMATO.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cifrado.iv + cifrado.doFinal(datos), Base64.NO_WRAP)
    }

    private fun desenvolver(llave: ByteArray, sobre: String): ByteArray? = try {
        val bruto = Base64.decode(sobre, Base64.NO_WRAP)
        if (bruto.size <= IV) {
            null
        } else {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.DECRYPT_MODE, SecretKeySpec(llave, "AES"), GCMParameterSpec(TAG_BITS, bruto, 0, IV))
            cifrado.updateAAD(FORMATO.toByteArray(Charsets.UTF_8))
            cifrado.doFinal(bruto, IV, bruto.size - IV)
        }
    } catch (t: Throwable) {
        null
    }

    private fun codificar(bytes: ByteArray): String {
        val salida = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                salida.append(ALFABETO[(buffer shr bits) and 0x1F])
            }
        }
        if (bits > 0) {
            salida.append(ALFABETO[(buffer shl (5 - bits)) and 0x1F])
        }
        return salida.toString()
    }

    /** El codigo tal como se guardo: mayusculas, sin guiones, sin espacios y sin las letras que se confunden. */
    private fun normalizarCodigo(texto: String): String? {
        val limpio = StringBuilder(LARGO_CODIGO)
        for (bruto in texto.uppercase()) {
            when (bruto) {
                'I', 'L' -> limpio.append('1')
                'O' -> limpio.append('0')
                else -> if (ALFABETO.indexOf(bruto) >= 0) limpio.append(bruto)
            }
        }
        if (limpio.length < LARGO_CODIGO) {
            return null
        }
        return limpio.substring(0, LARGO_CODIGO)
    }

    private fun decodificar(texto: String): ByteArray? {
        val limpio = ArrayList<Char>(LARGO_CODIGO)
        for (bruto in texto.uppercase()) {
            when (bruto) {
                'I', 'L' -> limpio.add('1')
                'O' -> limpio.add('0')
                else -> if (ALFABETO.indexOf(bruto) >= 0) limpio.add(bruto)
            }
        }
        if (limpio.size < LARGO_CODIGO) {
            return null
        }
        val salida = ByteArray(LARGO_LLAVE)
        var buffer = 0
        var bits = 0
        var posicion = 0
        for (letra in limpio) {
            val valor = ALFABETO.indexOf(letra)
            if (valor < 0) {
                return null
            }
            buffer = (buffer shl 5) or valor
            bits += 5
            if (bits >= 8) {
                bits -= 8
                if (posicion < LARGO_LLAVE) {
                    salida[posicion++] = ((buffer shr bits) and 0xFF).toByte()
                }
            }
        }
        return if (posicion == LARGO_LLAVE) salida else null
    }

    /** El codigo con guiones cada cinco, para leerlo y copiarlo sin equivocarse. */
    fun formatear(codigo: String): String = codigo.chunked(5).joinToString("-")

    private fun codigoNuevo(): String {
        val bytes = ByteArray(LARGO_LLAVE)
        SecureRandom().nextBytes(bytes)
        return codificar(bytes)
    }

    private fun salNueva(): ByteArray {
        val sal = ByteArray(LARGO_SAL)
        SecureRandom().nextBytes(sal)
        return sal
    }

    // ---------------------------------------------------------------- sesion

    /**
     * La llave de la sesion va envuelta con una llave del propio telefono (Android Keystore),
     * para no pedir la contrasena cada vez que la app vuelve del segundo plano. Se borra
     * cuando la app se cierra de verdad.
     */
    private fun llaveDelTelefono(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existente = almacen.getEntry(ALIAS_SESION, null) as? KeyStore.SecretKeyEntry
        if (existente != null) {
            return existente.secretKey
        }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(ALIAS_SESION, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generador.generateKey()
    }

    fun guardarSesion(context: Context) {
        val llave = maestra ?: return
        try {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.ENCRYPT_MODE, llaveDelTelefono())
            val salida = Base64.encodeToString(cifrado.iv + cifrado.doFinal(llave), Base64.NO_WRAP)
            prefs(context).edit().putString(SESION, salida).apply()
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "no se pudo guardar la sesion: " + t.message)
        }
    }

    /** Abre la sesion guardada, si la hay. Devuelve true cuando la llave queda lista. */
    fun abrirSesion(context: Context): Boolean {
        if (maestra != null) {
            return true
        }
        val guardado = prefs(context).getString(SESION, null) ?: return false
        return try {
            val bruto = Base64.decode(guardado, Base64.NO_WRAP)
            if (bruto.size <= IV) {
                return false
            }
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.DECRYPT_MODE, llaveDelTelefono(), GCMParameterSpec(TAG_BITS, bruto, 0, IV))
            val llave = cifrado.doFinal(bruto, IV, bruto.size - IV)
            if (llave.size != LARGO_LLAVE) {
                return false
            }
            maestra = llave
            Log.i(ETIQUETA, "sesion abierta sin pedir la contrasena")
            true
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "no se pudo abrir la sesion: " + t.message)
            false
        }
    }

    /** Cerrar de verdad: se tira la llave de memoria y la sesion guardada. */
    fun cerrarSesion(context: Context) {
        maestra = null
        prefs(context).edit().remove(SESION).apply()
        Log.i(ETIQUETA, "sesion cerrada")
    }

    // ---------------------------------------------------------------- uso

    /**
     * Primera vez: crea la llave maestra, el sobre de la contrasena y el sobre del codigo.
     * Devuelve el codigo de recuperacion para que se lo apunte, o null si no se pudo.
     */
    fun crear(context: Context, contrasena: String): String? {
        if (contrasena.length < 8) {
            return null
        }
        return try {
            val llaveMaestra = ByteArray(LARGO_LLAVE)
            SecureRandom().nextBytes(llaveMaestra)
            val salA = salNueva()
            val salB = salNueva()
            val codigo = codigoNuevo()
            val codigoBytes = decodificar(codigo) ?: return null
            val (llaveA, kdf) = derivar(contrasena, salA, KDF_ARGON) ?: return null
            val (llaveB, _) = derivar(codigo, salB, kdf) ?: return null
            prefs(context).edit()
                .putString(SAL_A, Base64.encodeToString(salA, Base64.NO_WRAP))
                .putString(SOBRE_A, envolver(llaveA, llaveMaestra))
                .putString(SAL_B, Base64.encodeToString(salB, Base64.NO_WRAP))
                .putString(SOBRE_B, envolver(llaveB, llaveMaestra))
                .putString(CODIGO_GUARDADO, envolver(llaveMaestra, codigoBytes))
                .putString(KDF, kdf)
                .remove(MIGRACION)
                .apply()
            maestra = llaveMaestra
            guardarSesion(context)
            subirSobres(context)
            Log.i(ETIQUETA, "calendario creado con " + kdf + " en " + ultimoTiempoKdfMs + " ms")
            codigo
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo crear: " + t.message)
            null
        }
    }

    /** Abre con la contrasena (sobre A). */
    fun desbloquear(context: Context, contrasena: String): Boolean {
        if (probarContrasena(context, contrasena, SAL_A, SOBRE_A)) {
            return true
        }
        // Si el servidor trajo otros sobres, el bueno puede ser el que teniamos antes.
        if (probarContrasena(context, contrasena, SAL_A_ANTERIOR, SOBRE_A_ANTERIOR)) {
            val p = prefs(context)
            p.edit()
                .putString(SAL_A, p.getString(SAL_A_ANTERIOR, null))
                .putString(SOBRE_A, p.getString(SOBRE_A_ANTERIOR, null))
                .apply()
            Log.i(ETIQUETA, "abierto con el sobre anterior, que era el bueno")
            return true
        }
        return false
    }

    /** Prueba una contrasena contra un par sal/sobre concreto. No usa la red. */
    private fun probarContrasena(context: Context, contrasena: String, claveSal: String, claveSobre: String): Boolean {
        val preferencias = prefs(context)
        val sal = preferencias.getString(claveSal, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val sobre = preferencias.getString(claveSobre, null) ?: return false
        return try {
            val (llave, _) = derivar(contrasena, sal, kdfEnUso(context)) ?: return false
            val llaveMaestra = desenvolver(llave, sobre) ?: return false
            maestra = llaveMaestra
            guardarSesion(context)
            Log.i(ETIQUETA, "calendario abierto con la contrasena, derivacion en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo abrir: " + t.message)
            false
        }
    }

    /**
     * Trae los sobres del servidor y los adopta si son otros, para que una contrasena cambiada
     * en otro sitio valga tambien aqui. Sin red, o si vienen incompletos, no se toca nada y se
     * sigue con la copia local. Devuelve true cuando adopto unos sobres distintos.
     *
     * Esto hace red: llamarlo siempre desde un hilo de fondo.
     */
    fun sincronizarSobres(context: Context): Boolean {
        val datos = try {
            SyncApi.clave()
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "sin red para traer los sobres: " + t.message)
            null
        } ?: return false
        val json = try {
            org.json.JSONObject(datos)
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "los sobres del servidor no son un json valido")
            return false
        }
        val salA = json.optString("salA")
        val sobreA = json.optString("sobreA")
        val salB = json.optString("salB")
        val sobreB = json.optString("sobreB")
        if (!sobreValido(salA, sobreA) || !sobreValido(salB, sobreB)) {
            Log.w(ETIQUETA, "los sobres del servidor vienen incompletos: no se tocan los de aqui")
            return false
        }
        val p = prefs(context)
        val iguales = p.getString(SAL_A, null) == salA && p.getString(SOBRE_A, null) == sobreA
        p.edit().putString(SAL_B, salB).putString(SOBRE_B, sobreB).apply()
        if (iguales) {
            return false
        }
        p.edit()
            .putString(SAL_A_ANTERIOR, p.getString(SAL_A, null))
            .putString(SOBRE_A_ANTERIOR, p.getString(SOBRE_A, null))
            .putString(SAL_A, salA)
            .putString(SOBRE_A, sobreA)
            .putString(KDF, json.optString("kdf", KDF_ARGON))
            .apply()
        Log.i(ETIQUETA, "sobres del servidor adoptados")
        return true
    }

    /** Comprobacion barata: que la sal y el sobre tengan la forma que espera el descifrado. */
    private fun sobreValido(sal: String, sobre: String): Boolean = try {
        Base64.decode(sal, Base64.NO_WRAP).size == LARGO_SAL && Base64.decode(sobre, Base64.NO_WRAP).size > IV
    } catch (t: Throwable) {
        false
    }

    /** Abre con el codigo de recuperacion (sobre B). Sirve para cuando olvido la contrasena. */
    fun abrirConCodigo(context: Context, codigo: String): Boolean {
        val preferencias = prefs(context)
        val salB = preferencias.getString(SAL_B, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val sobreB = preferencias.getString(SOBRE_B, null) ?: return false
        return try {
            val canonico = normalizarCodigo(codigo) ?: return false
            val (llaveB, _) = derivar(canonico, salB, kdfEnUso(context)) ?: return false
            val llaveMaestra = desenvolver(llaveB, sobreB) ?: return false
            maestra = llaveMaestra
            guardarSesion(context)
            Log.i(ETIQUETA, "calendario abierto con el codigo de recuperacion en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo abrir con el codigo: " + t.message)
            false
        }
    }

    /**
     * Cambia la contrasena: comprueba la vieja y reescribe solo el sobre A con la nueva.
     * Los eventos no se vuelven a cifrar.
     */
    fun cambiar(context: Context, vieja: String, nueva: String): Boolean {
        if (nueva.length < 8) {
            return false
        }
        val preferencias = prefs(context)
        val salA = preferencias.getString(SAL_A, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val sobreA = preferencias.getString(SOBRE_A, null) ?: return false
        return try {
            val (llaveVieja, _) = derivar(vieja, salA, kdfEnUso(context)) ?: return false
            val llaveMaestra = desenvolver(llaveVieja, sobreA) ?: return false
            ponerContrasena(context, llaveMaestra, nueva)
            Log.i(ETIQUETA, "contrasena cambiada en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo cambiar la contrasena: " + t.message)
            false
        }
    }

    /** Pone una contrasena nueva teniendo la llave maestra en memoria (tras entrar con el codigo). */
    fun ponerContrasena(context: Context, llaveMaestra: ByteArray, nueva: String): Boolean {
        if (nueva.length < 8) {
            return false
        }
        return try {
            val salA = salNueva()
            val (llaveA, kdf) = derivar(nueva, salA, KDF_ARGON) ?: return false
            prefs(context).edit()
                .putString(SAL_A, Base64.encodeToString(salA, Base64.NO_WRAP))
                .putString(SOBRE_A, envolver(llaveA, llaveMaestra))
                .putString(KDF, kdf)
                .apply()
            maestra = llaveMaestra
            subirSobres(context)
            true
        } catch (t: Throwable) {
            false
        }
    }

    fun ponerContrasena(context: Context, nueva: String): Boolean {
        val llaveMaestra = maestra ?: return false
        return ponerContrasena(context, llaveMaestra, nueva)
    }

    /** El codigo de recuperacion, para verlo o para enseñarlo. Necesita estar desbloqueado. */
    fun codigoActual(context: Context): String? {
        val llaveMaestra = maestra ?: return null
        val guardado = prefs(context).getString(CODIGO_GUARDADO, null) ?: return null
        val bytes = desenvolver(llaveMaestra, guardado) ?: return null
        return codificar(bytes)
    }

    /** Genera un codigo nuevo: reescribe el sobre B y deja inservible el anterior. */
    fun generarCodigoNuevo(context: Context): String? {
        val llaveMaestra = maestra ?: return null
        return try {
            val codigo = codigoNuevo()
            val bytes = decodificar(codigo) ?: return null
            val salB = salNueva()
            val (llaveB, _) = derivar(codigo, salB, kdfEnUso(context)) ?: return null
            prefs(context).edit()
                .putString(SAL_B, Base64.encodeToString(salB, Base64.NO_WRAP))
                .putString(SOBRE_B, envolver(llaveB, llaveMaestra))
                .putString(CODIGO_GUARDADO, envolver(llaveMaestra, bytes))
                .apply()
            subirSobres(context)
            Log.i(ETIQUETA, "codigo de recuperacion nuevo generado")
            codigo
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------- datos

    fun cifrar(blobClaro: String): String? {
        val llaveMaestra = maestra ?: return null
        return try {
            envolver(llaveMaestra, blobClaro.toByteArray(Charsets.UTF_8))
        } catch (t: Throwable) {
            null
        }
    }

    fun descifrar(blob: String): String? {
        val llaveMaestra = maestra ?: return null
        val bytes = desenvolver(llaveMaestra, blob) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    // ---------------------------------------------------------------- sobres en el servidor

    /** Los sobres en texto, para guardarlos junto a los datos (van cifrados, el servidor no los lee). */
    fun sobres(context: Context): String {
        val p = prefs(context)
        val json = org.json.JSONObject()
        json.put("salA", p.getString(SAL_A, "") ?: "")
        json.put("sobreA", p.getString(SOBRE_A, "") ?: "")
        json.put("salB", p.getString(SAL_B, "") ?: "")
        json.put("sobreB", p.getString(SOBRE_B, "") ?: "")
        json.put("codigo", p.getString(CODIGO_GUARDADO, "") ?: "")
        json.put("kdf", kdfEnUso(context))
        return json.toString()
    }

    private fun subirSobres(context: Context) {
        // En segundo plano: esto se llama desde el dialogo, y Android no deja usar la red en el hilo principal.
        val application = context.applicationContext
        val cuerpo = sobres(application)
        Thread {
            try {
                if (SyncApi.guardarClave(cuerpo)) {
                    Log.i(ETIQUETA, "sobres guardados en el servidor")
                } else {
                    Log.w(ETIQUETA, "no se pudieron guardar los sobres en el servidor")
                }
            } catch (t: Throwable) {
                Log.w(ETIQUETA, "sin red para guardar los sobres: " + t.message)
            }
        }.start()
    }

    /** Un telefono nuevo: trae los sobres del servidor. Devuelve true si habia. */
    fun bajarSobres(context: Context): Boolean {
        return try {
            val datos = SyncApi.clave()
            if (datos.isNullOrBlank() || datos == "null") return false
            val json = org.json.JSONObject(datos)
            prefs(context).edit()
                .putString(SAL_A, json.optString("salA"))
                .putString(SOBRE_A, json.optString("sobreA"))
                .putString(SAL_B, json.optString("salB"))
                .putString(SOBRE_B, json.optString("sobreB"))
                .putString(CODIGO_GUARDADO, json.optString("codigo"))
                .putString(KDF, json.optString("kdf", KDF_ARGON))
                .apply()
            Log.i(ETIQUETA, "sobres traidos del servidor")
            configurada(context)
        } catch (t: Throwable) {
            Log.w(ETIQUETA, "no se pudieron traer los sobres: " + t.message)
            false
        }
    }

    fun migracionHecha(context: Context): Boolean = prefs(context).getInt(MIGRACION, 0) >= 1

    fun marcarMigracionHecha(context: Context) {
        prefs(context).edit().putInt(MIGRACION, 1).apply()
    }
}
