"""Deja la app en la vista Semana y lo demuestra con el volcado de UI.

No toca por coordenadas a ciegas: busca el boton del cajon por su id, la opcion por su
texto anclado, y despues de tocar comprueba en el volcado que la pantalla es la Semana
( siete etiquetas de dia con letra y numero: "Lu\\n14" ). Si no lo es, reintenta y al final
sale con error, para que el workflow no capture una pantalla equivocada.

Uso: python3 ci/semana.py [carpeta_de_evidencia]
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
EVIDENCIA = sys.argv[1] if len(sys.argv) > 1 else "evidencia"
INTENTOS = 4
DIAS_SEMANA = 7
ETIQUETA_DIA = re.compile(r"^(Lu|Ma|Mi|Ju|Vi|S[áa]|Do)\s*\n?\s*\d{1,2}$")
OPCION_SEMANA = re.compile(r"^Semana$")


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, text=True)


def volcar(nombre):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("exec-out", "cat", "/sdcard/ui.xml").stdout
    with open(f"{EVIDENCIA}/{nombre}.xml", "w") as f:
        f.write(xml)
    try:
        return xml, list(ET.fromstring(xml).iter("node"))
    except ET.ParseError:
        return xml, []


def centro(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    if not m:
        return None
    return (int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2


def tocar(nodo, etiqueta):
    punto = centro(nodo)
    if not punto:
        return False
    adb("shell", "input", "tap", str(punto[0]), str(punto[1]))
    print(f"toco {etiqueta} en {punto[0]},{punto[1]}")
    return True


def volcar_bloques(nodos):
    """Deja escrito donde cae cada bloque de evento: sirve para comprobar los carriles."""
    filas = []
    for n in nodos:
        rid = n.get("resource-id") or ""
        if rid.endswith("/week_event_label") or rid.endswith("/week_event_holder"):
            filas.append(f"{rid.split('/')[-1]} text={n.get('text') or ''!r} bounds={n.get('bounds')}")
    with open(f"{EVIDENCIA}/bloques.txt", "w") as f:
        f.write("\n".join(filas) + "\n")
    print(f"bloques de evento en pantalla: {len(filas)}")


def dias_visibles(nodos):
    return [n for n in nodos if ETIQUETA_DIA.match((n.get("text") or "").strip())]


for intento in range(1, INTENTOS + 1):
    print(f"intento {intento}")
    xml, nodos = volcar(f"semana-intento{intento}")
    if not nodos:
        print("volcado vacio, se espera y se reintenta")
        time.sleep(4)
        continue

    paquetes = {n.get("package") for n in nodos if n.get("package")}
    if PAQUETE not in paquetes:
        print(f"la app no esta en pantalla (paquetes vistos: {sorted(paquetes)})")
        adb("shell", "am", "start", "-W", "-n", f"{PAQUETE}/org.fossify.calendar.activities.MainActivity")
        time.sleep(8)
        continue

    dias = dias_visibles(nodos)
    if len(dias) == DIAS_SEMANA:
        print(f"SEMANA CONFIRMADA: {len(dias)} etiquetas de dia en el volcado")
        volcar_bloques(nodos)
        sys.exit(0)

    # Abrir el cajon por su boton (id cab_menu), no por coordenadas ni por texto:
    # su descripcion es el nombre de la app, no "menu".
    menu = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_menu")), None)
    if menu is not None:
        tocar(menu, "cab_menu")
        time.sleep(3)
        xml, nodos = volcar(f"semana-cajon{intento}")

    opcion = next((n for n in nodos if OPCION_SEMANA.match((n.get("text") or "").strip())), None)
    if opcion is None:
        print("no encuentro la opcion Semana en el cajon; reintento")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
        continue

    tocar(opcion, "Semana")
    time.sleep(6)
    xml, nodos = volcar(f"semana-despues{intento}")
    dias = dias_visibles(nodos)
    print(f"tras tocar Semana: {len(dias)} etiquetas de dia")
    if len(dias) == DIAS_SEMANA:
        print("SEMANA CONFIRMADA")
        sys.exit(0)
    time.sleep(4)

print("NO se pudo dejar la app en Semana: no se captura")
sys.exit(1)
