"""Cierra los avisos que tapa la pantalla y espera a que se vea un texto.

Uso:
  python3 ci/pantalla.py cerrar-avisos
  python3 ci/pantalla.py esperar "Prueba 01" 90
Busca por texto y por nombre accesible, nunca por coordenadas fijas.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

AVISOS = ["fake version", "version falsa", "versión falsa", "background", "segundo plano"]
PAQUETE = "com.calendario.propio.clon.debug"
LANZADOR = PAQUETE + "/org.fossify.calendar.activities.MainActivity"
BOTONES = ["ok", "de acuerdo", "deny", "denegar", "no permitir"]


def volcar(intentos=3):
    """Nunca se queda colgado y nunca devuelve un volcado viejo: si el volcado falla, reintenta."""
    for _ in range(intentos):
        try:
            subprocess.run(["adb", "shell", "rm", "-f", "/sdcard/ui-pantalla.xml"], capture_output=True, timeout=30)
            salida = subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui-pantalla.xml"],
                                    capture_output=True, text=True, timeout=60)
            texto = (salida.stdout or "") + (salida.stderr or "")
            if "dumped" in texto:
                xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui-pantalla.xml"],
                                     capture_output=True, text=True, timeout=30).stdout
                if xml.strip():
                    return xml
        except Exception as error:
            print("volcado fallido:", error)
        time.sleep(2)
    print("FALLO: no se pudo volcar la pantalla")
    return ""


def nodos(xml):
    try:
        return list(ET.fromstring(xml).iter("node"))
    except Exception:
        return []


def centro(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def cerrar_avisos(veces=6):
    for _ in range(veces):
        xml = volcar()
        bajo = xml.lower()
        if not any(a in bajo for a in AVISOS):
            print("sin avisos encima")
            return 0
        # Solo se toca un BOTON de verdad: el texto del aviso lleva un enlace a la tienda y
        # tocarlo abre el navegador. Por eso se exige clase Button y que sea clicable.
        elegido = None
        for nodo in ET.fromstring(xml).iter("node"):
            rid = (nodo.get("resource-id") or "").strip()
            clase = (nodo.get("class") or "").strip()
            texto = (nodo.get("text") or "").strip().lower()
            es_boton = clase.endswith("Button")
            if not es_boton or nodo.get("clickable") != "true":
                continue
            if rid == "android:id/button1" or texto in BOTONES:
                elegido = nodo
                break
        if elegido is None:
            print("aviso sin boton conocido")
            return 0
        punto = centro(elegido)
        if punto is None:
            return 0
        print("cerrando aviso:", (elegido.get("text") or "").strip() or elegido.get("resource-id"))
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
        time.sleep(2)
        # Si el toque abrio otra aplicacion (tienda, navegador), se vuelve a la nuestra.
        despues = volcar()
        if PAQUETE not in despues:
            subprocess.run(["adb", "shell", "input", "keyevent", "4"], capture_output=True, timeout=30)
            time.sleep(1)
            subprocess.run(["adb", "shell", "am", "start", "-n", LANZADOR], capture_output=True, timeout=60)
            time.sleep(3)
    return 0


def tocar_id(final_id, intentos=6):
    """Toca un elemento por su resource-id (sin el prefijo del paquete), nunca por coordenadas."""
    for _ in range(intentos):
        xml = volcar()
        for n in nodos(xml):
            rid = n.get("resource-id") or ""
            if rid.endswith("/" + final_id):
                punto = centro(n)
                if punto is not None:
                    subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])],
                                   capture_output=True, timeout=30)
                    time.sleep(2)
                    print("tocado:", rid)
                    return 0
        time.sleep(2)
    print("no aparecio:", final_id)
    return 1


def esperar(texto, segundos):
    limite = time.time() + int(segundos)
    while time.time() < limite:
        xml = volcar()
        if texto.lower() in xml.lower():
            print("ya se ve:", texto)
            return 0
        time.sleep(3)
    print("FALLO: no se vio en pantalla:", texto)
    return 1


def tocar(texto, intentos=6):
    """Toca un boton por su texto, sin coordenadas fijas. Reintenta si no aparece."""
    for intento in range(intentos):
        xml = volcar()
        for nodo in ET.fromstring(xml).iter("node"):
            visible = (nodo.get("text") or "").strip().lower()
            clase = (nodo.get("class") or "").strip()
            if visible != texto.strip().lower():
                continue
            if nodo.get("clickable") != "true" and not clase.endswith("Button"):
                continue
            punto = centro(nodo)
            if punto is None:
                continue
            print("tocando:", texto)
            subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
            time.sleep(2)
            return 0
        time.sleep(3)
    print("FALLO: no aparecio el boton:", texto)
    return 1


def tocar_desc(descripcion, intentos=6):
    """Toca un boton por su nombre accesible (content-desc), sin coordenadas fijas."""
    for intento in range(intentos):
        xml = volcar()
        for nodo in ET.fromstring(xml).iter("node"):
            etiqueta = (nodo.get("content-desc") or "").strip().lower()
            if etiqueta != descripcion.strip().lower():
                continue
            punto = centro(nodo)
            if punto is None:
                continue
            print("tocando:", descripcion)
            subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
            time.sleep(2)
            return 0
        time.sleep(3)
    print("FALLO: no aparecio el boton con nombre:", descripcion)
    return 1


if __name__ == "__main__":
    orden = sys.argv[1]
    if orden == "cerrar-avisos":
        sys.exit(cerrar_avisos())
    if orden == "esperar":
        sys.exit(esperar(sys.argv[2], sys.argv[3]))
    if orden == "tocar-id":
        sys.exit(tocar_id(sys.argv[2]))
    if orden == "tocar-desc":
        sys.exit(tocar_desc(sys.argv[2]))
    if orden == "tocar":
        sys.exit(tocar(sys.argv[2]))
    if orden == "volcar":
        print(volcar())
        sys.exit(0)
    sys.exit("orden desconocida: " + orden)
