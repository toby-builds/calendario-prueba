package org.fossify.calendar.sync

import org.json.JSONObject

/** Un recordatorio tal como lo manda el servidor de Recordatorios (a traves de nuestra puerta). */
data class RemoteRecordatorio(
    var id: String = "",
    var title: String = "",
    var dueAt: Long = 0L,
    var notes: String = "",
    var kind: String = "personal",
    var rule: String = "none",
    var rev: Int = 1,
    var updatedAt: Long = 0L,
    var deletedAt: Long? = null
) {
    val borrado: Boolean get() = deletedAt != null

    companion object {
        fun fromJson(json: JSONObject): RemoteRecordatorio = RemoteRecordatorio(
            id = json.optString("id", ""),
            title = json.optString("title", ""),
            dueAt = json.optLong("dueAt", 0L),
            notes = json.optString("notes", ""),
            kind = json.optString("kind", "personal"),
            rule = json.optString("rule", "none"),
            rev = json.optInt("rev", 1),
            updatedAt = json.optLong("updatedAt", 0L),
            deletedAt = if (json.has("deletedAt") && !json.isNull("deletedAt")) json.optLong("deletedAt") else null
        )
    }
}
