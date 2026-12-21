# Siembra una suscripcion sin pasar por la pantalla: mete el calendario en la base y la
# suscripcion en las preferencias. Sirve para probar la bajada de eventos de punta a punta
# aunque el emulador no deje tocar la interfaz.
import json
import re
import sqlite3
import sys

base = sys.argv[1]
prefs = sys.argv[2]
url = sys.argv[3] if len(sys.argv) > 3 else "https://ics.fixtur.es/v2/real-madrid.ics"
nombre = sys.argv[4] if len(sys.argv) > 4 else "Real Madrid"

conexion = sqlite3.connect(base)
cursor = conexion.execute(
    "insert into event_types (title, color, caldav_calendar_id, caldav_display_name, caldav_email, type) "
    "values (?,?,?,?,?,?)",
    (nombre, -11740828, 0, "", "", 0),
)
calendario_id = cursor.lastrowid
conexion.commit()
conexion.close()

suscripcion = json.dumps(
    [{
        "id": calendario_id,
        "nombre": nombre,
        "url": url,
        "color": -11740828,
        "ultimaLectura": 0,
        "ultimoError": "",
        "eventos": 0,
    }],
    ensure_ascii=False,
)

texto = open(prefs, encoding="utf-8").read()
valor = suscripcion.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

if 'name="suscripciones_json"' in texto:
    texto = re.sub(
        r'<string name="suscripciones_json">.*?</string>',
        '<string name="suscripciones_json">' + valor + "</string>",
        texto,
        flags=re.S,
    )
else:
    texto = texto.replace("</map>", '<string name="suscripciones_json">' + valor + "</string></map>")

# La preferencia se llama display_event_types (la clave interna es DISPLAY_EVENT_TYPES).
# Si el calendario nuevo no entra aqui, sus eventos se guardan pero no se pintan.
CLAVE_VISIBLES = "display_event_types"
if 'name="%s"' % CLAVE_VISIBLES in texto:
    texto = re.sub(
        r'<set name="%s">(.*?)</set>' % CLAVE_VISIBLES,
        lambda m: m.group(1) + "<string>%d</string></set>" % calendario_id,
        texto,
        flags=re.S,
    )
else:
    texto = texto.replace(
        "</map>",
        '<set name="%s"><string>%d</string></set></map>' % (CLAVE_VISIBLES, calendario_id),
    )

# Arrancar en vista de mes (1 = mes en esta app): es donde se ven los partidos de golpe.
if 'name="view"' in texto:
    texto = re.sub(r'<int name="view" value="\d+" />', '<int name="view" value="1" />', texto)
else:
    texto = texto.replace("</map>", '<int name="view" value="1" /></map>')

open(prefs, "w", encoding="utf-8").write(texto)
print("calendario de la suscripcion:", calendario_id)
