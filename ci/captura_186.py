"""Prueba de la 1.6.86 en el emulador, pantalla por pantalla.

1) Instala la 1.6.85 y la abre: deja la base en la version 13.
2) Instala la 1.6.86 encima y la abre: si la migracion 13 -> 14 fallara, la app se
   cerraria aqui. Se comprueba el registro de cierres.
3) Anade una suscripcion, y captura: lista de Suscripciones con el interruptor,
   Gestionar calendarios, el dialogo de editar con el campo de icono, la lista con
   el icono puesto y el dialogo del filtro.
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
ICONO = "B"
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
    salida = adb("shell", "am", "start", "-W", "-n", PAQUETE + "/org.fossify.calendar.activities.MainActivity")
    print("  arranque:", (salida.stdout or "").strip().splitlines()[-1:] or "", flush=True)
    time.sleep(16)


print("== 1) instalo la 1.6.85 y la abro (base 13)", flush=True)
print(adb("install", "-r", "-d", "/tmp/calendario-1.6.85.apk").stdout.strip()[:200], flush=True)
abre()
pulsa(["Ahora no"], "v85-clave", intentos=3, obligatorio=False)
foto("a1-185-abierta")
adb("shell", "run-as", PAQUETE, "ls", "databases")
print("  base en la 1.6.85:", adb("shell", "run-as", PAQUETE, "ls", "-l", "databases").stdout.strip()[:200], flush=True)
print("  espacio en datos:", adb("shell", "df", "-h", "/data").stdout.strip().splitlines()[-1:], flush=True)
print("  versionCode instalado:", adb("shell", "dumpsys", "package", PAQUETE).stdout.split("versionCode=")[-1][:6] if "versionCode=" in adb("shell", "dumpsys", "package", PAQUETE).stdout else "?", flush=True)
adb("shell", "am", "force-stop", PAQUETE)
time.sleep(2)
adb("logcat", "-c")

print("== 2) instalo la 1.6.86 encima y la abro (migracion 13 -> 14)", flush=True)
print(adb("install", "-r", "/tmp/calendario-1.6.86.apk").stdout.strip()[:200], flush=True)
abre()
pulsa(["Ahora no"], "v86-clave", intentos=3, obligatorio=False)
foto("a2-186-abierta")
crash = adb("logcat", "-d", "-b", "crash").stdout
open("%s/crash.txt" % EV, "w", encoding="utf-8").write(crash)
print("  ventana al frente:", [l for l in adb("shell", "dumpsys", "window", "windows").stdout.splitlines() if "mCurrentFocus" in l][:1], flush=True)
print("  versionCode tras migrar:", adb("shell", "dumpsys", "package", PAQUETE).stdout.split("versionCode=")[-1][:6] if "versionCode=" in adb("shell", "dumpsys", "package", PAQUETE).stdout else "?", flush=True)
print("  cierres en el registro:", len(crash.strip().splitlines()), "lineas", flush=True)
if "FATAL" in crash or "IllegalStateException" in crash or "Migration" in crash:
    fallos.append("la migracion dejo cierres")
    print("  AVISO: hay un fallo en el registro", flush=True)

print("== 3) anado la suscripcion", flush=True)
pulsa(["Más opciones", "More options"], "b1-menu")
time.sleep(2)
pulsa(["Configuraci", "Ajustes", "Settings"], "b2-ajustes", desplazar=True)
time.sleep(5)
pulsa(["Gestionar calendarios", "Administrar calendarios"], "b3-calendarios", desplazar=True)
time.sleep(5)
pulsa(["Más opciones", "More options"], "b4-menu-cal")
time.sleep(2)
pulsa(["Suscripciones"], "b5-suscripciones")
time.sleep(5)
pulsa(["Añadir suscripción"], "b6-boton")
time.sleep(3)
pulsa(["campo_nombre"], "b7-nombre")
adb("shell", "input", "text", NOMBRE.replace(" ", "%s"))
time.sleep(1)
pulsa(["campo_url"], "b8-url")
adb("shell", "input", "text", LOCAL)
time.sleep(1)
pulsa(["Aceptar", "OK"], "b9-ok")
time.sleep(30)
foto("c1-suscripciones-con-interruptor")
xml = volcar("c1-suscripciones")
interruptores = [n for n in nodos(xml) if (n.get("class") or "").endswith("Switch")]
print("  interruptores en la lista:", len(interruptores), flush=True)
if not interruptores:
    fallos.append("no hay interruptor en la lista de suscripciones")

print("== 4) vuelvo a Gestionar calendarios y edito el calendario", flush=True)
adb("shell", "input", "keyevent", "4")
time.sleep(5)
foto("c2-calendarios")
xml = volcar("c2-calendarios")
fila = busca(xml, [NOMBRE])
if fila is None:
    fallos.append("la suscripcion no sale en Gestionar calendarios")
    print("  FALLO: no veo la fila", flush=True)
else:
    tocar(fila)
    time.sleep(2)
    foto("c3-fila-elegida")
    pulsa(["Editar", "Edit"], "c4-lapiz")
    time.sleep(4)
    foto("c5-dialogo-editar")
    xml = volcar("c5-dialogo-editar")
    textos = [t for t in re.findall(r'(?:text|content-desc)="([^"]+)"', xml) if t.strip()]
    print("  en el dialogo:", textos[:14], flush=True)
    if not busca(xml, ["Icono"]):
        fallos.append("el dialogo no tiene el campo de icono")
    pulsa(["Icono"], "c6-icono")
    adb("shell", "input", "text", ICONO)
    time.sleep(1)
    foto("c7-icono-escrito")
    pulsa(["Aceptar", "OK"], "c8-ok")
    time.sleep(5)
    foto("c9-calendarios-con-icono")
    xml = volcar("c9-calendarios")
    if not busca(xml, ["%s %s" % (ICONO, NOMBRE)]):
        fallos.append("el icono no sale delante del nombre")
        print("  FALLO: no veo el icono en la lista", flush=True)
    else:
        print("  OK: el icono sale delante del nombre", flush=True)

print("== 5) dialogo del filtro", flush=True)
pulsa(["Más opciones", "More options"], "d1-menu")
time.sleep(2)
pulsa(["Filtrar eventos por tipo", "Filtrar"], "d2-filtro")
time.sleep(4)
foto("d3-filtro")
xml = volcar("d3-filtro")
textos = [t for t in re.findall(r'text="([^"]+)"', xml) if t.strip()]
print("  en el filtro:", textos[:14], flush=True)

crash = adb("logcat", "-d", "-b", "crash").stdout
open("%s/crash-final.txt" % EV, "w", encoding="utf-8").write(crash)
if "FATAL" in crash:
    fallos.append("cierres al final")

print("RESULTADO:", "OK" if not fallos else "FALLO %r" % (fallos,), flush=True)
sys.exit(0 if not fallos else 1)
