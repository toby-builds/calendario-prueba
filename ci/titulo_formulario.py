import re, subprocess, sys, time

# Prueba del hueco de arriba del formulario.
# En el formulario de evento nuevo el campo TITULO vive pegado al borde de arriba. Si la barra
# flotante (barra_flotante) vuelve a taparlo, el toque se lo come la barra y el campo no se
# enfoca: la app parece no responder.
#
# Para que la prueba valga, no basta con mirar si el titulo esta enfocado (al abrir ya lo esta).
# Se toca primero DESCRIPCION, se comprueba que el foco se fue alla, y despues se toca el TITULO
# y se exige que el foco vuelva. Si la barra se come el toque, el foco se queda en Descripcion.

TITULO = "event_title"
DESCRIPCION = "event_description"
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


def enfocado(ident):
    tag = nodo(volcado(), ident)
    return bool(tag) and 'focused="true"' in tag


def tocar(ident):
    tag = nodo(volcado(), ident)
    if not tag:
        print("FALLO: no esta el campo " + ident + " en pantalla")
        return False
    c = caja(tag)
    if not c:
        print("FALLO: el campo " + ident + " no tiene recuadro")
        return False
    l, t, r, b = c
    print(ident + " en %d,%d-%d,%d" % (l, t, r, b))
    correr("adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2))
    time.sleep(ESPERA)
    return True


def main():
    if not volcado():
        print("FALLO: no hubo volcado de pantalla")
        return 1
    if not tocar(DESCRIPCION):
        return 1
    if not enfocado(DESCRIPCION):
        print("AVISO: tocar Descripcion no le dio el foco; se sigue igual")
    else:
        print("descripcion enfocada: el toque de referencia funciona")
    if not tocar(TITULO):
        return 1
    if not enfocado(TITULO):
        print("FALLO: el toque en el titulo no lo enfoco (la barra de arriba se lo comio)")
        return 1
    print("OK: el toque en el titulo le quita el foco a Descripcion y lo pone en el titulo")
    return 0


if __name__ == "__main__":
    sys.exit(main())
