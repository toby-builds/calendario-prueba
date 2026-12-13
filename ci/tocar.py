import re, subprocess, sys, time, xml.etree.ElementTree as ET

etiqueta = sys.argv[1]


def volcar():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True)
    xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
    open("evidencia/pantalla.xml", "w").write(xml)
    return xml


# La pantalla tarda en pintar: se intenta tres veces antes de darlo por perdido.
for intento in range(1, 4):
    xml = volcar()
    nodos = 0
    for nodo in ET.fromstring(xml).iter("node"):
        nodos += 1
        t = (nodo.get("text") or "") + " " + (nodo.get("content-desc") or "")
        if etiqueta.lower() in t.lower():
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds"))
            if not m:
                continue
            x = (int(m.group(1)) + int(m.group(3))) // 2
            y = (int(m.group(2)) + int(m.group(4))) // 2
            print(f"intento {intento}: {nodos} nodos, toco '{nodo.get('text')}' en {x},{y}")
            subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
            sys.exit(0)
    print(f"intento {intento}: {nodos} nodos, no esta '{etiqueta}'")
    time.sleep(2)
print("no encontre:", etiqueta)
