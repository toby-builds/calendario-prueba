#!/usr/bin/env python3
"""Escribe los partidos del barrido en el calendario de la app de Toby (no en Proton).

Es la herramienta que usa el barrido de partidos para que la app quede igual que
Proton despues de cada pasada. Es idempotente: busca el evento por titulo y hora de
inicio (margen de un minuto) y, si existe, lo actualiza con el mismo id; si no,
lo crea. `delete` lo marca borrado, que es como viaja un borrado en esta API.

  partidos-app.py count
  partidos-app.py list [--grep TEXTO] [--desde YYYY-MM-DD] [--hasta YYYY-MM-DD]
  partidos-app.py push --title "..." --start 'YYYY-MM-DDTHH:MM' --end 'YYYY-MM-DDTHH:MM' [--location ...] [--description-file F] [--category ...] [--scene ...] [--reminder 15] [--dry-run]
  partidos-app.py delete --title "..." --start 'YYYY-MM-DDTHH:MM' [--dry-run]

Reglas de Toby que no se tocan: sin lineas internas en la descripcion, aviso 15 min
(y 2 h cuando el evento lo lleve), categoria de futbol, escenario del estadio, y el
arbitro investigado antes del pitazo.

Uso original:


Uso:
  calendario_app.py list [--grep TEXTO] [--desde YYYY-MM-DD] [--hasta YYYY-MM-DD]
  calendario_app.py push --title "..." --start 'YYYY-MM-DDTHH:MM' --end 'YYYY-MM-DDTHH:MM'
                         [--location "..."] [--description-file F] [--category "🏟️⚽ Fútbol"]
                         [--scene estadio_neutro] [--reminder 15] [--dry-run]

push busca el evento en la app por título + hora de inicio; si existe lo actualiza
con el mismo id (no duplica) y si no, lo crea. Imprime el id y si fue creado o actualizado.

El token del canal del calendario se saca del APK de la app (público en /apk/), no se
escribe en ningún chat: se guarda en ~/.cal_token.
"""
import argparse, json, os, re, subprocess, sys, tempfile, time, uuid, zipfile, urllib.request, urllib.error
from datetime import datetime, timedelta, timezone

BASE = "https://calendario-api.cesarronier.workers.dev"
APK_URL = BASE + "/apk/calendario-1.6.72.apk"
TZ = timezone(timedelta(hours=-4))  # America/Caracas
TOKEN_FILE = os.path.expanduser("~/.cal_token")
CATEGORIES = ["🏟️⚽ Fútbol", "🎉🥳 Eventos", "💳💰 Finanzas", "🩺💊 Salud", "😎💪 Personal"]


def token():
    tok = os.environ.get("CAL_TOKEN", "").strip()
    if tok:
        return tok
    if os.path.exists(TOKEN_FILE):
        t = open(TOKEN_FILE).read().strip()
        if t:
            return t
    print("Buscando el token en el APK de la app…", file=sys.stderr)
    with tempfile.TemporaryDirectory() as d:
        apk = os.path.join(d, "cal.apk")
        subprocess.run(["curl", "-sSfL", "-m", "300", "-o", apk, APK_URL], check=True)
        with zipfile.ZipFile(apk) as z:
            dexes = [n for n in z.namelist() if re.match(r"classes\d*\.dex$", n)]
            for n in dexes:
                data = z.read(n)
                m = re.search(rb"Bearer ([A-Za-z0-9_\-]{40,60})", data)
                if m:
                    t = m.group(1).decode()
                    fd = os.open(TOKEN_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
                    with os.fdopen(fd, "w") as f:
                        f.write(t)
                    return t
    sys.exit("No encontré el token en el APK.")


def call(path, method="GET", payload=None):
    data = json.dumps(payload, ensure_ascii=False).encode() if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Authorization", "Bearer " + token())
    req.add_header("Content-Type", "application/json; charset=utf-8")
    req.add_header("User-Agent", "okhttp/4.12.0")
    req.add_header("X-App-Version", "1.6.72")
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode() or "{}")
    except urllib.error.HTTPError as e:
        sys.exit("HTTP %s: %s" % (e.code, e.read().decode()[:300]))


def parse_local(s):
    return datetime.strptime(s, "%Y-%m-%dT%H:%M").replace(tzinfo=TZ)


def fmt(ts):
    return datetime.fromtimestamp(ts / 1000, TZ).strftime("%Y-%m-%d %H:%M")


