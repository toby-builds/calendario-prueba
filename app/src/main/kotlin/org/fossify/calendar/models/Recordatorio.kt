package org.fossify.calendar.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Copia local de un recordatorio de la app Recordatorios. Es de solo lectura para el calendario:
 * lo que se cambia aqui se manda a su servidor y vuelve por el aviso, nunca se edita a mano.
 */
@Entity(tableName = "recordatorios")
data class Recordatorio(
    @PrimaryKey @ColumnInfo(name = "id") var id: String,
    @ColumnInfo(name = "title") var title: String = "",
    @ColumnInfo(name = "due_at") var dueAt: Long = 0L,
    @ColumnInfo(name = "notes") var notes: String = "",
    @ColumnInfo(name = "kind") var kind: String = "personal",
    @ColumnInfo(name = "rule") var rule: String = "none",
    @ColumnInfo(name = "rev") var rev: Int = 1,
    @ColumnInfo(name = "updated_at") var updatedAt: Long = 0L,
    @ColumnInfo(name = "borrado") var borrado: Int = 0
)
