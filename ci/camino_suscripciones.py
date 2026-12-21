"""Recorre el camino de verdad de las suscripciones en el emulador.

Ajustes -> Gestionar calendarios -> menu de tres puntos -> Suscripciones ->
Anadir suscripcion -> nombre y direccion reales -> Aceptar.
Comprueba que no se cae, que el calendario nuevo aparece, que los eventos entran y que
se puede quitar sin caerse. Deja capturas y un resumen en evidencia/.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
EV = "evidencia"
REAL = "https://pub.fotmob.com/prod/pub/api/v2/calendar/team/8633.ics"
LOCAL = "http://10.0.2.2:8787/real-madrid.ics"
NOMBRE = "Real Madrid"

fallos = []


def adb(*a, timeout=240):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)


def foto(nombre):
    with open("%s/%s.png" % (EV, nombre), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def volcar(nombre):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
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


def textos(nombre):
    xml = open("%s/%s.xml" % (EV, nombre), encoding="utf-8", errors="ignore").read()
    return [t for t in re.findall(r'text="([^"]+)"', xml)]


def pulsa(etiquetas, nombre, intentos=5, pausa=2, obligatorio=True, desplazar=False):
    for i in range(intentos):
        xml = volcar(nombre)
        n = busca(xml, etiquetas)
        if n is not None:
            tocar(n)
            print("OK: pulso %r (%s)" % (etiquetas[0], nombre), flush=True)
            return True
        if desplazar:
            adb("shell", "input", "swipe", "540", "1600", "540", "900", "300")
        time.sleep(pausa)
    print("FALLO: no encuentro %r (%s)" % (etiquetas, nombre), flush=True)
    print("   textos en pantalla: %r" % (textos(nombre)[:25],), flush=True)
    if obligatorio:
        fallos.append("no encuentro %s" % nombre)
    return False


def crash():
    salida = adb("logcat", "-d", "-b", "crash").stdout or ""
    lineas = [l for l in salida.splitlines() if PAQUETE in l]
    with open("%s/c-crash.txt" % EV, "w", encoding="utf-8") as f:
        f.write(salida)
    return lineas


def base():
    adb("shell", "am", "force-stop", PAQUETE)
    time.sleep(2)
    for sufijo in ("", "-wal", "-shm"):
        datos = subprocess.run(
            ["adb", "exec-out", "run-as", PAQUETE, "cat", "databases/events.db" + sufijo],
            capture_output=True).stdout
        with open("/tmp/eventos.db" + sufijo, "wb") as f:
            f.write(datos or b"")
    import sqlite3
    c = sqlite3.connect("/tmp/eventos.db")
    total = c.execute("select count(*) from events").fetchone()[0]
    fuera = c.execute("select count(*) from events where source='suscripcion'").fetchone()[0]
    calendarios = [r[0] for r in c.execute("select title from event_types order by id")]
    titulos = [r[0] for r in c.execute(
        "select title from events where source='suscripcion' order by start_ts limit 3")]
    c.close()
    return total, fuera, calendarios, titulos


def arrancar():
    adb("shell", "am", "force-stop", PAQUETE)
    time.sleep(2)
    adb("shell", "am", "start", "-W", "-n", PAQUETE + "/org.fossify.calendar.activities.MainActivity")
    time.sleep(14)
    pulsa(["Ahora no"], "c0-clave", intentos=3, pausa=2, obligatorio=False)
    time.sleep(3)


def ir_a_suscripciones(prefijo):
    arrancar()
    foto(prefijo + "-1-calendario")
    pulsa(["Más opciones", "More options"], prefijo + "-2-menu")
    time.sleep(3)
    foto(prefijo + "-3-menu-abierto")
    pulsa(["Configuraci", "Ajustes", "Settings", "Preferencias"], prefijo + "-4-ajustes", desplazar=True)
    time.sleep(6)
    foto(prefijo + "-5-ajustes")
    pulsa(["Gestionar calendarios", "Administrar calendarios"], prefijo + "-6-calendarios", desplazar=True)
    time.sleep(6)
    foto(prefijo + "-7-calendarios")
    pulsa(["Más opciones", "More options"], prefijo + "-8-menu-calendarios")
    time.sleep(3)
    foto(prefijo + "-9-menu-calendarios")
    pulsa(["Suscripciones"], prefijo + "-10-suscripciones")
    time.sleep(6)
    foto(prefijo + "-11-suscripciones")


def anadir(url, prefijo):
    xml = volcar(prefijo + "-boton")
    boton = busca(xml, ["Añadir suscripción", "Agregar suscripción", "Añadir suscripcion"])
    alto = 0
    for n in nodos(xml):
        m = re.match(r"\[0,0\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if m:
            alto = int(m.group(2))
    if boton is None:
        fallos.append("no encuentro el boton de anadir suscripcion")
        print("FALLO: no hay boton de anadir suscripcion", flush=True)
        return False
    m = re.match(r"\[\d+,\d+\]\[\d+,(\d+)\]", boton.get("bounds"))
    abajo = int(m.group(1)) if m else 0
    dentro = abajo <= alto
    print("boton de anadir: %s alto pantalla=%d -> %s" % (
        boton.get("bounds"), alto, "dentro" if dentro else "SE SALE POR ABAJO"), flush=True)
    if not dentro:
        fallos.append("el boton se sale por abajo")
    tocar(boton)
    time.sleep(4)
    foto(prefijo + "-12-dialogo")
    if not pulsa(["campo_nombre"], prefijo + "-13-nombre"):
        return False
    adb("shell", "input", "text", NOMBRE.replace(" ", "%s"))
    time.sleep(1)
    if not pulsa(["campo_url"], prefijo + "-14-url"):
        return False
    adb("shell", "input", "text", url)
    time.sleep(2)
    foto(prefijo + "-15-relleno")
    pulsa(["Aceptar", "OK"], prefijo + "-16-ok")
    time.sleep(30)
    foto(prefijo + "-17-lista")
    xml = volcar(prefijo + "-18-lista")
    fila = busca(xml, [NOMBRE])
    if fila is None:
        fallos.append("la suscripcion no aparece en la lista")
        print("FALLO: la suscripcion no aparece en la lista", flush=True)
        return False
    print("OK: la suscripcion aparece en la lista", flush=True)
    return True


def quitar(prefijo):
    xml = volcar(prefijo + "-fila")
    fila = busca(xml, [NOMBRE])
    if fila is None:
        fallos.append("no encuentro la fila para quitar")
        return False
    c = centro(fila)
    adb("shell", "input", "swipe", str(c[0]), str(c[1]), str(c[0]), str(c[1]), "1200")
    time.sleep(4)
    foto(prefijo + "-18-confirmar")
    pulsa(["Sí", "Si,", "Sí,"], prefijo + "-19-confirmar")
    time.sleep(8)
    foto(prefijo + "-20-quitada")
    xml = volcar(prefijo + "-21-quitada")
    if busca(xml, [NOMBRE]) is not None:
        fallos.append("la suscripcion sigue en la lista despues de quitarla")
        print("FALLO: sigue en la lista", flush=True)
        return False
    print("OK: la suscripcion se quito sin caerse", flush=True)
    return True


def main():
    print("== red", flush=True)
    print(adb("shell", "ping", "-c", "1", "-W", "4", "pub.fotmob.com").stdout, flush=True)

    antes = base()
    print("antes: eventos=%d de fuera=%d calendarios=%r" % (antes[0], antes[1], antes[2]), flush=True)
    with open("%s/resumen.txt" % EV, "w", encoding="utf-8") as f:
        f.write("antes: eventos=%d de fuera=%d calendarios=%r\n" % (antes[0], antes[1], antes[2]))

    print("== camino hasta Suscripciones", flush=True)
    ir_a_suscripciones("c1")
    if crash():
        fallos.append("la app se cayo al llegar a Suscripciones")

    print("== alta con la direccion real", flush=True)
    anadir(REAL, "c2")
    if crash():
        fallos.append("la app se cayo al anadir la suscripcion")
    despues = base()
    print("despues del alta real: eventos=%d de fuera=%d calendarios=%r titulos=%r" % despues, flush=True)
    with open("%s/resumen.txt" % EV, "a", encoding="utf-8") as f:
        f.write("tras el alta real: eventos=%d de fuera=%d calendarios=%r titulos=%r\n" % despues)

    if despues[1] == 0:
        print("AVISO: no entraron eventos con la direccion real (puede que el emulador no tenga"
              " salida a internet). Se repite con el mismo archivo servido desde el runner.", flush=True)
        ir_a_suscripciones("c3")
        quitar("c3")
        anadir(LOCAL, "c4")
        if crash():
            fallos.append("la app se cayo al anadir la suscripcion local")
        despues = base()
        print("despues del alta local: eventos=%d de fuera=%d calendarios=%r titulos=%r" % despues, flush=True)
        with open("%s/resumen.txt" % EV, "a", encoding="utf-8") as f:
            f.write("tras el alta local: eventos=%d de fuera=%d calendarios=%r titulos=%r\n" % despues)

    if despues[1] <= 0:
        fallos.append("no entraron eventos de la suscripcion")
    if len(despues[2]) <= len(antes[2]):
        fallos.append("no aparecio un calendario nuevo")
    else:
        print("OK: calendario nuevo: %r" % (despues[2],), flush=True)

    print("== los eventos en el calendario", flush=True)
    arrancar()
    time.sleep(4)
    foto("c5-calendario-con-eventos")
    pulsa(["Mes", "Semana", "Month"], "c5-vista", intentos=3, obligatorio=False)
    time.sleep(5)
    foto("c6-mes-con-eventos")
    if crash():
        fallos.append("la app se cayo al abrir el calendario con los eventos")

    print("== quitar la suscripcion", flush=True)
    ir_a_suscripciones("c7")
    quitar("c7")
    if crash():
        fallos.append("la app se cayo al quitar la suscripcion")
    final = base()
    print("final: eventos=%d de fuera=%d calendarios=%r" % (final[0], final[1], final[2]), flush=True)
    with open("%s/resumen.txt" % EV, "a", encoding="utf-8") as f:
        f.write("final: eventos=%d de fuera=%d calendarios=%r\n" % (final[0], final[1], final[2]))
        f.write("FALLOS: %r\n" % (fallos,))

    if fallos:
        print("RESULTADO: FALLO -> %r" % (fallos,), flush=True)
        sys.exit(1)
    print("RESULTADO: TODO OK", flush=True)


main()
