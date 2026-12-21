"""Captura de Administrar calendarios con una suscripcion en la lista.

Anade una suscripcion real por la interfaz (Ajustes -> Gestionar calendarios -> menu ->
Suscripciones -> Anadir) y vuelve a Gestionar calendarios para capturar la pantalla y
comprobar, con el volcado de la interfaz, si en la fila hay casilla o interruptor.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
EV = "evidencia"
LOCAL = "http://10.0.2.2:8787/real-madrid.ics"
NOMBRE = "Real Madrid"
fallos = []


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


def busca(xml, etiquetas):
    for n in nodos(xml):
        t = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).strip().lower()
        for e in etiquetas:
            if e.lower() in t:
                return n
    return None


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


def pulsa(etiquetas, nombre, intentos=4, pausa=1.5, obligatorio=True, desplazar=False):
    for _ in range(intentos):
        xml = volcar(nombre)
        n = busca(xml, etiquetas)
        if n is not None:
            tocar(n)
            print("OK: pulso %r" % etiquetas[0], flush=True)
            return True
        if desplazar:
            adb("shell", "input", "swipe", "540", "1600", "540", "900", "300")
        time.sleep(pausa)
    print("FALLO: no encuentro %r" % (etiquetas,), flush=True)
    if obligatorio:
        fallos.append(nombre)
    return False


print("== arranque", flush=True)
adb("shell", "am", "force-stop", PAQUETE)
time.sleep(2)
adb("shell", "am", "start", "-W", "-n", PAQUETE + "/org.fossify.calendar.activities.MainActivity")
time.sleep(14)
pulsa(["Ahora no"], "c0-clave", intentos=3, obligatorio=False)
time.sleep(3)

print("== camino a Gestionar calendarios", flush=True)
pulsa(["Más opciones", "More options"], "c1-menu")
time.sleep(3)
pulsa(["Configuraci", "Ajustes", "Settings"], "c2-ajustes", desplazar=True)
time.sleep(6)
pulsa(["Gestionar calendarios", "Administrar calendarios"], "c3-calendarios", desplazar=True)
time.sleep(6)
foto("c4-calendarios-sin-suscripcion")

print("== anadir la suscripcion", flush=True)
pulsa(["Más opciones", "More options"], "c5-menu-cal")
time.sleep(3)
pulsa(["Suscripciones"], "c6-suscripciones")
time.sleep(6)
pulsa(["Añadir suscripción"], "c7-boton")
time.sleep(4)
pulsa(["campo_nombre"], "c8-nombre")
adb("shell", "input", "text", NOMBRE.replace(" ", "%s"))
time.sleep(1)
pulsa(["campo_url"], "c9-url")
adb("shell", "input", "text", LOCAL)
time.sleep(2)
pulsa(["Aceptar", "OK"], "c10-ok")
time.sleep(30)
foto("c11-lista-suscripciones")

print("== volver a Gestionar calendarios", flush=True)
adb("shell", "input", "keyevent", "4")
time.sleep(5)
foto("c12-calendarios-con-suscripcion")
xml = volcar("c13-calendarios")
textos = [t for t in re.findall(r'text="([^"]+)"', xml) if t.strip()]
print("textos en la pantalla:", textos[:25], flush=True)

clases = [n.get("class") or "" for n in nodos(xml)]
casillas = [c for c in clases if "CheckBox" in c or "Switch" in c or "Checkable" in c]
fila = busca(xml, [NOMBRE])
print("fila de la suscripcion en la lista:", "SI" if fila is not None else "NO", flush=True)
print("casillas o interruptores en la pantalla:", len(casillas), flush=True)
if fila is None:
    fallos.append("la suscripcion no aparece en Gestionar calendarios")
if casillas:
    fallos.append("hay casillas o interruptores en la pantalla")

if fallos:
    print("RESULTADO: FALLO %r" % (fallos,), flush=True)
    sys.exit(1)
print("RESULTADO: OK", flush=True)
