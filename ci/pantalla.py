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
BOTONES = ["ok", "de acuerdo", "deny", "denegar", "no permitir"]


def volcar():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui-pantalla.xml"], capture_output=True)
    return subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui-pantalla.xml"], capture_output=True, text=True).stdout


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
        elegido = None
        for nodo in ET.fromstring(xml).iter("node"):
            rid = (nodo.get("resource-id") or "").strip()
            texto = (nodo.get("text") or "").strip().lower()
            if rid == "android:id/button1" or texto in BOTONES:
                if nodo.get("clickable") == "true" or rid == "android:id/button1":
                    elegido = nodo
                    break
        if elegido is None:
            print("aviso sin boton conocido")
            return 0
        punto = centro(elegido)
        if punto is None:
            return 0
        print("cerrando aviso:", (elegido.get("text") or "").strip() or elegido.get("resource-id"))
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True)
        time.sleep(2)
    return 0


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


if __name__ == "__main__":
    orden = sys.argv[1]
    if orden == "cerrar-avisos":
        sys.exit(cerrar_avisos())
    if orden == "esperar":
        sys.exit(esperar(sys.argv[2], sys.argv[3]))
    sys.exit("orden desconocida: " + orden)
