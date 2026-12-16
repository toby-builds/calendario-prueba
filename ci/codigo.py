"""Escribe el codigo de recuperacion en la app y pulsa Guardar.

Uso: python3 ci/codigo.py <codigo> [carpeta_evidencia]
Busca el campo por su clase y el boton por su texto, no por coordenadas a ciegas.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

codigo = sys.argv[1]
evidencia = sys.argv[2] if len(sys.argv) > 2 else "evidencia"


def volcar():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui-codigo.xml"], capture_output=True)
    return subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui-codigo.xml"], capture_output=True, text=True).stdout


def centro(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def buscar(xml, clase_final=None, texto=None):
    for nodo in ET.fromstring(xml).iter("node"):
        clase = nodo.get("class") or ""
        visible = nodo.get("text") or ""
        if clase_final and clase.endswith(clase_final):
            return nodo
        if texto and texto.lower() in visible.strip().lower():
            return nodo
    return None


def quitar_dialogo_del_sistema(xml):
    """El sistema pregunta si dejar la app siempre en segundo plano. Tapa todo:
    se responde DENY (no cambia nada del telefono) y se sigue."""
    if "background" not in xml.lower():
        return False
    negar = buscar(xml, texto="DENY")
    if negar is None:
        negar = buscar(xml, texto="DENEGAR")
    if negar is None:
        return False
    punto = centro(negar)
    subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True)
    time.sleep(2)
    return True


campo = None
xml = ""
for intento in range(30):
    xml = volcar()
    if quitar_dialogo_del_sistema(xml):
        continue
    campo = buscar(xml, clase_final="EditText")
    if campo is not None:
        break
    time.sleep(1)

if campo is None:
    open(evidencia + "/codigo-sin-campo.xml", "w").write(xml)
    sys.exit("no aparecio el campo del codigo")

# El teclado puede tapar el boton Guardar y tragarse el toque. Se escribe, se comprueba que
# el campo quedo con el codigo, y se esconde el teclado antes de buscar el boton.
def escribir_codigo():
    for intento in range(3):
        punto = centro(campo)
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
        time.sleep(1)
        subprocess.run(["adb", "shell", "input", "text", codigo], capture_output=True, timeout=30)
        time.sleep(1)
        actual = buscar(volcar(), clase_final="EditText")
        escrito = (actual.get("text") or "").strip() if actual is not None else ""
        if len(escrito) >= 20:
            print("codigo escrito en el campo,", len(escrito), "caracteres")
            return True
        print("el campo quedo vacio, se intenta otra vez")
    return False


if not escribir_codigo():
    open(evidencia + "/codigo-sin-escribir.xml", "w").write(volcar())
    sys.exit("no se pudo escribir el codigo en el campo")
subprocess.run(["adb", "shell", "input", "keyevent", "4"], capture_output=True, timeout=30)
time.sleep(1)

boton = buscar(volcar(), texto="Guardar")
if boton is None:
    sys.exit("no aparecio el boton Guardar")
punto = centro(boton)
subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
time.sleep(3)

xml = volcar()
open(evidencia + "/codigo-despues.xml", "w").write(xml)
if buscar(xml, clase_final="EditText") is not None:
    # Segundo intento, con el teclado ya escondido.
    boton = buscar(volcar(), texto="Guardar")
    if boton is not None:
        punto = centro(boton)
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
        time.sleep(3)
        xml = volcar()
        open(evidencia + "/codigo-despues-2.xml", "w").write(xml)
if buscar(xml, clase_final="EditText") is not None:
    sys.exit("el dialogo sigue abierto: el codigo no se acepto")
print("codigo aceptado, el dialogo se cerro")
