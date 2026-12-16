package org.fossify.calendar.helpers

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lee los recordatorios de la app Recordatorios (paquete com.toby.recordatorios) por su
 * proveedor de datos, que sigue el contrato de OpenTasks. Solo lectura: aqui no se toca nada.
 *
 * Si la app no esta instalada, o el usuario no ha dado el permiso de lectura, o su proveedor
 * esta vacio, se devuelve lo que haya y la pantalla lo dice con todas las letras.
 */
object Recordatorios {
    const val PAQUETE = "com.toby.recordatorios"
    const val PERMISO_LECTURA = "com.toby.recordatorios.permission.READ_TASKS"
    private const val AUTORIDAD = "com.toby.recordatorios.tasks"

    data class Recordatorio(val id: Long, val titulo: String, val cuando: Long, val todoElDia: Boolean)

    fun instalada(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PAQUETE, 0)
        true
    } catch (t: Throwable) {
        false
    }

    fun permisoConcedido(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISO_LECTURA) == PackageManager.PERMISSION_GRANTED

    fun leer(context: Context): List<Recordatorio> {
        val salida = ArrayList<Recordatorio>()
        if (!permisoConcedido(context)) {
            return salida
        }
        val uri = Uri.parse("content://" + AUTORIDAD + "/tasks")
        val columnas = arrayOf("_id", "title", "due", "is_closed", "is_allday")
        try {
            context.contentResolver.query(uri, columnas, "is_closed = 0", null, "due ASC")?.use { cursor ->
                val iId = cursor.getColumnIndex("_id")
                val iTitulo = cursor.getColumnIndex("title")
                val iCuando = cursor.getColumnIndex("due")
                val iTodoElDia = cursor.getColumnIndex("is_allday")
                while (cursor.moveToNext()) {
                    val titulo = if (iTitulo >= 0) cursor.getString(iTitulo) ?: "" else ""
                    val cuando = if (iCuando >= 0) cursor.getLong(iCuando) else 0L
                    val id = if (iId >= 0) cursor.getLong(iId) else 0L
                    val todoElDia = iTodoElDia >= 0 && cursor.getInt(iTodoElDia) != 0
                    salida.add(Recordatorio(id, titulo, cuando, todoElDia))
                }
            }
        } catch (t: Throwable) {
            // Proveedor caido o contrato distinto: la pantalla lo dira.
        }
        return salida
    }

    fun formatear(cuando: Long, todoElDia: Boolean): String {
        if (cuando <= 0L) {
            return "sin fecha"
        }
        val patron = if (todoElDia) "EEE d MMM" else "EEE d MMM, HH:mm"
        return SimpleDateFormat(patron, Locale("es")).format(Date(cuando))
    }
}
