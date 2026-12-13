import re, subprocess, sys, xml.etree.ElementTree as ET
etiqueta = sys.argv[1]
subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True)
xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
open("evidencia/pantalla.xml", "w").write(xml)
for nodo in ET.fromstring(xml).iter("node"):
    t = (nodo.get("text") or "") + " " + (nodo.get("content-desc") or "")
    if etiqueta.lower() in t.lower():
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds"))
        if not m:
            continue
        x = (int(m.group(1)) + int(m.group(3))) // 2
        y = (int(m.group(2)) + int(m.group(4))) // 2
        print(f"toco '{nodo.get('text')}' en {x},{y}")
        subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
        sys.exit(0)
print("no encontre:", etiqueta)
