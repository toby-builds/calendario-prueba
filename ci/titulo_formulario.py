import re, subprocess, sys, time

# Prueba del hueco de arriba del formulario.
# En el formulario de evento nuevo el campo TITULO vive pegado al borde de arriba. Si la barra
# flotante (barra_flotante) vuelve a taparlo, el toque se lo come la barra y el campo no se
# enfoca: la app parece no responder. Esto toca el titulo donde esta y exige que quede enfocado.

IDENT = "event_title"
ESPERA = 1.5


def correr(*args):
    return subprocess.run(list(args), capture_output=True, text=True).stdout


def volcado():
    texto = ""
    for _ in range(5):
        correr("adb", "shell", "rm", "-f", "/sdcard/ui.xml")
        correr("adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml")
        texto = correr("adb", "shell", "cat", "/sdcard/ui.xml")
        if "bounds" in texto:
            return texto
        time.sleep(2)
    return texto


def nodo(texto, ident):
    patron = r"<node[^>]*resource-id=\"[^\"]*:id/" + re.escape(ident) + r"\"[^>]*>"
    for m in re.finditer(patron, texto):
        return m.group(0)
    return ""


def caja(tag):
    m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    if not m:
        return None
    l, t, r, b = (int(v) for v in m.groups())
    if r <= l or b <= t:
        return None
    return l, t, r, b


def main():
    texto = volcado()
    if not texto:
        print("FALLO: no hubo volcado de pantalla")
        return 1
    tag = nodo(texto, IDENT)
    if not tag:
        print("FALLO: no esta el campo " + IDENT + " en pantalla; no se puede probar el toque")
        return 1
    caja_titulo = caja(tag)
    if not caja_titulo:
        print("FALLO: el campo " + IDENT + " no tiene recuadro")
        return 1
    l, t, r, b = caja_titulo
    print("titulo en %d,%d-%d,%d" % (l, t, r, b))
    if 'focused="true"' in tag:
        print("ya venia enfocado: se toca igual para probar el toque")
    correr("adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2))
    time.sleep(ESPERA)
    texto = volcado()
    tag = nodo(texto, IDENT)
    if not tag:
        print("FALLO: despues del toque desaparecio el campo " + IDENT)
        return 1
    if 'focused="true"' not in tag:
        print("FALLO: el toque en el titulo no lo enfoco (la barra de arriba se lo comio)")
        return 1
    print("OK: el toque en el titulo lo enfoca")
    return 0


if __name__ == "__main__":
    sys.exit(main())