def norm(s):
    s = (s or "").lower()
    for a, b in (("á", "a"), ("é", "e"), ("í", "i"), ("ó", "o"), ("ú", "u"), ("ñ", "n")):
        s = s.replace(a, b)
    return re.sub(r"\s+", " ", s).strip()


def live():
    return [e for e in call("/api/events?since=0").get("events", []) if not e.get("deleted")]


def cmd_list(a):
    evs = live()
    if a.desde:
        lo = parse_local(a.desde + "T00:00").timestamp() * 1000
        evs = [e for e in evs if e["startTS"] >= lo]
    if a.hasta:
        hi = parse_local(a.hasta + "T23:59").timestamp() * 1000
        evs = [e for e in evs if e["startTS"] <= hi]
    if a.grep:
        g = norm(a.grep)
        evs = [e for e in evs if g in norm(e.get("title")) or g in norm(e.get("description"))]
    for e in sorted(evs, key=lambda e: e["startTS"]):
        print(e["id"], fmt(e["startTS"]), "→", fmt(e["endTS"])[11:], "|", e.get("title"))
        print("   cat:", e.get("category"), "| aviso:", e.get("reminderMinutes"), "| lugar:", e.get("location"))
    print("total:", len(evs))


def cmd_push(a):
    start = int(parse_local(a.start).timestamp() * 1000)
    end = int(parse_local(a.end).timestamp() * 1000)
    desc = open(a.description_file, encoding="utf-8").read().rstrip("\n") if a.description_file else ""
    evs = live()
    hit = None
    for e in evs:
        if abs(e["startTS"] - start) < 60000 and norm(e.get("title")) == norm(a.title):
            hit = e
            break
    ev = dict(hit) if hit else {"id": str(uuid.uuid4()), "flags": 0, "scene": ""}
    ev.update({
        "startTS": start, "endTS": end, "title": a.title,
        "location": a.location if a.location is not None else ev.get("location", ""),
        "description": desc if a.description_file else ev.get("description", ""),
        "category": a.category or ev.get("category") or "🎉🥳 Eventos",
        "reminderMinutes": a.reminder if a.reminder is not None else ev.get("reminderMinutes", 15),
        "scene": a.scene if a.scene is not None else ev.get("scene", ""),
        "deleted": False, "updatedAt": int(time.time() * 1000),
    })
    if a.dry_run:
        print("(dry-run)", "actualizaría" if hit else "crearía", ev["id"], ev["title"], fmt(start))
        return
    out = call("/api/events", "POST", {"events": [ev]})
    got = (out.get("events") or [{}])[0]
    print("actualizado" if hit else "creado", got.get("id"), got.get("title"), fmt(got.get("startTS", start)))


def cmd_delete(a):
    start = int(parse_local(a.start).timestamp() * 1000)
    evs = live()
    hit = None
    for e in evs:
        if abs(e["startTS"] - start) < 60000 and norm(e.get("title")) == norm(a.title):
            hit = e
            break
    if not hit:
        print("no estaba: nada que borrar", a.title, fmt(start))
        return
    ev = dict(hit)
    ev.update({"deleted": True, "updatedAt": int(time.time() * 1000)})
    if a.dry_run:
        print("(dry-run) borraría", ev["id"], ev["title"])
        return
    call("/api/events", "POST", {"events": [ev]})
    print("borrado", ev["id"], ev["title"], fmt(start))


def cmd_count(a):
    print("eventos vivos:", len(live()))


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    l = sub.add_parser("list"); l.add_argument("--grep"); l.add_argument("--desde"); l.add_argument("--hasta")
    u = sub.add_parser("push")
    u.add_argument("--title", required=True); u.add_argument("--start", required=True); u.add_argument("--end", required=True)
    u.add_argument("--location"); u.add_argument("--description-file"); u.add_argument("--category", choices=CATEGORIES)
    u.add_argument("--scene"); u.add_argument("--reminder", type=int); u.add_argument("--dry-run", action="store_true")
    d = sub.add_parser("delete")
    d.add_argument("--title", required=True); d.add_argument("--start", required=True)
    d.add_argument("--dry-run", action="store_true")
    sub.add_parser("count")
    a = p.parse_args()
    {"list": cmd_list, "push": cmd_push, "delete": cmd_delete, "count": cmd_count}[a.cmd](a)


if __name__ == "__main__":
    main()
