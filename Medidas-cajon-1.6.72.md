# Cajón 1.6.72: nombre, zona de abajo y toque de Buscar

Todo sale del código de Proton Calendar (repo `ProtonMail/android-calendar`, 2.29.0, commit
61f983b). La columna "dónde" es `archivo:línea`. Nada estimado: lo que no se pudo leer va
como "sin medir".

## 1. Nombre de la cabecera

| Qué | Valor | Dónde |
| --- | --- | --- |
| Texto del nombre | "Toby Maíz", sin correo | pedido del usuario |
| Inicial del círculo | "T" | `nav_view_main.xml:100-113` (círculo con la inicial + nombre) |

Archivo: `app/src/main/kotlin/org/fossify/calendar/activities/MainActivity.kt`, función
`prepararCajon()`.

## 2. Zona de abajo: Ajustes / Buscar / Compartir

| Qué | Antes | Ahora | Dónde |
| --- | --- | --- | --- |
| Alto de fila | 44dp | **47dp** de Proton, **40dp** en la app para que quepa (apartado 6) | `nav_view_main.xml:76` (14 arriba) y `:86` (14 abajo) |
| Margen izquierdo de la fila | 20dp | **16dp** | `nav_view_main.xml:63` |
| Tamaño del texto | 15sp | **14sp** | `styles.xml:62-63` (DefaultSmall 14sp) |
| Rótulo "Más", tamaño | 12sp | **14sp** | `styles.xml:71-73` (Weak) + `:62-63` |
| Rótulo "Más", aire de arriba | 12dp | **30dp** | `nav_view_main.xml:333` |
| Rótulo "Más", margen izquierdo | 20dp | **16dp** | `nav_view_main.xml:334` |
| Icono de las filas de vista | 24dp | 24dp (sin cambio) | `styles.xml:127-131`, `dimens.xml:45` |
| Icono a 16dp del borde | 16dp | 16dp (sin cambio) | `nav_view_main.xml:63` |
| Hueco icono-texto | 12dp | 12dp (sin cambio) | `nav_view_main.xml:75` |

Los valores viven en `app/src/main/res/values/dimens_proton.xml`:
`cajon_fila_alto` 47dp, `cajon_margen_izq` 16dp, `cajon_texto` 14sp, `cajon_grupo_texto`
14sp, `cajon_grupo_aire` 30dp, `cajon_grupo_margen` 16dp.

## 3. Que todo quepa y se pueda tocar

| Qué | Cómo queda | Dónde |
| --- | --- | --- |
| El contenido del cajón va en un `ScrollView` | `@+id/cajon_scroll` | `nav_view_main.xml:24-27` (el cajón de Proton es un `NestedScrollView`) |
| Alto de la barra del sistema de abajo | se reserva como relleno del `ScrollView` | `nav_view_main.xml:24-27` + `MainActivity.aplicarInsetsSistema()` |

## 4. La causa del toque de Buscar

La zona de abajo se dibujaba más abajo del borde de la pantalla: "Compartir" quedaba dentro
de la barra de navegación y "Buscar" justo en el límite. Un toque en esa franja lo consume el
sistema, no la app: por eso "Compartir" no se tocaba nunca y "Buscar" solo respondía después
de tocar Ajustes. Con el `ScrollView` y el relleno de la barra, ninguna fila puede quedar
fuera del área táctil.

## 5. Lo que comprueba la corrida (nuevo en `ci/vista.py`, modos `cajon` y `cajon_final`)

`cajon-<tema>.txt` guarda:

- el texto real de la cabecera (tiene que ser "Toby Maíz");
- el `bounds` de Ajustes, Buscar y Compartir en px y en dp, y si cada uno queda dentro del
  cajón (`dentro_del_cajon=true`);
- un toque real en Buscar: si tras UN solo toque aparece el campo de búsqueda;
- un toque real en Compartir: si tras UN solo toque se abre la hoja de compartir
  (ChooserActivity/ResolverActivity).

Si el nombre no es el pedido, si una fila se sale del cajón o si alguno de los dos toques no
responde, el script sale con código 1 y esa pantalla no se captura: queda `FALLO-...`.

Y hay una segunda captura por tema, `CAJON_FINAL-<tema>.png`: el mismo cajón desplazado al
final, que es la foto donde Ajustes, Buscar y Compartir se ven enteros por encima de la barra
del sistema. Su comprobación queda en `cajon_final-<tema>.txt`.

## 6. El alto de fila: 40dp, y las cuentas

Proton usa 47dp por fila: 14 arriba del texto + el texto + 14 abajo
(`nav_view_main.xml:76` y `:86`). Aquí baja a **40dp**. Es la única medida que se aparta de
Proton, y solo el alto de fila: el texto sigue a 14sp (15sp en los nombres de calendario), los
márgenes 16/12dp, el icono de 24dp, los rótulos y los separadores quedan igual. El texto va
centrado, así que el aire vertical pasa de 14dp a 10dp por lado.

Cuentas medidas sobre la captura del usuario (360 × 816 dp, densidad 2, filas de 47dp
comprobadas en la imagen: 94px de paso):

| Concepto | dp |
| --- | --- |
| Alto de pantalla | 816 |
| Barra de estado (relleno de arriba del cajón) | 31,5 |
| Barra del sistema de abajo (se reserva) | 48 |
| **Queda para el cajón** | **736,5** |
| Cabecera (nombre) | 43 |
| 3 separadores de 1dp | 3 |
| Rellenos de los dos grupos (6+6 y 4+4) | 20 |
| Dos rótulos (30 + texto + 2) | 102 |
| **Fijo, sin filas** | **168** |

Con las 14 filas del cajón (5 de vistas + 6 de calendarios + 3 de abajo):

| Alto de fila | Total del cajón | Resultado |
| --- | --- | --- |
| 47dp (Proton) | 826dp | 89,5dp de más: se desplaza y "Compartir" queda detrás de la barra |
| 41dp | 742dp | 5,5dp de más: todavía se desplaza |
| **40dp** | **728dp** | **caben con 8,5dp de sobra** |

Se ganan 7dp por fila × 14 filas = 98dp. La desviación de Proton es de 7dp por fila (15% del
alto de fila) y de nada más. En el emulador de las capturas (411 × 914dp) sobran unos 87dp,
así que la foto del cajón sale holgada.

El `ScrollView` se queda igual: con este alto no hace falta desplazar, pero si algún día el
cajón no cupiera, se desplaza y nada queda muerto.
