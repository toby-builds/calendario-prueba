#!/usr/bin/env python3
"""Lee y escribe eventos del calendario cifrado (1.6.73+) usando el codigo de recuperacion.

  cifrado-cli.py --code FILE list --desde YYYY-MM-DD --hasta YYYY-MM-DD
  cifrado-cli.py --code FILE push --json-file F [--dry-run]
"""
import argparse, base64, json, os, sys, time, uuid, urllib.request, urllib.error
from datetime import datetime, timedelta, timezone
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

BASE = "https://calendario-api.cesarronier.workers.dev"
TZ = timezone(timedelta(hours=-4))
ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

def llave(code_file):
    txt = open(code_file).read().strip().upper()
    limpio = []
    for c in txt:
        if c in ("I", "L"): limpio.append("1")
        elif c == "O": limpio.append("0")
        elif c in ALFABETO: limpio.append(c)
    if len(limpio) < 52: sys.exit("codigo corto: %d" % len(limpio))
    buf = bits = 0; out = bytearray()
    for c in limpio:
        buf = (buf << 5) | ALFABETO.index(c); bits += 5
        if bits >= 8:
            bits -= 8
            if len(out) < 32: out.append((buf >> bits) & 0xFF)
    if len(out) != 32: sys.exit("llave mal formada")
    return bytes(out)

def token():
    return open(os.path.expanduser("~/.cal_token")).read().strip()

def call(path, method="GET", payload=None):
    data = json.dumps(payload, ensure_ascii=False).encode() if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Authorization", "Bearer " + token())
    req.add_header("Content-Type", "application/json; charset=utf-8")
    req.add_header("User-Agent", "okhttp/4.12.0")
    req.add_header("X-App-Version", "1.6.74")
    try:
        with urllib.request.urlopen(req, timeout=40) as r:
            return json.loads(r.read().decode() or "{}")
    except urllib.error.HTTPError as e:
        sys.exit("HTTP %s: %s" % (e.code, e.read().decode()[:300]))

def abrir(blob, key):
    datos = base64.b64decode(blob)
    iv, ct = datos[:12], datos[12:]
    return AESGCM(key).decrypt(iv, ct, None).decode()

def cifrar(claro, key):
    iv = os.urandom(12)
    ct = AESGCM(key).encrypt(iv, json.dumps(claro, ensure_ascii=False).encode(), None)
    return base64.b64encode(iv + ct).decode()

def fmt(ms):
    return datetime.fromtimestamp(ms / 1000, TZ).strftime("%Y-%m-%d %H:%M")

def vivos(key):
    evs = call("/api/events?since=0").get("events", [])
    out = []
    for e in evs:
        if e.get("deleted"): continue
        if e.get("enc"):
            try:
                claro = json.loads(abrir(e["enc"], key))
            except Exception as ex:
                out.append({"id": e["id"], "_error": str(ex)}); continue
            claro["id"] = e["id"]; claro["updatedAt"] = e.get("updatedAt")
            out.append(claro)
        else:
            out.append(e)
    return out

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--code", required=True)
    p.add_argument("cmd", choices=["list", "push", "count", "delete"])
    p.add_argument("--desde"); p.add_argument("--hasta"); p.add_argument("--grep")
    p.add_argument("--json-file"); p.add_argument("--dry-run", action="store_true")
    p.add_argument("--id")
    a = p.parse_args()
    key = llave(a.code)
    evs = vivos(key)
    if a.cmd == "count":
        err = [e for e in evs if "_error" in e]
        print("vivos:", len(evs), "sin abrir:", len(err))
        for e in err[:3]: print("  error", e["id"], e["_error"])
        return
    if a.cmd == "list":
        lo = datetime.strptime(a.desde, "%Y-%m-%d").replace(tzinfo=TZ).timestamp() * 1000 if a.desde else 0
        hi = (datetime.strptime(a.hasta, "%Y-%m-%d").replace(tzinfo=TZ).timestamp() + 86400) * 1000 if a.hasta else 9e18
        sel = [e for e in evs if lo <= e.get("startTS", 0) <= hi]
        if a.grep: sel = [e for e in sel if a.grep.lower() in (e.get("title") or "").lower()]
        for e in sorted(sel, key=lambda x: x.get("startTS", 0)):
            print("%s | %-55s | %s | %s" % (fmt(e.get("startTS", 0)), (e.get("title") or "")[:55], e["id"][:8], e.get("category", "")))
        print("total en ventana:", len(sel), "de", len(evs), "vivos")
        return
    if a.cmd == "delete":
        payload = {"id": a.id, "deleted": True, "updatedAt": int(time.time() * 1000)}
        if a.dry_run: print("DRY", payload); return
        print(call("/api/events", "POST", {"events": [payload]}))
        return
    if a.cmd == "push":
        claro = json.load(open(a.json_file))
        claro.setdefault("id", str(uuid.uuid4()))
        claro["updatedAt"] = int(time.time() * 1000)
        bloque = cifrar(claro, key)
        wire = {"id": claro["id"], "deleted": False, "updatedAt": claro["updatedAt"], "enc": bloque}
        if a.dry_run:
            print("DRY id", claro["id"]); print(json.dumps(claro, ensure_ascii=False, indent=1)); return
        print(call("/api/events", "POST", {"events": [wire]}))
        print("id", claro["id"])

main()
