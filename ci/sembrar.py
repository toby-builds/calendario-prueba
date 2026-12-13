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
    filas = list(cur.execute("select id, name from event_types"))
    print("event_types:", filas)
    for ident, nombre in filas:
        limpio = (nombre or '').lower().replace('ú', 'u').replace('á', 'a').replace('í', 'i')
        if 'futbol' in limpio:
            categoria = ident
            break
except Exception as error:
    print("sin event_types utilizables:", error)
print("categoria:", categoria)

DESC = ("9:00 p. m. España\n4:00 p. m. Caracas\nLaLiga 2026/27 · Jornada 16\n"
        "Real Madrid vs Osasuna\nÁrbitro: Alejandro Quintero\nVAR: Alejandro Muñiz\n"
        "Santiago Bernabéu, Madrid")
ahora = int(time.time())
inicio = ahora
fin = ahora + 2 * 3600 * 1000

valores = {
    'start_ts': inicio, 'end_ts': fin,
    'title': '⚽ Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16',
    'description': DESC, 'location': 'Santiago Bernabéu, Madrid',
    'color': 0xFFC2414F - 0x100000000, 'time_zone': 'America/Caracas',
    'is_all_day': 0, 'flags': 0, 'event_type': categoria, 'type': 0, 'status': 0,
    'availability': 0, 'access_level': 0, 'dirty': 0, 'server_id': 0,
    'last_updated': ahora, 'created_at': ahora, 'parent_id': 0,
    'repeat_interval': 0, 'repeat_limit': 0, 'repeat_rule': '',
    'repetition_exceptions': '', 'attendees': '', 'import_id': '',
    'source': 'local', 'scene': 'estadio_bernabeu',
    'reminder_1_minutes': -1, 'reminder_2_minutes': -1, 'reminder_3_minutes': -1,
    'reminder_1_type': 0, 'reminder_2_type': 0, 'reminder_3_type': 0,
}

cols = columnas('events')
print("events:", [c[0] for c in cols])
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
print("evento sembrado:", nuevo)
