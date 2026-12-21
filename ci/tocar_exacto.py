import re, subprocess, sys, time, xml.etree.ElementTree as ET

# Toca una vista cuyo texto sea EXACTAMENTE el pedido. Sirve para los dialogos, donde el
# nodo del mensaje contiene el texto del boton y tocar el centro cae en un enlace.

etiqueta = sys.argv[1]


def volcar():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True)
    return subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout


for intento in range(1, 4):
    xml = volcar()
    try:
        arbol = ET.fromstring(xml)
    except Exception:
        time.sleep(2)
        continue
    for nodo in arbol.iter("node"):
        t = (nodo.get("text") or "").strip()
        if t.lower() != etiqueta.lower():
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
        if not m:
            continue
        x = (int(m.group(1)) + int(m.group(3))) // 2
        y = (int(m.group(2)) + int(m.group(4))) // 2
        print(f"intento {intento}: toco '{t}' en {x},{y}")
        subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
        sys.exit(0)
    print(f"intento {intento}: no esta exactamente '{etiqueta}'")
    time.sleep(2)
print("no encontre:", etiqueta)
sys.exit(1)
