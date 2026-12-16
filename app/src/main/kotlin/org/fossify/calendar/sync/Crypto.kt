package org.fossify.calendar.sync

import android.content.Context
import android.util.Base64
import android.util.Log
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2KtResult
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado del calendario, con la contrasena del usuario como llave (como Proton Pass).
 *
 * La llave de los datos no se guarda en ningun sitio: se deriva de la contrasena cada vez que
 * se abre la app, con Argon2id y una sal aleatoria que se guarda junto a los datos. En el
 * telefono solo quedan la sal y un comprobante (un texto conocido cifrado con la llave) para
 * saber si la contrasena es la buena. La contrasena no se guarda ni se manda a ningun lado.
 *
 * Mientras la app esta abierta, la llave vive en memoria. Al cerrarla, se pierde: hay que
 * volver a escribir la contrasena.
 */
object Crypto {
    private const val ETIQUETA = "CalendarioCifrado"
    private const val PREFS = "cifrado_calendario"
    private const val SAL = "sal"
    private const val COMPROBANTE = "comprobante"
    private const val KDF = "kdf"
    private const val MIGRACION = "migracion"
    private const val LARGO_LLAVE = 32
    private const val LARGO_SAL = 16
    private const val IV = 12
    private const val TAG_BITS = 128
    private const val CONOCIDO = "calendario-abierto"

    // Argon2id: 3 pasadas, 64 MiB, 2 hilos. Caro de adivinar, comodo de abrir.
    private const val ARGON_PASADAS = 3
    private const val ARGON_MEMORIA_KIB = 64 * 1024
    private const val ARGON_HILOS = 2
    // Plan B si el telefono no puede con Argon2id: PBKDF2 con un millon de vueltas.
    private const val PBKDF2_VUELTAS = 1_000_000

    const val KDF_ARGON = "argon2id"
    const val KDF_PBKDF2 = "pbkdf2-sha256"

    @Volatile
    private var llave: SecretKey? = null

    @Volatile
    var ultimoTiempoKdfMs: Long = 0
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Hay contrasena puesta: existen sal y comprobante. */
    fun configurada(context: Context): Boolean =
        prefs(context).getString(SAL, null) != null && prefs(context).getString(COMPROBANTE, null) != null

    /** La llave esta en memoria: se puede leer y escribir sin volver a pedir la contrasena. */
    fun desbloqueado(): Boolean = llave != null

    fun bloquear() {
        llave = null
    }

    fun kdfEnUso(context: Context): String = prefs(context).getString(KDF, KDF_ARGON) ?: KDF_ARGON

    /** Deriva la llave. Devuelve null si el telefono no puede con Argon2id (se cae a PBKDF2). */
    private fun derivar(contrasena: String, sal: ByteArray, kdf: String): Pair<ByteArray, String>? {
        val comienzo = System.currentTimeMillis()
        if (kdf == KDF_ARGON) {
            try {
                val resultado: Argon2KtResult = Argon2Kt().hashPasswordByteArray(
                    password = contrasena.toByteArray(Charsets.UTF_8),
                    salt = sal,
                    tCostInIterations = ARGON_PASADAS,
                    mCostInKibibyte = ARGON_MEMORIA_KIB,
                    parallelism = ARGON_HILOS,
                    hashLengthInBytes = LARGO_LLAVE,
                    mode = Argon2Mode.ARGON2_ID,
                    version = Argon2Version.V13
                )
                ultimoTiempoKdfMs = System.currentTimeMillis() - comienzo
                return Pair(resultado.rawHashAsByteArray(), KDF_ARGON)
            } catch (t: Throwable) {
                Log.w(ETIQUETA, "Argon2id no va en este telefono, se usa PBKDF2: " + t.message)
            }
        }
        val fabrica = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val especificacion = PBEKeySpec(contrasena.toCharArray(), sal, PBKDF2_VUELTAS, LARGO_LLAVE * 8)
        val bytes = fabrica.generateSecret(especificacion).encoded
        especificacion.clearPassword()
        ultimoTiempoKdfMs = System.currentTimeMillis() - comienzo
        return Pair(bytes, KDF_PBKDF2)
    }

