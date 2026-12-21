# Lector de capturas: lo que tiene que cumplir

Encargo para la version siguiente. No esta implementado todavia.

## Lo que quiere el dueno

Comparte cualquier imagen con la app y el lector saca el evento. No es solo para
afiches: vale una foto de un papel escrito a mano, una programacion impresa, una
captura de un mensaje de WhatsApp o la foto de una pizarra.

El evento se abre en el formulario con los datos puestos. Nunca se guarda solo.
Si la imagen trae varios eventos, se muestran en una lista para elegir uno.

## El encargo al modelo (reglas, no ejemplos de futbol)

1. Lee la imagen completa antes de responder. Puede ser un afiche, un papel, una
   pizarra o una captura de pantalla.
2. Un afiche o un aviso suele ser UN evento. Una programacion o una lista puede
   traer varios.
3. El titulo es lo que la persona diria al contarlo, no la etiqueta del cartel:
   nunca "FECHA", "HORA" ni "LUGAR".
4. La fecha y la hora salen solo de lo que esta escrito. Si la imagen no dice la
   hora, el evento va sin hora (todo el dia), no se inventa.
5. La hora de fin solo se pone si la imagen la dice. Prohibido suponer "+2 horas".
6. El lugar es el valor que acompana a LUGAR / DIRECCION / SEDE, limpio.
7. Si algo no aparece, se deja vacio. Mejor vacio que inventado.
8. Nada de datos que no esten en la imagen.

## Casos de prueba (los tres obligatorios)

| Caso | Archivo | Tiene que devolver |
|---|---|---|
| Afiche disenado | `entrada/casos/afiche-escuela-padres.jpg` | Titulo "El papel de los padres en el proceso terapeutico de sus hijos: Del consultorio al hogar"; 21 de diciembre de 2026; 14:00; lugar "Calle 29 No 13-60, Bavaria"; **sin hora de fin**; **sin "vs"** |
| Programacion de partidos | feed de prueba del emulador | Varios eventos, cada uno con su equipo, fecha y hora; hora de fin solo si viene |
| Papel escrito a mano | pendiente de recibir | Titulo legible, fecha y hora si se leen; sin inventar |

Se da por bueno cuando los tres pasan. Si uno falla, se dice cual y por que, y se
ajusta el encargo, no el caso.

## Como se probo el lector viejo (para no repetir el error)

El 21 de diciembre, con el afiche y el lector anterior, el mismo texto en tres
ordenes distintos dio tres resultados distintos, uno de ellos con dos equipos de
futbol que no estaban en la imagen. El encargo tenia ejemplos concretos y el
modelo los copiaba. Por eso ahora las reglas van sin nombres propios.

## Privacidad

- Lo que sale del telefono: la imagen comprimida (JPEG hasta 1024 px) y nada mas.
  Ni nombre, ni cuenta, ni ubicacion.
- Cloudflare Workers AI: retencion cero, no entrena con el contenido.
- El Worker propio hay que revisarlo antes: hoy su codigo no esta en el repo y no
  se puede afirmar que no registre la imagen.
