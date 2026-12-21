"""Prueba de la 1.6.87: los cinco fallos con el antes y el despues."""
import re
import sqlite3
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


def adb(*a, timeout=90):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        print("AVISO: adb se paso de tiempo", flush=True)
        return R()


def exec_out(*a, timeout=180):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=timeout).stdout or b""
    except subprocess.TimeoutExpired:
        return b""


def foto(nombre):
    with open("%s/%s.png" % (EV, nombre), "wb") as f:
        f.write(exec_out("exec-out", "screencap", "-p"))
    print("foto %s" % nombre, flush=True)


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


def pulsa(etiquetas, nombre, intentos=2, pausa=1.2, obligatorio=True, desplazar=False):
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


def abre():
    adb("shell", "am", "force-stop", PAQUETE)
    time.sleep(2)
    adb("shell", "am", "start", "-W", "-n", PAQUETE + "/org.fossify.calendar.activities.MainActivity")
    time.sleep(15)


def base(nombre):
    crudo = exec_out("exec-out", "run-as", PAQUETE, "cat", "databases/events.db")
    ruta = "%s/%s.db" % (EV, nombre)
    open(ruta, "wb").write(crudo)
    if len(crudo) < 1000:
        print("  AVISO: la base salio vacia (%d bytes)" % len(crudo), flush=True)
        return []
    try:
        con = sqlite3.connect(ruta)
        filas = con.execute("SELECT title, reminder_1_minutes, reminder_1_type, start_ts FROM events ORDER BY start_ts LIMIT 40").fetchall()
        con.close()
    except Exception as e:
        print("  AVISO: no pude leer la base:", e, flush=True)
        return []
    print("  eventos en la base:", len(filas), flush=True)
    for f in filas[:6]:
        print("    ", f, flush=True)
    return filas

print("== 1) la 1.6.86 con la suscripcion: los eventos sin aviso", flush=True)
print(adb("install", "-r", "-d", "/tmp/calendario-1.6.86.apk").stdout.strip()[:160], flush=True)
abre()
pulsa(["Ahora no"], "a0-clave", obligatorio=False)
pulsa(["Más opciones", "More options"], "a1-menu")
pulsa(["Configuraci", "Ajustes", "Settings"], "a2-ajustes", desplazar=True)
time.sleep(4)
pulsa(["Gestionar calendarios", "Administrar calendarios"], "a3-calendarios", desplazar=True)
time.sleep(4)
pulsa(["Más opciones", "More options"], "a4-menu-cal")
pulsa(["Suscripciones"], "a5-suscripciones")
time.sleep(4)
pulsa(["Añadir suscripción"], "a6-boton")
time.sleep(2)
pulsa(["campo_nombre"], "a7-nombre")
adb("shell", "input", "text", NOMBRE.replace(" ", "%s"))
pulsa(["campo_url"], "a8-url")
adb("shell", "input", "text", LOCAL)
pulsa(["Aceptar", "OK"], "a9-ok")
time.sleep(35)
foto("1a-suscripciones-186")
antes = base("base-186")
avisos_antes = [f for f in antes if (f[1] or -1) > 0]
print("  con aviso en la 1.6.86:", len(avisos_antes), "de", len(antes), flush=True)

print("== 2) la 1.6.87 encima: migracion y aviso a los eventos viejos", flush=True)
adb("shell", "am", "force-stop", PAQUETE)
time.sleep(2)
adb("logcat", "-c")
print(adb("install", "-r", "/tmp/calendario-1.6.87.apk").stdout.strip()[:160], flush=True)
abre()
pulsa(["Ahora no"], "b0-clave", obligatorio=False)
time.sleep(25)
foto("2a-tras-migrar")
crash = adb("logcat", "-d", "-b", "crash").stdout
open("%s/crash-migracion.txt" % EV, "w", encoding="utf-8").write(crash)
print("  cierres tras la migracion:", len(crash.strip().splitlines()), "lineas", flush=True)
if "FATAL" in crash:
    fallos.append("la migracion dejo cierres")
