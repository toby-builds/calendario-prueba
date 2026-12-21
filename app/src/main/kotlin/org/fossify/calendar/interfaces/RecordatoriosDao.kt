package org.fossify.calendar.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.fossify.calendar.models.Recordatorio

@Dao
interface RecordatoriosDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertOrUpdate(recordatorio: Recordatorio): Long

    @Query("SELECT * FROM recordatorios WHERE borrado = 0 AND due_at >= :desde AND due_at <= :hasta ORDER BY due_at")
    fun getEntre(desde: Long, hasta: Long): List<Recordatorio>

    @Query("SELECT * FROM recordatorios WHERE borrado = 0 ORDER BY due_at")
    fun getTodos(): List<Recordatorio>

    @Query("SELECT * FROM recordatorios WHERE id = :id LIMIT 1")
    fun getPorId(id: String): Recordatorio?

    @Query("UPDATE recordatorios SET borrado = 1 WHERE id = :id")
    fun marcarBorrado(id: String)

    @Query("SELECT MAX(updated_at) FROM recordatorios")
    fun ultimaActualizacion(): Long?

    @Query("DELETE FROM recordatorios")
    fun vaciar()
}