    private fun comprobante(clave: ByteArray): String {
        val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
        cifrado.init(Cipher.ENCRYPT_MODE, SecretKeySpec(clave, "AES"))
        val salida = cifrado.iv + cifrado.doFinal(CONOCIDO.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(salida, Base64.NO_WRAP)
    }

    private fun comprobanteAbre(clave: ByteArray, guardado: String): Boolean = try {
        val bruto = Base64.decode(guardado, Base64.NO_WRAP)
        if (bruto.size <= IV) {
            false
        } else {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.DECRYPT_MODE, SecretKeySpec(clave, "AES"), GCMParameterSpec(TAG_BITS, bruto, 0, IV))
            String(cifrado.doFinal(bruto, IV, bruto.size - IV), Charsets.UTF_8) == CONOCIDO
        }
    } catch (t: Throwable) {
        false
    }

    /** Primera vez: crea la contrasena. Devuelve false si no se pudo. */
    fun crear(context: Context, contrasena: String): Boolean {
        if (contrasena.length < 8) {
            return false
        }
        return try {
            val sal = ByteArray(LARGO_SAL)
            SecureRandom().nextBytes(sal)
            val (clave, kdf) = derivar(contrasena, sal, KDF_ARGON) ?: return false
            prefs(context).edit()
                .putString(SAL, Base64.encodeToString(sal, Base64.NO_WRAP))
                .putString(KDF, kdf)
                .putString(COMPROBANTE, comprobante(clave))
                .remove(MIGRACION)
                .apply()
            llave = SecretKeySpec(clave, "AES")
            Log.i(ETIQUETA, "contrasena creada con " + kdf + " en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo crear la contrasena: " + t.message)
            false
        }
    }

    /** Abre el calendario con la contrasena. Devuelve false si no es la buena. */
    fun desbloquear(context: Context, contrasena: String): Boolean {
        val preferencias = prefs(context)
        val sal = preferencias.getString(SAL, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val guardado = preferencias.getString(COMPROBANTE, null) ?: return false
        return try {
            val (clave, _) = derivar(contrasena, sal, kdfEnUso(context)) ?: return false
            if (!comprobanteAbre(clave, guardado)) {
                Log.w(ETIQUETA, "contrasena incorrecta")
                return false
            }
            llave = SecretKeySpec(clave, "AES")
            Log.i(ETIQUETA, "calendario abierto, derivacion en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo abrir: " + t.message)
            false
        }
    }

    /**
     * Cambia la contrasena: comprueba la vieja, crea sal nueva y deja marcado que hay que
     * volver a cifrar y subir todo con la llave nueva.
     */
    fun cambiar(context: Context, vieja: String, nueva: String): Boolean {
        if (nueva.length < 8 || !desbloquear(context, vieja)) {
            return false
        }
        return try {
            val sal = ByteArray(LARGO_SAL)
            SecureRandom().nextBytes(sal)
            val (clave, kdf) = derivar(nueva, sal, KDF_ARGON) ?: return false
            prefs(context).edit()
                .putString(SAL, Base64.encodeToString(sal, Base64.NO_WRAP))
                .putString(KDF, kdf)
                .putString(COMPROBANTE, comprobante(clave))
                .remove(MIGRACION)
                .apply()
            llave = SecretKeySpec(clave, "AES")
            Log.i(ETIQUETA, "contrasena cambiada con " + kdf + " en " + ultimoTiempoKdfMs + " ms")
            true
        } catch (t: Throwable) {
            Log.e(ETIQUETA, "no se pudo cambiar la contrasena: " + t.message)
            false
        }
    }

    /** Devuelve el bloque cifrado en base64, o null si el calendario esta cerrado. */
    fun cifrar(blobClaro: String): String? {
        val clave = llave ?: return null
        return try {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.ENCRYPT_MODE, clave)
            Base64.encodeToString(cifrado.iv + cifrado.doFinal(blobClaro.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        } catch (t: Throwable) {
            null
        }
    }

    /** Abre un bloque del servidor. Devuelve null si no se puede (cerrado o bloque raro). */
    fun descifrar(blob: String): String? {
        val clave = llave ?: return null
        return try {
            val bruto = Base64.decode(blob, Base64.NO_WRAP)
            if (bruto.size <= IV) {
                return null
            }
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(TAG_BITS, bruto, 0, IV))
            String(cifrado.doFinal(bruto, IV, bruto.size - IV), Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }

    fun migracionHecha(context: Context): Boolean = prefs(context).getInt(MIGRACION, 0) >= 1

    fun marcarMigracionHecha(context: Context) {
        prefs(context).edit().putInt(MIGRACION, 1).apply()
    }
}
