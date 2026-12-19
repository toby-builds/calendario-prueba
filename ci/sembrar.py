import os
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
        "titulo": "🎉 Fiesta · 🇨🇴 🎄 Navidad · Festivo nacional",
        "lugar": "",
        "escena": "fiesta_dic_dia",
        "calendario": "eventos",
        "descripcion": "🎄 Navidad\n🇨🇴 Festivo nacional\n📅 25 de diciembre",
        "todo_el_dia": True,
    },
    {
        "titulo": "💵 Pago · 🔔 Deuda de Álvaro Plata · Cuota 2/12",
        "lugar": "",
        "escena": "dinero",
        "calendario": "finanzas",
        "descripcion": (
            "🧾 DEUDA PERSONAL · CUOTA 2/12\n"
            "📅 15/12/2026 · 9:00–10:00 a. m. (America/Caracas, UTC−4)\n"
            "🔔 Aviso anticipado; fecha pactada: 20/12/2026.\n"
            "💰 Cuota: $50.000 COP.\n"
            "✅ ESTADO: recibida el 7/12/2026. Abono de $55.200 COP ($50.000 de cuota + $5.200 de propina).\n"
            "📊 Saldo antes de la cuota: $550.000 COP.\n"
            "📉 Saldo después del pago: $500.000 COP.\n"
            "🎁 Propina a favor de Toby: $5.200 COP.\n"
            "📍 Gestión personal"
        ),
    },
    {
        "titulo": "⚽ 🇨🇴 Fútbol · Colombia vs 🇨🇱 Chile · 🏆 Amistoso internacional",
        "lugar": "🏟️ Olímpico Pascual Guerrero, Cali",
        "escena": "estadio_neutro",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Amistoso internacional · Fecha FIFA noviembre 2026\n"
            "⚽ 🟡🔵 Colombia vs 🔴⚪ Chile\n"
            "🟨 Árbitro: Augusto Aragón (Ecuador)\n"
            "🕒 7:00 p. m. (Colombia, UTC−5)\n"
            "🕒 8:00 p. m. (Caracas, UTC−4)"
        ),
    },
    {
        "titulo": "⚽ 🇨🇴 Fútbol · Fortaleza FC vs Independiente Medellín · 🏆 Liga BetPlay F18",
        "lugar": "🏟️ Metropolitano de Techo, Bogotá",
        "escena": "crest_fortaleza_ceif",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Liga BetPlay DIMAYOR II-2026 · Fecha 18\n"
            "⚽ ⚪🔵 Fortaleza FC vs 🔴🔵 Independiente Medellín\n"
            "🟨 Árbitro: José Bautista (Colombia)\n"
            "🕒 8:00 p. m. (hora oficial, Colombia UTC-5)\n"
            "🕒 9:00 p. m. (Caracas)"
        ),
    },
    {
        # La ficha que Toby encontro mal: trae el escudo del CABJ como escena.
        "titulo": "⚽ 🇦🇷 Fútbol · Boca Juniors vs River Plate · 🏆 Torneo Clausura J15",
        "lugar": "🏟️ Alberto J. Armando (La Bombonera), Buenos Aires",
        "escena": "crest_boca_juniors",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Torneo Clausura Mercado Libre 2026 · Fecha 15\n"
            "⚽ 🔵🟡 Boca Juniors vs ⚪🔴 River Plate\n"
            "🟨 Árbitro: Nicolás Ramírez (Argentina)\n"
            "🕒 3:00 p. m. (hora oficial, Argentina UTC-3)\n"
            "🕒 2:00 p. m. (Caracas)"
        ),
    },
    {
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
    {
        # El caso que Toby vio cortado en su telefono: los dos nombres son largos.
        "titulo": "⚽ 🇨🇴 Fútbol · Boca Juniors de Cali vs Independiente Valle del Cauca · 🏆 Liga BetPlay F19",
        "lugar": "🏟️ Estadio Olímpico Pascual Guerrero, Cali",
        "escena": "crest_boca_juniors_de_cali",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Liga BetPlay DIMAYOR II-2026 · Fecha 19\n"
            "⚽ 🔵⚪ Boca Juniors de Cali vs 🟢⚪ Independiente Valle del Cauca\n"
            "🟨 Árbitro: Wilmar Roldán (Colombia)\n"
            "🕒 4:00 p. m. (hora oficial, Colombia UTC-5)\n"
            "🕒 5:00 p. m. (Caracas)"
        ),
    },
    {
        # La prueba del arreglo de estadios: el lugar viene escrito distinto que en la tabla
        # ("Centenario, Armenia" frente a "Centenario de Armenia") y la escena del evento es la
        # neutra, asi que la unica forma de que salga el estadio es reconocer el lugar.
        "titulo": "⚽ 🇨🇴 Fútbol · Deportes Quindío vs Tigres · 🏆 Torneo BetPlay F5",
        "lugar": "🏟️ Centenario, Armenia",
        "escena": "estadio_neutro",
        "calendario": "futbol",
        "descripcion": (
            "🏆 Torneo BetPlay DIMAYOR II-2026 · Fecha 5\n"
            "⚽ 🟢⚪ Deportes Quindío vs 🟡⚫ Tigres\n"
            "🟨 Árbitro: José Bautista (Colombia)\n"
            "🕒 8:00 p. m. (hora oficial, Colombia UTC-5)\n"
            "🕒 9:00 p. m. (Caracas)"
        ),
    },
]

