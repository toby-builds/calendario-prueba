import sqlite3, sys, time
ruta = sys.argv[1]
db = sqlite3.connect(ruta)
cur = db.cursor()
tablas = [r[0] for r in cur.execute("select name from sqlite_master where type='table'")]
print("tablas:", tablas)
def columnas(t):
    return [r[1] for r in cur.execute(f"pragma table_info({t})")]
DESC = ("9:00 p. m. España\n4:00 p. m. Caracas\nLaLiga 2026/27 · Jornada 16\n"
        "Real Madrid vs Osasuna\nÁrbitro: Alejandro Quintero\nVAR: Alejandro Muñiz\n"
        "Santiago Bernabéu, Madrid")
ahora = int(time.time() * 1000)
inicio = ahora
fin = ahora + 2 * 3600 * 1000
if 'calendars' in tablas:
    cols = columnas('calendars')
    print("calendars:", cols)
    fila = {'name': 'Fútbol', 'title': 'Fútbol', 'color': 0xFFC2414F - 0x100000000,
            'display_name': 'Fútbol', 'account_name': 'local', 'account_type': 'local',
            'owner_account': 'local', 'sync_id': None, 'caldav_calendar_id': 0}
    usar = {k: v for k, v in fila.items() if k in cols}
    cur.execute(f"insert into calendars ({','.join(usar)}) values ({','.join('?'*len(usar))})", list(usar.values()))
    cal_id = cur.lastrowid
else:
    cal_id = 1
cols = columnas('events')
print("events:", cols)
fila = {'start_ts': inicio, 'end_ts': fin, 'title': '⚽ Fútbol · Real Madrid vs Osasuna · 🏆 LaLiga J16',
        'description': DESC, 'location': 'Santiago Bernabéu, Madrid',
        'color': 0xFFC2414F - 0x100000000, 'calendar_id': cal_id, 'time_zone': 'America/Caracas',
        'is_all_day': 0, 'flags': 0, 'event_type': 1, 'availability': 0, 'access_level': 0,
        'last_updated': ahora, 'created_at': ahora, 'source': 'local', 'sync_id': None,
        'repeat_interval': 0, 'repeat_limit': 0, 'parental_control_id': 0,
        'reminder_1_minutes': -1, 'reminder_2_minutes': -1, 'reminder_3_minutes': -1,
        'reminder_1_type': 0, 'reminder_2_type': 0, 'reminder_3_type': 0}
usar = {k: v for k, v in fila.items() if k in cols}
cur.execute(f"insert into events ({','.join(usar)}) values ({','.join('?'*len(usar))})", list(usar.values()))
nuevo = cur.lastrowid
db.commit()
print("evento:", nuevo)
