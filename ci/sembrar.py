import sqlite3, sys, time

ruta = sys.argv[1]
db = sqlite3.connect(ruta)
cur = db.cursor()
tablas = [r[0] for r in cur.execute("select name from sqlite_master where type='table'")]
print("tablas:", tablas)


def columnas(t):
    return [(r[1], r[2], r[3]) for r in cur.execute(f"pragma table_info({t})")]


# La categoria del evento: el partido tiene que salir en Futbol, no en Personal,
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

# Dos partidos de verdad, tal como estan en el calendario de Toby y como los deja
# la tabla de equipos: titulo, descripcion y lugar con estadio y ciudad.
PARTIDOS = [
    {
        "titulo": "⚽ 🇪🇸 Fútbol · 👑 Real Madrid vs Alavés · 🏆 LaLiga J14",
        "lugar": "🏟️ Santiago Bernabéu, Madrid",
        "escena": "estadio_bernabeu",
        "descripcion": (
            "🏆 LaLiga EA Sports 2026/27 · Jornada 14\n"
            "⚽ ⚪⚫👑 Real Madrid vs 🔵⚪ Alavés\n"
            "🟨 Árbitro: César Soto Grado · VAR: Jorge Figueroa Vázquez\n"
            "🕒 9:00 p. m. (hora oficial, España CET UTC+1)\n"
            "🕒 4:00 p. m. (Caracas)"
        ),
    },
    {
        "titulo": "⚽ 🇨🇴 Fútbol · Deportivo Pereira vs Jaguares FC · 🏆 Liga BetPlay J5",
        "lugar": "🏟️ Hernán Ramírez Villegas, Pereira",
        "escena": "estadio_hernan_ramirez_villegas",
        "descripcion": (
            "🏆 Liga BetPlay DIMAYOR II-2026 · Fecha 5 (partido aplazado)\n"
            "⚽ 🟡🔴 Deportivo Pereira vs 🔵⚪🐆 Jaguares FC\n"
            "🟨 Árbitro: Diego Alejandro Ruiz Casas (Colombia)\n"
            "🕒 4:00 p. m. (hora oficial, Colombia UTC-5)\n"
            "🕒 5:00 p. m. (Caracas)"
        ),
    },
    {
        # Este va de ultimo a proposito: el emulador abre el evento con el id mas alto,
        # y la captura tiene que ser la del escudo de Osasuna junto al nombre.
        "titulo": "⚽ 🇪🇸 Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16",
        "lugar": "🏟️ Santiago Bernabéu, Madrid",
        "escena": "estadio_bernabeu",
        "descripcion": (
            "🏆 LaLiga EA Sports 2026/27 · Jornada 16\n"
            "⚽ ⚪⚫👑 Real Madrid vs 🔴🔵 Osasuna\n"
            "🟨 Árbitro: Alejandro Quintero · VAR: Alejandro Muñiz\n"
            "🕒 9:00 p. m. (hora oficial, España CET UTC+1)\n"
            "🕒 4:00 p. m. (Caracas)"
        ),
    },
]

cols = columnas('events')
print("events:", [c[0] for c in cols])
ahora = int(time.time())
inicio = ahora
fin = ahora + 2 * 3600 * 1000

for numero, partido in enumerate(PARTIDOS, start=1):
    valores = {
        'start_ts': inicio, 'end_ts': fin,
        'title': partido["titulo"],
        'description': partido["descripcion"], 'location': partido["lugar"],
        'color': 0xFFC2414F - 0x100000000, 'time_zone': 'America/Caracas',
        'is_all_day': 0, 'flags': 0, 'event_type': categoria, 'type': 0, 'status': 0,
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
