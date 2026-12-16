package org.fossify.calendar.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifrado del calendario.
 *
 * La llave de los datos son 32 bytes al azar que se crean una sola vez. En el telefono vive
 * envuelta por una llave del llavero de Android, asi que la app la abre sola, sin pedir nada,
 * y el widget puede pintar. El servidor no ve la llave ni el contenido: solo bloques cerrados.
 *
 * El codigo de recuperacion es esa misma llave escrita en base32 (52 caracteres). Es lo unico
 * que hace falta para abrir el calendario en un telefono nuevo.
 */
object Crypto {
    private const val ALIAS_LLAVERO = "calendario-cifrado-v1"
    private const val PREFS = "cifrado_calendario"
    private const val CLAVE_ENVUELTA = "llave_envuelta"
    private const val MIGRACION = "migracion"
    private const val ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // Crockford: sin I, L, O, U
    private const val LARGO_LLAVE = 32
    private const val IV = 12
    private const val TAG_BITS = 128

    /** 32 bytes en base32 dan 52 caracteres. */
    const val LARGO_CODIGO = 52

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun llavero(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun llaveLlavero(): SecretKey {
        val ks = llavero()
        val guardada = ks.getEntry(ALIAS_LLAVERO, null)
        if (guardada is KeyStore.SecretKeyEntry) {
            return guardada.secretKey
        }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(
                ALIAS_LLAVERO,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generador.generateKey()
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
    fun formatear(codigo: String): String =
        codigo.chunked(5).joinToString("-")

    fun hayClave(context: Context): Boolean = prefs(context).getString(CLAVE_ENVUELTA, null) != null

    /** Guarda el codigo de recuperacion. Devuelve false si no son 52 caracteres validos. */
    fun instalar(context: Context, codigo: String): Boolean {
        val bytes = decodificar(codigo) ?: return false
        return try {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.ENCRYPT_MODE, llaveLlavero())
            val envuelta = cifrado.iv + cifrado.doFinal(bytes)
            prefs(context).edit()
                .putString(CLAVE_ENVUELTA, Base64.encodeToString(envuelta, Base64.NO_WRAP))
                .apply()
            // Comprobacion inmediata: si no abre, no se guarda nada.
            llaveDatos(context) != null
        } catch (t: Throwable) {
            prefs(context).edit().remove(CLAVE_ENVUELTA).apply()
            false
        }
    }

    /** Crea una llave nueva. Solo vale para empezar de cero: lo que ya este en el servidor no se leera. */
    fun generar(context: Context): String? {
        val bytes = ByteArray(LARGO_LLAVE)
        SecureRandom().nextBytes(bytes)
        val codigo = codificar(bytes)
        return if (instalar(context, codigo)) formatear(codigo) else null
    }

    /** El codigo de recuperacion de este telefono, o null si todavia no hay llave. */
    fun codigo(context: Context): String? {
        val llave = llaveDatos(context) ?: return null
        return formatear(codificar(llave.encoded))
    }

    private fun llaveDatos(context: Context): SecretKey? {
        val guardada = prefs(context).getString(CLAVE_ENVUELTA, null) ?: return null
        return try {
            val envuelta = Base64.decode(guardada, Base64.NO_WRAP)
            if (envuelta.size <= IV) {
                return null
            }
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(
                Cipher.DECRYPT_MODE,
                llaveLlavero(),
                GCMParameterSpec(TAG_BITS, envuelta, 0, IV)
            )
            val bytes = cifrado.doFinal(envuelta, IV, envuelta.size - IV)
            javax.crypto.spec.SecretKeySpec(bytes, "AES")
        } catch (t: Throwable) {
            null
        }
    }

    /** Devuelve el bloque cifrado en base64, o null si no hay llave. */
    fun cifrar(context: Context, claro: String): String? {
        val llave = llaveDatos(context) ?: return null
        return try {
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(Cipher.ENCRYPT_MODE, llave)
            val salida = cifrado.iv + cifrado.doFinal(claro.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(salida, Base64.NO_WRAP)
        } catch (t: Throwable) {
            null
        }
    }

    fun descifrar(context: Context, blob: String): String? {
        val llave = llaveDatos(context) ?: return null
        return try {
            val datos = Base64.decode(blob, Base64.NO_WRAP)
            if (datos.size <= IV) {
                return null
            }
            val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
            cifrado.init(
                Cipher.DECRYPT_MODE,
                llave,
                GCMParameterSpec(TAG_BITS, datos, 0, IV)
            )
            String(cifrado.doFinal(datos, IV, datos.size - IV), Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }

    fun migracionHecha(context: Context): Boolean = prefs(context).getInt(MIGRACION, 0) >= 1

    fun marcarMigracionHecha(context: Context) {
        prefs(context).edit().putInt(MIGRACION, 1).apply()
    }
}
