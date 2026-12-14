# Escudos en la ficha

La fila de equipos pinta el escudo de cada uno solo cuando **los dos** existen: o los dos
equipos llevan escudo o ninguno. Media linea con escudo y media sin el se ve peor que sin
escudos.

## Como meter un escudo nuevo

1. Guarda la imagen en `app/src/main/res/drawable-nodpi/` con el nombre que sale del nombre
   del equipo tal como viene en el evento:

   minusculas, sin tildes, todo lo que no sea letra o numero se vuelve `_`.

   | Nombre en el evento        | Archivo                                          |
   |----------------------------|--------------------------------------------------|
   | Fortaleza FC               | `escena_crest_fortaleza_fc.webp`                  |
   | Independiente Medellín     | `escena_crest_independiente_medellin.webp`        |
   | Boca Juniors de Cali       | `escena_crest_boca_juniors_de_cali.webp`          |

2. Nada mas. No hay que tocar codigo ni el layout: `Escenas.cresta()` busca el archivo por
   ese nombre. Si el nombre del evento y el del archivo no coinciden, se añade una linea al
   mapa `ALIAS_EQUIPOS` en `helpers/Escenas.kt`.

## Formato

- WebP con transparencia, RGBA, el lado mayor a 128 px (las que ya estan son 95-128 px).
- Se pintan a 22 dp en la ficha, asi que el detalle fino no se ve: mejor un escudo simple.
- El fondo transparente es obligatorio; si trae fondo blanco se ve un cuadro.

## Ojo

El escudo va **dentro del APK**, asi que meterlo obliga a compilar y publicar otra version.
No se puede añadir a una version ya instalada.
