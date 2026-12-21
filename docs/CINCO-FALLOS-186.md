# Los cinco fallos de la 1.6.86: causa y arreglo

## 1. Los eventos que ya estaban no tienen aviso

Causa: `Suscripciones.reemplazar()` solo corre cuando toca refrescar (cada 6 h o
forzado). Al instalar la 1.6.86, `ultimaLectura` es reciente, asi que no refresca
y los eventos viejos siguen con `REMINDER_OFF`.

Arreglo: guardar en ajustes la version de la app que hizo la ultima lectura. Si
cambia, poner `ultimaLectura = 0` en todas las suscripciones y refrescar: al
rehacer los eventos, ya entran con el aviso del .ics.

## 2. En el cajon, el nombre y el color salen separados

Causa: la fila del cajon (MainActivity ~1565) mete siempre una caja de emojis de
34 dp + 6 dp de margen, aunque el calendario no tenga emoji. El nombre empieza
40 dp a la derecha de la casilla de color.

Arreglo: anadir la caja de emojis solo cuando hay algo que ensenar. Sin emoji, el
nombre queda pegado a la casilla.

## 3. Apagar una suscripcion no se refleja en el otro sitio

Causa: `Suscripciones.activar(context, id, false)` borra los eventos pero no toca
`config.displayCalendars`, asi que la casilla del cajon sigue marcada.

Arreglo: al apagar, quitar el id de `displayCalendars`; al encender, volver a
ponerlo (ya existe `asegurarVisible`).

## 4. Borrar la suscripcion y el calendario sigue en la lista

Causa: hay que revisar `Suscripciones.quitar()`: borra eventos y lee el
calendario, pero el borrado de la fila no esta claro que se ejecute.

Arreglo: borrar la fila con `calendarsDB.deleteCalendar(id)` y, si el calendario
estaba en `displayCalendars`, quitarlo tambien.

## 5. El icono escrito en Editar no aparece

Causa: el cajon pinta `EmojiCalendario.para(calendario.title)`, que adivina el
emoji por el nombre del calendario. No lee el campo `icono` que guarda el
formulario.

Arreglo: `EmojiCalendario.para()` recibe el calendario: si `icono` no esta vacio,
devuelve ese; si esta vacio, sigue adivinando por el nombre como hoy.

## Pruebas (una por una, antes y despues)

| # | Antes | Despues |
|---|---|---|
| 1 | evento del feed sin campana | el mismo evento con aviso 15 min antes |
| 2 | cajon: color a la izquierda, nombre a 40 dp | nombre pegado al color |
| 3 | apagar en Suscripciones y casilla sigue marcada | casilla desmarcada |
| 4 | borrar y el calendario sigue | desaparece de la lista |
| 5 | icono escrito y no sale | icono delante del nombre en el cajon y en la lista |
