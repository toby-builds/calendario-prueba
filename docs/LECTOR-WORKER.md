# Lector de capturas v2: como esta montado

## Donde vive

- Cuenta de Cloudflare: la principal (`cesarronier`), la misma de los demas workers.
- Worker: `calendario-lector`
- Direccion: `https://calendario-lector.cesarronier.workers.dev`
- Codigo: `worker/lector.js` en este repositorio.
- El worker viejo (`calendario-vision`, en la cuenta de pruebas `avisos-prueba-zs2gdg`) sigue
  ahi hasta que el nuevo este probado en el telefono. Despues se borra: no dos lectores.

## Rutas

| Ruta | Cuerpo | Que hace |
|---|---|---|
| `POST /leer` | la imagen (jpeg/png) | la mira y devuelve los eventos |
| `POST /ordenar` | `{"texto":"..."}` | ordena el texto del OCR |

Respuesta: `{"eventos":[{"titulo","fecha","hora_inicio","hora_fin","lugar","todo_el_dia"}]}`

## Modelo

- Vision: `@cf/mistralai/mistral-small-3.1-24b-instruct`.
- Texto: el mismo.
- **No** se usa el modelo de vision de Meta: exige aceptar su licencia con la cuenta y eso es
  un acuerdo legal del dueno, no del agente. Si algun dia se quiere, lo acepta el.

## Reglas del encargo

Estan dentro del worker (`REGLAS`). Sin ejemplos con nombres propios: los ejemplos concretos
son los que se filtran. La hora va en 24 horas, la de fin solo si esta escrita, y un dato que
no aparece se deja vacio.

## Como se despliega

Script usado: `python3 /tmp/despliega_lector.py` (multipart con el binding `AI`). El binding
es `{"type":"ai","name":"AI"}` y el modulo principal `lector.js`.

## Pruebas hechas

| Caso | Resultado |
|---|---|
| Afiche de la escuela de padres (imagen real) | 14:00, sin hora de fin, sin "vs", titulo y lugar correctos |
| Programacion de partidos por texto | El modelo de texto devuelve los partidos, pero el formato a veces llega como objeto: se acepta igual |
| Foto de papel escrito a mano | Pendiente de una imagen real |
