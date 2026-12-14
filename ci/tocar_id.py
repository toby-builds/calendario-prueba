import re, subprocess, sys

# Toca una vista por su id, buscando su recuadro en el volcado del activity de arriba.
# Si no encuentra el recuadro, lo intenta con el volcado de uiautomator. Si tampoco,
# avisa y no toca: el guion decide entonces a donde tocar a mano.

objetivo = sys.argv[1]


def correr(*args):
    return subprocess.run(list(args), capture_output=True, text=True).stdout


def buscar_en_dumpsys():
    salida = correr("adb", "shell", "dumpsys", "activity", "top")
    # Las lineas del volcado llevan el recuadro como "l,t-r,b" antes del id.
    patron = re.compile(r"(-?\d+),(-?\d+)-(-?\d+),(-?\d+)\s+#[0-9a-fx]+\s+app:id/" + re.escape(objetivo) + r"\b")
    for linea in salida.splitlines():
        m = patron.search(linea)
        if m:
            l, t, r, b = (int(v) for v in m.groups())
            if r > l and b > t:
                return (l + r) // 2, (t + b) // 2
    return None


def buscar_en_uiautomator():
    correr("adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml")
    volcado = correr("adb", "shell", "cat", "/sdcard/ui.xml")
    for m in re.finditer(r'resource-id="[^"]*:id/' + re.escape(objetivo) + r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', volcado):
        l, t, r, b = (int(v) for v in m.groups())
        if r > l and b > t:
            return (l + r) // 2, (t + b) // 2
    for m in re.finditer(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*resource-id="[^"]*:id/' + re.escape(objetivo) + r'"', volcado):
        l, t, r, b = (int(v) for v in m.groups())
        if r > l and b > t:
            return (l + r) // 2, (t + b) // 2
    return None


punto = buscar_en_dumpsys()
if punto:
    print(f"{objetivo}: recuadro del volcado del activity -> {punto}")
else:
    print(f"{objetivo}: no salio en el volcado del activity, pruebo uiautomator")
    punto = buscar_en_uiautomator()
    if punto:
        print(f"{objetivo}: recuadro de uiautomator -> {punto}")

if not punto:
    print(f"{objetivo}: sin recuadro, no toco")
    sys.exit(1)

subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])])
print(f"{objetivo}: tocado en {punto[0]},{punto[1]}")
