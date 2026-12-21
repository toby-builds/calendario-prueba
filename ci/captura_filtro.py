"""Captura de donde esta el filtro de calendarios en la version 1.6.85.

Abre la app, captura la pantalla principal, abre el cajon de la izquierda (las tres
rayas) y luego el menu de tres puntos, y saca fotos y el volcado de la interfaz de
cada paso para poder decir con exactitud donde esta el filtro.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
EV = "evidencia"


class R:
    def __init__(self, stdout=""):
        self.stdout = stdout


def adb(*a, timeout=45):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        print("AVISO: adb se paso de tiempo", flush=True)
        return R()


def exec_out(*a, timeout=120):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=timeout).stdout or b""
    except subprocess.TimeoutExpired:
        return b""


def foto(nombre):
    with open("%s/%s.png" % (EV, nombre), "wb") as f:
        f.write(exec_out("exec-out", "screencap", "-p"))


def volcar(nombre):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = exec_out("exec-out", "cat", "/sdcard/ui.xml").decode("utf-8", "replace")
    open("%s/%s.xml" % (EV, nombre), "w", encoding="utf-8").write(xml)
    return xml


def nodos(xml):
    try:
        return list(ET.fromstring(xml).iter("node"))
    except Exception:
        return []


def centro(n):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
    if not m:
        return None
    l, t, r, b = (int(x) for x in m.groups())
    return (l + r) // 2, (t + b) // 2


def tocar(n):
    c = centro(n)
    if not c:
        return False
    adb("shell", "input", "tap", str(c[0]), str(c[1]))
    return True


def busca(xml, etiquetas):
    for n in nodos(xml):
        t = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).strip().lower()
        for e in etiquetas:
            if e.lower() in t:
                return n
    return None


def resumen(xml):
    out = []
    for n in nodos(xml):
        t = (n.get("text") or "").strip()
        d = (n.get("content-desc") or "").strip()
        c = (n.get("class") or "").split(".")[-1]
        if t or d:
            out.append("%s | texto=%r desc=%r clickable=%s checkable=%s" % (c, t[:40], d[:40], n.get("clickable"), n.get("checkable")))
    return out


print("== tamano de pantalla", flush=True)
print(adb("shell", "wm", "size").stdout.strip(), flush=True)

print("== arranque", flush=True)
adb("shell", "am", "force-stop", PAQUETE)
time.sleep(2)
adb("shell", "am", "start", "-W", "-n", PAQUETE + "/org.fossify.calendar.activities.MainActivity")
time.sleep(16)
n = busca(volcar("f0-arranque"), ["Ahora no"])
if n is not None:
    tocar(n)
    print("OK: quito el aviso de contrasena", flush=True)
    time.sleep(3)
foto("f1-principal")
xml = volcar("f1-principal")
print("== pantalla principal:", flush=True)
for l in resumen(xml)[:20]:
    print("   " + l, flush=True)

print("== abro el cajon de la izquierda", flush=True)
m = re.search(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', "")
w = h = 0
mm = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size").stdout)
if mm:
    w, h = int(mm.group(1)), int(mm.group(2))
cajon = None
for n in nodos(xml):
    c = centro(n)
    if not c or n.get("clickable") != "true":
        continue
    if c[0] < w * 0.20 and c[1] < h * 0.12:
        cajon = n
        print("   boton del cajon: %r en %r" % ((n.get("content-desc") or n.get("text") or ""), c), flush=True)
        break
if cajon is not None:
    tocar(cajon)
else:
    print("   no encuentro el boton; toco a mano", flush=True)
    adb("shell", "input", "tap", str(int(w * 0.055)), str(int(h * 0.055)))
time.sleep(3)
foto("f2-cajon")
xml = volcar("f2-cajon")
print("== dentro del cajon:", flush=True)
for l in resumen(xml)[:40]:
    print("   " + l, flush=True)

print("== cierro el cajon y abro el menu de tres puntos", flush=True)
adb("shell", "input", "keyevent", "4")
time.sleep(2)
xml = volcar("f3-cerrado")
mas = busca(xml, ["Más opciones", "More options", "Opciones"])
if mas is not None:
    tocar(mas)
    time.sleep(3)
    foto("f4-menu")
    xml = volcar("f4-menu")
    print("== menu de tres puntos:", flush=True)
    for l in resumen(xml)[:40]:
        print("   " + l, flush=True)
    filtro = busca(xml, ["Filtrar", "filtro"])
    if filtro is not None:
        print("OK: el filtro esta en este menu", flush=True)
        tocar(filtro)
        time.sleep(3)
        foto("f5-dialogo-filtro")
        xml = volcar("f5-dialogo-filtro")
        print("== dialogo del filtro:", flush=True)
        for l in resumen(xml)[:30]:
            print("   " + l, flush=True)
    else:
        print("FALLO: no hay filtro en el menu de tres puntos", flush=True)
else:
    print("FALLO: no encuentro el boton de tres puntos", flush=True)

print("RESULTADO: capturas hechas", flush=True)
