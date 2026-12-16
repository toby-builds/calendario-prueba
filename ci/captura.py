"""Captura solo cuando la pantalla es la de la app y se ve lo que se busca.

Uso: python3 ci/captura.py <archivo.png> [texto que debe verse]

Si hay otra aplicacion encima (la tienda, el navegador) o no se ve el texto, se vuelve a la
app y se reintenta. Si no se consigue, no se escribe la captura y el paso falla: mejor una
captura que falta que una captura que no prueba nada.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
LANZADOR = PAQUETE + "/org.fossify.calendar.activities.MainActivity"
archivo = sys.argv[1]
texto = sys.argv[2] if len(sys.argv) > 2 else ""


def volcar():
    try:
        subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui-captura.xml"], capture_output=True, timeout=30)
        return subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui-captura.xml"], capture_output=True, text=True, timeout=30).stdout
    except Exception as error:
        print("volcado fallido:", error)
        return ""


def en_la_app(xml):
    if PAQUETE not in xml:
        return False
    if texto and texto.lower() not in xml.lower():
        return False
    return True


for intento in range(8):
    xml = volcar()
    if en_la_app(xml):
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=open(archivo, "wb"), timeout=60)
        print("captura hecha:", archivo)
        sys.exit(0)
    print("la pantalla no es la que toca, se vuelve a la app")
    subprocess.run(["adb", "shell", "input", "keyevent", "4"], capture_output=True, timeout=30)
    time.sleep(1)
    subprocess.run(["adb", "shell", "am", "start", "-W", "-n", LANZADOR], capture_output=True, timeout=60)
    time.sleep(8)

open(archivo + ".no-valida.xml", "w").write(volcar())
sys.exit("no se pudo capturar la pantalla de la app con el texto: " + texto)
