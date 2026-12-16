package org.fossify.calendar.sync

import org.json.JSONObject

data class RemoteEvent(
    val id: String,
    val startTS: Long,
    val endTS: Long,
    val title: String,
    val location: String,
    val description: String,
    val category: String,
    val reminderMinutes: Int,
    val flags: Int,
    val scene: String = "",
    val deleted: Boolean,
    val updatedAt: Long,
    /** Bloque cifrado con la llave del telefono. Si viene, manda sobre los campos de arriba. */
    val enc: String? = null,
) {
    /**
     * Lo que viaja al servidor. Con llave va el bloque cifrado y nada mas: el servidor no
     * guarda titulos ni horas en claro. Sin llave (versiones viejas) va como siempre.
     */
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("deleted", deleted)
        put("updatedAt", updatedAt)
        val sobre = enc
        if (!sobre.isNullOrBlank()) {
            put("enc", sobre)
        } else {
            put("startTS", startTS)
            put("endTS", endTS)
            put("title", title)
            put("location", location)
            put("description", description)
            put("category", category)
            put("reminderMinutes", reminderMinutes)
            put("flags", flags)
            put("scene", scene)
        }
    }

    companion object {
        private fun cuandoBorrado(valor: Any?): Boolean = when (valor) {
            is Boolean -> valor
            is Number -> valor.toInt() != 0
            is String -> valor.equals("true", true) || valor == "1"
            else -> false
        }

        fun fromJson(o: JSONObject) = RemoteEvent(
            id = o.optString("id"),
            startTS = o.optLong("startTS"),
            endTS = o.optLong("endTS"),
            title = o.optString("title"),
            location = o.optString("location"),
            description = o.optString("description"),
            category = o.optString("category"),
            reminderMinutes = o.optInt("reminderMinutes", 15),
            flags = o.optInt("flags", 0),
            scene = o.optString("scene"),
            // El servidor manda deleted como numero (0 o 1), y optBoolean solo entiende
            // Boolean o el texto "true"/"false": con un numero devuelve el valor por defecto.
            // Por eso una lapida se leia como evento vivo y el evento borrado reaparecia.
            deleted = cuandoBorrado(o.opt("deleted")),
            updatedAt = o.optLong("updatedAt"),
            enc = o.optString("enc").takeIf { it.isNotBlank() },
        )
    }
}
