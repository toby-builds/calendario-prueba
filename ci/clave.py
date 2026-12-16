"""Escribe la contrasena del calendario en los dialogos de la app.

Uso:
  python3 ci/clave.py crear <contrasena>
  python3 ci/clave.py abrir <contrasena>
  python3 ci/clave.py cambiar <vieja> <nueva>

Busca los campos por su clase y los botones por su texto, nunca por coordenadas fijas.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

evidencia = "evidencia"


def volcar(intentos=4):
    """Volcado fresco de la pantalla. Si el volcado falla, no sirve el archivo viejo."""
    for _ in range(intentos):
        try:
            subprocess.run(["adb", "shell", "rm", "-f", "/sdcard/ui-clave.xml"], capture_output=True, timeout=30)
            salida = subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui-clave.xml"],
                                    capture_output=True, text=True, timeout=60)
            texto = (salida.stdout or "") + (salida.stderr or "")
            if "dumped" not in texto:
                time.sleep(2)
                continue
            xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui-clave.xml"],
                                 capture_output=True, text=True, timeout=30).stdout
            if xml.strip():
                return xml
        except Exception as error:
            print("volcado fallido:", error)
        time.sleep(2)
    print("FALLO: no se pudo volcar la pantalla")
    return ""


def centro(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def nodos(xml):
    try:
        return list(ET.fromstring(xml).iter("node"))
    except Exception:
        return []


def campos(xml):
    return [n for n in nodos(xml) if (n.get("class") or "").endswith("EditText")]


def boton(xml, texto):
    for n in nodos(xml):
        if (n.get("text") or "").strip().lower() == texto.lower():
            clase = (n.get("class") or "")
            if n.get("clickable") == "true" or clase.endswith("Button"):
                return n
    return None


def tocar(nodo):
    punto = centro(nodo)
    if punto is None:
        return False
    subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])], capture_output=True, timeout=30)
    time.sleep(1)
    return True


def escribir(campo, texto):
    if not tocar(campo):
        return False
    subprocess.run(["adb", "shell", "input", "text", texto], capture_output=True, timeout=30)
    time.sleep(1)
    return True


def ocultar_teclado():
    subprocess.run(["adb", "shell", "input", "keyevent", "4"], capture_output=True, timeout=30)
    time.sleep(1)


def pulsar(texto, intentos=4):
    """Toca el boton y comprueba que de verdad paso algo: si sigue ahi, vuelve a tocar."""
    for intento in range(intentos):
        xml = volcar()
        b = boton(xml, texto)
        if b is None:
            time.sleep(2)
            continue
        ocultar_teclado()
        time.sleep(1)
        xml = volcar()
        b = boton(xml, texto) or b
        punto = centro(b)
        if punto is None:
            return False
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])],
                       capture_output=True, timeout=30)
        time.sleep(6)
        xml = volcar()
        if boton(xml, texto) is None:
            return True
        # El toque no hizo nada: probar un poco mas arriba dentro del mismo boton.
        print(f"el boton {texto} sigue ahi tras el toque {intento + 1}, reintento")
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(max(punto[1] - 30, 0))],
                       capture_output=True, timeout=30)
        time.sleep(6)
        xml = volcar()
        if boton(xml, texto) is None:
            return True
    return False


def esperar_campos(cantidad, segundos=60):
    limite = time.time() + segundos
    while time.time() < limite:
        xml = volcar()
        encontrados = campos(xml)
        if len(encontrados) >= cantidad:
            return encontrados
        time.sleep(2)
    return []


def rellenar(valores):
    for indice, valor in enumerate(valores):
        xml = volcar()
        encontrados = campos(xml)
        if indice >= len(encontrados):
            return False
        escribir(encontrados[indice], valor)
    return True


def escribir_trozos(campo, texto, trozo=8):
    """Escribe de a pocos: una cadena larga de un tiron a veces pierde caracteres."""
    if not tocar(campo):
        return False
    for i in range(0, len(texto), trozo):
        subprocess.run(["adb", "shell", "input", "text", texto[i:i + trozo]],
                       capture_output=True, timeout=30)
        time.sleep(0.4)
    time.sleep(1)
    return True


def limpio(texto):
    return re.sub(r"[^0-9A-Z]", "", (texto or "").upper())


def borrar_campo():
    subprocess.run(["adb", "shell", "input", "keyevent", "123"], capture_output=True, timeout=30)
    for _ in range(70):
        subprocess.run(["adb", "shell", "input", "keyevent", "67"], capture_output=True, timeout=30)
    time.sleep(1)


orden = sys.argv[1]

if orden == "crear":
    clave = sys.argv[2]
    if len(esperar_campos(2)) < 2:
        open(evidencia + "/clave-sin-campos.xml", "w").write(volcar())
        sys.exit("no aparecio el dialogo para crear la contrasena")
    if not rellenar([clave, clave]):
        sys.exit("no se pudieron llenar los dos campos")
    if not pulsar("Crear"):
        sys.exit("no aparecio el boton Crear")
    print("contrasena creada desde la app")
    sys.exit(0)

if orden == "abrir":
    clave = sys.argv[2]
    if len(esperar_campos(1)) < 1:
        open(evidencia + "/clave-sin-campos.xml", "w").write(volcar())
        sys.exit("no aparecio el dialogo para abrir")
    if not rellenar([clave]):
        sys.exit("no se pudo escribir la contrasena")
    if not pulsar("Abrir"):
        sys.exit("no aparecio el boton Abrir")
    xml = volcar()
    if "Esa no es la contrasena" in xml:
        sys.exit("la app rechazo la contrasena")
    print("calendario abierto desde la app")
    sys.exit(0)

if orden == "cambiar":
    vieja, nueva = sys.argv[2], sys.argv[3]
    if len(esperar_campos(3)) < 3:
        open(evidencia + "/clave-sin-campos.xml", "w").write(volcar())
        sys.exit("no aparecio el dialogo para cambiar la contrasena")
    if not rellenar([vieja, nueva, nueva]):
        sys.exit("no se pudieron llenar los tres campos")
    if not pulsar("Cambiar"):
        sys.exit("no aparecio el boton Cambiar")
    xml = volcar()
    if "Esa no es la contrasena actual" in xml:
        sys.exit("la app rechazo la contrasena actual")
    print("contrasena cambiada desde la app")
    sys.exit(0)


if orden == "codigo":
    codigo = limpio(sys.argv[2])
    if len(codigo) != 52:
        sys.exit("el codigo no tiene 52 caracteres utiles: " + str(len(codigo)))
    entrado = False
    for intento in range(3):
        encontrados = esperar_campos(1, 30)
        if not encontrados:
            break
        escribir_trozos(encontrados[0], codigo)
        ocultar_teclado()
        xml = volcar()
        open(evidencia + "/codigo-tecleado.xml", "w").write(xml)
        escrito = limpio("".join((n.get("text") or "") for n in campos(xml)))
        print("en el campo hay", len(escrito), "caracteres utiles (intento", intento + 1, ")")
        if escrito != codigo:
            print("el tecleo no llego completo: se borra y se repite")
            borrar_campo()
            continue
        b = boton(xml, "Entrar")
        punto = centro(b) if b is not None else None
        if punto is None:
            sys.exit("no aparecio el boton Entrar")
        subprocess.run(["adb", "shell", "input", "tap", str(punto[0]), str(punto[1])],
                       capture_output=True, timeout=30)
        time.sleep(8)
        xml = volcar()
        if boton(xml, "Entrar") is None:
            entrado = True
            break
        print("la app no cerro el dialogo del codigo; se revisa el aviso")
        if "Ese codigo no sirve" in xml:
            print("la app dice: Ese codigo no sirve")
        borrar_campo()
    if not entrado:
        sys.exit("no se pudo entrar con el codigo de recuperacion")
    print("entrado con el codigo de recuperacion")
    sys.exit(0)

if orden == "guardar":
    clave = sys.argv[2]
    if len(esperar_campos(2)) < 2:
        open(evidencia + "/clave-sin-campos.xml", "w").write(volcar())
        sys.exit("no aparecio el dialogo de contrasena nueva")
    if not rellenar([clave, clave]):
        sys.exit("no se pudieron llenar los dos campos")
    if not pulsar("Guardar"):
        sys.exit("no aparecio el boton Guardar")
    print("contrasena nueva guardada")
    sys.exit(0)

sys.exit("orden desconocida: " + orden)
