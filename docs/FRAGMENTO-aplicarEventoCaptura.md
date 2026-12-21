# aplicarEventoCaptura, tal como queda en la rama arreglos-187

Archivo: `app/src/main/kotlin/org/fossify/calendar/activities/EventActivity.kt`
(linea 879 de hoy). Es la funcion completa, sin recortes.

```kotlin
    private fun aplicarEventoCaptura(indice: Int) {
        val evento = mCapturaEventos.getOrNull(indice) ?: return
        binding.eventTitle.setText(evento.titulo)
        binding.eventLocation.setText(evento.lugar)
        val inicio = CapturaFechas.millis(evento.fecha, evento.horaInicio)
        if (inicio != null) {
            mEventStartDateTime = Formatter.getDateTimeFromTS(inicio / 1000L)
            // La hora de fin solo se pone si la imagen la trae. Si no, se queda la que ya
            // tenia el formulario: nada de +2 horas inventadas. Solo se corrige si quedaria
            // antes del inicio, para que el formulario siga siendo valido.
            val fin = CapturaFechas.finSiVino(inicio, evento.horaFin, evento.fecha)
            if (fin != null) {
                mEventEndDateTime = Formatter.getDateTimeFromTS(fin / 1000L)
            } else if (mEventEndDateTime.millis <= inicio) {
                mEventEndDateTime = Formatter.getDateTimeFromTS((inicio + 3600_000L) / 1000L)
            }
        }
        if (evento.todoElDia && !binding.eventAllDay.isChecked) {
            binding.eventAllDay.isChecked = true
        }
        updateTexts()
    }
```

## El cambio de la hora de fin

Antes:

```kotlin
val fin = CapturaFechas.fin(inicio, evento.horaFin, evento.fecha)
mEventEndDateTime = Formatter.getDateTimeFromTS(fin / 1000L)
```

`CapturaFechas.fin()` devolvia **inicio + 2 horas** cuando la imagen no traia hora de fin.
Eso es lo que ponia 2:00 a. m. cuando el afiche decia 2:00 p. m.

Ahora la funcion que decide es esta, en `captura/CapturaFechas.kt`:

```kotlin
    /**
     * La hora de fin, solo si la imagen la trae y es posterior al inicio. Devuelve null cuando
     * no hay fin utilizable (vacio, "00:00" o anterior al inicio): asi no se inventan duraciones.
     */
    fun finSiVino(inicio: Long, horaFin: String, fechaFin: String?): Long? {
        if (horaFin.isBlank()) return null
        val fin = millis(fechaFin ?: "", horaFin) ?: return null
        if (fin <= inicio) return null
        return fin
    }
}
```

Y en el formulario, si no hay fin utilizable, **no se toca** el que ya tenia: solo se corrige
si quedaria antes del inicio, para que el formulario siga siendo valido.

## Lo que NO hace

- No inventa duraciones.
- No pone hora de fin "cero".
- No cambia nada del guardado: el evento se sigue revisando y guardando a mano.