despues = base("base-187")
avisos_despues = [f for f in despues if (f[1] or -1) > 0]
print("  con aviso en la 1.6.87:", len(avisos_despues), "de", len(despues), flush=True)
if avisos_despues:
    print("  FALLO 1 OK: aviso de", avisos_despues[0][1], "min en los eventos viejos", flush=True)
else:
    fallos.append("fallo 1: los eventos viejos siguen sin aviso")

print("== 3) el cajon", flush=True)
abre()
pulsa(["Ahora no"], "c0-clave", obligatorio=False)
adb("shell", "input", "keyevent", "4")
time.sleep(2)
foto("3a-cajon")
xml = volcar("3a-cajon")
print("  textos del cajon:", re.findall(r'text="([^"]+)"', xml)[:12], flush=True)

print("== 4) icono en Editar", flush=True)
adb("shell", "input", "keyevent", "4")
time.sleep(2)
pulsa(["Más opciones", "More options"], "d1-menu")
pulsa(["Configuraci", "Ajustes", "Settings"], "d2-ajustes", desplazar=True)
time.sleep(4)
pulsa(["Gestionar calendarios", "Administrar calendarios"], "d3-calendarios", desplazar=True)
time.sleep(4)
fila = busca(volcar("d4-lista"), [NOMBRE])
if fila is not None:
    tocar(fila)
    time.sleep(2)
    pulsa(["Editar", "Edit"], "d5-lapiz")
    time.sleep(3)
    foto("4a-dialogo-editar")
    if pulsa(["Icono"], "d6-icono", obligatorio=False):
        adb("shell", "input", "text", "B")
        time.sleep(1)
        foto("4b-icono-escrito")
        pulsa(["Aceptar", "OK"], "d7-ok")
        time.sleep(4)
        foto("4c-lista-con-icono")
        if busca(volcar("4c-lista"), ["B " + NOMBRE]):
            print("  FALLO 5 OK: el icono sale delante del nombre", flush=True)
        else:
            fallos.append("fallo 5: el icono no sale en la lista")
else:
    fallos.append("no encuentro el calendario para editar")

print("== 5) apagar y mirar el cajon", flush=True)
adb("shell", "input", "keyevent", "4")
time.sleep(2)
pulsa(["Más opciones", "More options"], "e1-menu")
pulsa(["Suscripciones"], "e2-suscripciones", desplazar=True)
time.sleep(4)
xml = volcar("e3-suscripciones")
interruptores = [n for n in nodos(xml) if (n.get("class") or "").endswith("Switch")]
print("  interruptores:", len(interruptores), flush=True)
if interruptores:
    tocar(interruptores[0])
    time.sleep(6)
    foto("5a-apagada")
adb("shell", "input", "keyevent", "4")
time.sleep(3)
adb("shell", "input", "keyevent", "4")
time.sleep(2)
foto("5b-cajon-tras-apagar")

print("== 6) borrar y mirar la lista", flush=True)
pulsa(["Más opciones", "More options"], "f1-menu")
pulsa(["Suscripciones"], "f2-suscripciones", desplazar=True)
time.sleep(4)
fila = busca(volcar("f3-suscripciones"), [NOMBRE])
if fila is not None:
    c = centro(fila)
    if c:
        adb("shell", "input", "swipe", str(c[0]), str(c[1]), str(c[0]), str(c[1]), "1200")
        time.sleep(3)
        pulsa(["Sí", "Si", "Eliminar", "Borrar"], "f4-confirmar", obligatorio=False)
        time.sleep(5)
        foto("6a-suscripcion-borrada")
        adb("shell", "input", "keyevent", "4")
        time.sleep(4)
        foto("6b-calendarios")
        if busca(volcar("6b-calendarios"), [NOMBRE]):
            fallos.append("fallo 4: el calendario sigue en la lista")
            print("  FALLO 4: el calendario sigue", flush=True)
        else:
            print("  FALLO 4 OK: el calendario ya no esta", flush=True)

print("RESULTADO:", "OK" if not fallos else "FALLO %r" % (fallos,), flush=True)
sys.exit(0)
