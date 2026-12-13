import sqlite3, sys, time

ruta = sys.argv[1]
db = sqlite3.connect(ruta)
cur = db.cursor()
tablas = [r[0] for r in cur.execute("select name from sqlite_master where type='table'")]
print("tablas:", tablas)


def columnas(t):
    return [(r[1], r[2], r[3]) for r in cur.execute(f"pragma table_info({t})")]


def categoria_de(pista, por_defecto):
    """Busca en event_types el calendario que corresponda a la pista (salud, futbol...)."""
    if not pista:
        return por_defecto
    try:
        for ident, nombre in cur.execute("select id, title from event_types"):
            limpio = (nombre or '').lower()
            for a, b in (('á', 'a'), ('é', 'e'), ('í', 'i'), ('ó', 'o'), ('ú', 'u')):
                limpio = limpio.replace(a, b)
            if pista in limpio:
                return ident
    except Exception as error:
        print("sin event_types utilizables:", error)
    return por_defecto


# El calendario por defecto: el partido tiene que salir en Futbol, no en Personal,
# para que la captura no parezca un dato mal puesto.
categoria = 1
try:
    filas = list(cur.execute("select id, title from event_types"))
    print("event_types:", filas)
    for ident, nombre in filas:
        limpio = (nombre or '').lower().replace('ú', 'u').replace('á', 'a').replace('í', 'i')
        if 'futbol' in limpio:
            categoria = ident
            break
except Exception as error:
    print("sin event_types utilizables:", error)
print("categoria:", categoria)

# Los eventos de Toby, copiados tal cual de su calendario (titulo, descripcion y lugar
# sin tocar una letra). La prueba tiene que ser con sus datos: con un partido de ejemplo
# las horas caben y el defecto de su cita medica no se reproduce.
EVENTOS = [
    {
        "titulo": "🩺 Cita médica · 🧪 Resultados de laboratorio",
        "lugar": "",
        "escena": "presion",
        "calendario": "salud",
        "descripcion": (
            "🩺 Cita médica con el doctor\n"
            "🕒 7:00 AM a 8:00 AM (hora de Caracas)\n"
            "🧪 Ver resultados de laboratorio del 9 dic (glucosa 149, colesterol 394, triglicéridos 249)\n"
            "📄 Llevar el papel de los resultados\n"
            "💊 Preguntar qué pastilla de colesterol queda (la atorvastatina quedó suspendida)\n"
            "🔔 Después de la cita: reactivar la serie de recordatorios"
        ),
    },
    {
        # Ultimo a proposito: el emulador abre el evento con el id mas alto. Este es el
        # partido que sirve para el antes y el despues del pulido: su lugar es La Bombonera
        # y la app le pinta el estadio neutro.
        "titulo": "⚽ 🇦🇷 Fútbol · Argentina vs 🇺🇾 Uruguay · 🏆 Amistoso internacional",
        "lugar": "🏟️ Alberto J. Armando (La Bombonera), Buenos Aires",
        "escena": "estadio_neutro",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Amistoso internacional · Fecha FIFA de noviembre\n"
            "⚽ 🔵⚪ Argentina vs 🇺🇾 🔵⚫ Uruguay\n"
            "🟨 Árbitro: Flávio Rodrigues de Souza (Brasil)\n"
            "🕒 8:00 p. m. (hora oficial, Argentina UTC-3)\n"
            "🕒 7:00 p. m. (Caracas)"
        ),
    },
]

cols = columnas('events')
print("events:", [c[0] for c in cols])
ahora = int(time.time())
inicio = ahora
fin = ahora + 2 * 3600 * 1000

for numero, partido in enumerate(EVENTOS, start=1):
    valores = {
        'start_ts': inicio, 'end_ts': fin,
        'title': partido["titulo"],
        'description': partido["descripcion"], 'location': partido["lugar"],
        'color': 0xFFC2414F - 0x100000000, 'time_zone': 'America/Caracas',
        'is_all_day': 0, 'flags': 0,
        'event_type': categoria_de(partido.get("calendario"), categoria),
        'type': 0, 'status': 0,
        'availability': 0, 'access_level': 0, 'dirty': 0, 'server_id': 0,
        'last_updated': ahora, 'created_at': ahora, 'parent_id': 0,
        'repeat_interval': 0, 'repeat_limit': 0, 'repeat_rule': '',
        'repetition_exceptions': '', 'attendees': '', 'import_id': '',
        'source': 'local', 'scene': partido.get("escena", ''),
        'reminder_1_minutes': -1, 'reminder_2_minutes': -1, 'reminder_3_minutes': -1,
        'reminder_1_type': 0, 'reminder_2_type': 0, 'reminder_3_type': 0,
    }
    usar = {}
    for nombre, tipo, no_nulo in cols:
        if nombre == 'id':
            continue
        if nombre in valores:
            usar[nombre] = valores[nombre]
        elif no_nulo:
            usar[nombre] = '' if (tipo or '').upper().startswith('TEXT') else 0
    marcas = ','.join('?' * len(usar))
    cur.execute(f"insert into events ({','.join(usar)}) values ({marcas})", list(usar.values()))
    nuevo = cur.lastrowid
    db.commit()
    print(f"evento{numero}={nuevo}")
    print("evento sembrado:", nuevo, partido["titulo"])