cols = columnas('events')
print("events:", [c[0] for c in cols])
ahora = int(time.time())
inicio = ahora
fin = ahora + 2 * 3600
# Para las capturas de la auditoria: con SEMBRAR_LIMITE=2 se siembran solo los dos primeros
# eventos, que es lo que de verdad va a tener un dia normal.
limite = int(os.environ.get("SEMBRAR_LIMITE", "0") or 0)
if limite > 0:
    EVENTOS = EVENTOS[:limite]
cuales = os.environ.get("SEMBRAR_CUALES", "").strip()
if cuales:
    EVENTOS = [EVENTOS[int(i) - 1] for i in cuales.split(",") if i.strip().isdigit()]

# Titulos cortos y horas fijas para la captura de la Semana: el primer evento de 9 a 12 y el
# segundo de 11 a 12, o sea que se pisan a proposito para poder ver el reparto en carriles.
TITULOS_CORTOS = ["Fiesta", "Fútbol Colombia vs Chile"]
HORAS_CAPTURA = [(9, 12), (11, 12)]


def medianoche_local():
    # Medianoche en Caracas (UTC-4, sin horario de verano), sin depender de la zona del que corre
    # el script: 04:00 UTC del dia en curso es la medianoche del dia en Caracas.
    import calendar
    dia = time.gmtime(ahora - 4 * 3600)
    return calendar.timegm((dia.tm_year, dia.tm_mon, dia.tm_mday, 4, 0, 0))


# La base del emulador se reutiliza entre corridas: si no se limpia, se acumulan los eventos
# de siembras anteriores y la captura sale con horas que no son las de este script.
cur.execute("delete from events")
db.commit()
print("eventos borrados antes de sembrar")

for numero, partido in enumerate(EVENTOS):
    titulo = TITULOS_CORTOS[numero] if numero < len(TITULOS_CORTOS) else partido["titulo"]
    if numero < len(HORAS_CAPTURA):
        desde, hasta = HORAS_CAPTURA[numero]
        base = medianoche_local()
        inicio = base + desde * 3600
        fin = base + hasta * 3600
    valores = {
        'start_ts': inicio, 'end_ts': fin,
        'title': titulo,
        'description': partido["descripcion"], 'location': partido["lugar"],
        'color': 0xFFC2414F - 0x100000000, 'time_zone': 'America/Caracas',
        'is_all_day': 1 if partido.get('todo_el_dia') else 0, 'flags': 1 if partido.get('todo_el_dia') else 0,
        'event_type': categoria_de(partido.get("calendario"), categoria),
        'type': 0, 'status': 0,
        'availability': 0, 'access_level': 0, 'dirty': 0, 'server_id': '',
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
