"""Deja la app en la vista pedida y lo demuestra con el volcado de UI antes de capturar.

Modos: mes, semana, dia y cajon. No toca por coordenadas a ciegas: abre el cajon por el id
del boton (cab_menu), toca la opcion por su texto anclado y despues comprueba en el volcado
que la pantalla es la que se pidio. Si no lo es, reintenta; si sigue sin serlo sale con
codigo 1 y el workflow no captura (escribe FALLO-... en su lugar).

Como se reconoce cada vista en el volcado:
  Mes     sin etiqueta de hora (weekly_view_hour_textview), sin etiqueta de dia (week_day_label)
          y sin la banda del dia (banda_numero)
  Semana  siete etiquetas de dia
  Dia     la banda del dia (banda_numero), que solo existe en la vista Dia
  Cajon   el cajon abierto, con la seccion "Mis calendarios"

Uso: python3 ci/vista.py <mes|semana|dia|cajon> [carpeta_evidencia] [etiqueta]
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PAQUETE = "com.calendario.propio.clon.debug"
MODO = (sys.argv[1] if len(sys.argv) > 1 else "semana").lower()
EVIDENCIA = sys.argv[2] if len(sys.argv) > 2 else "evidencia"
ETIQUETA = sys.argv[3] if len(sys.argv) > 3 else MODO
INTENTOS = 4

OPCIONES = {"mes": "Mes", "semana": "Semana", "dia": "Día", "cajon": None}
ID_HORA = "/weekly_view_hour_textview"
ID_DIA = "/week_day_label"
ID_BANDA = "/banda_numero"


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, text=True)


def volcar(nombre):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("exec-out", "cat", "/sdcard/ui.xml").stdout
    with open(f"{EVIDENCIA}/{nombre}.xml", "w") as f:
        f.write(xml)
    try:
        return xml, list(ET.fromstring(xml).iter("node"))
    except ET.ParseError:
        return xml, []


def centro(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    if not m:
        return None
    return (int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2


def tocar(nodo, etiqueta):
    punto = centro(nodo)
    if not punto:
        return False
    adb("shell", "input", "tap", str(punto[0]), str(punto[1]))
    print(f"toco {etiqueta} en {punto[0]},{punto[1]}")
    return True


def con_id(nodos, sufijo):
    return [n for n in nodos if (n.get("resource-id") or "").endswith(sufijo)]


def textos(nodos):
    return [(n.get("text") or "").strip() for n in nodos if (n.get("text") or "").strip()]


def cajon_abierto(nodos):
    return any(t == "Mis calendarios" or t in OPCIONES.values() for t in textos(nodos))


def cumple(nodos):
    """Devuelve (si_cumple, descripcion) para el modo pedido."""
    horas = con_id(nodos, ID_HORA)
    dias = con_id(nodos, ID_DIA)
    banda = con_id(nodos, ID_BANDA)
    if MODO == "mes":
        return (len(horas) == 0 and len(dias) == 0 and len(banda) == 0), \
            f"horas={len(horas)} dias={len(dias)} banda={len(banda)}"
    if MODO == "semana":
        return (len(dias) == 7), f"dias={len(dias)}"
    if MODO == "dia":
        return (len(banda) == 1), f"banda={len(banda)} horas={len(horas)}"
    if MODO == "cajon":
        return cajon_abierto(nodos), f"textos={len(textos(nodos))}"
    return False, "modo desconocido"


def bloques(nodos):
    """Donde cae cada bloque de evento: sirve para comprobar los carriles de la Semana."""
    filas = [
        f"{(n.get('resource-id') or '').split('/')[-1]} text={n.get('text') or ''!r} bounds={n.get('bounds')}"
        for n in nodos
        if (n.get("resource-id") or "").endswith(("/week_event_label", "/week_event_holder"))
    ]
    with open(f"{EVIDENCIA}/bloques-{ETIQUETA}.txt", "w") as f:
        f.write("\n".join(filas) + "\n")
    print(f"bloques de evento en pantalla: {len(filas)}")


if MODO not in OPCIONES:
    print(f"modo desconocido: {MODO}")
    sys.exit(2)

for intento in range(1, INTENTOS + 1):
    print(f"intento {intento} para {MODO}")
    xml, nodos = volcar(f"{MODO}-intento{intento}")
    if not nodos:
        print("volcado vacio, se espera y se reintenta")
        time.sleep(4)
        continue

    paquetes = {n.get("package") for n in nodos if n.get("package")}
    if PAQUETE not in paquetes:
        print(f"la app no esta en pantalla (paquetes vistos: {sorted(paquetes)})")
        adb("shell", "am", "start", "-W", "-n", f"{PAQUETE}/org.fossify.calendar.activities.MainActivity")
        time.sleep(8)
        continue

    if MODO == "cajon":
        if cajon_abierto(nodos):
            print("CAJON CONFIRMADO")
            sys.exit(0)
        menu = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_menu")), None)
        if menu is not None:
            tocar(menu, "cab_menu")
        time.sleep(3)
        continue

    ok, detalle = cumple(nodos)
    if ok:
        print(f"{MODO.upper()} CONFIRMADA ({detalle})")
        if MODO == "semana":
            bloques(nodos)
        sys.exit(0)

    # Abrir el cajon por su boton (id cab_menu). Si ya esta abierto, se va directo a la opcion.
    if not cajon_abierto(nodos):
        menu = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_menu")), None)
        if menu is not None:
            tocar(menu, "cab_menu")
            time.sleep(3)
            xml, nodos = volcar(f"{MODO}-cajon{intento}")

    opcion = next((n for n in nodos if (n.get("text") or "").strip() == OPCIONES[MODO]), None)
    if opcion is None:
        print(f"no encuentro la opcion {OPCIONES[MODO]} en el cajon; reintento")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
        continue

    tocar(opcion, OPCIONES[MODO])
    time.sleep(6)
    xml, nodos = volcar(f"{MODO}-despues{intento}")
    ok, detalle = cumple(nodos)
    print(f"tras tocar {OPCIONES[MODO]}: {detalle}")
    if ok:
        print(f"{MODO.upper()} CONFIRMADA ({detalle})")
        if MODO == "semana":
            bloques(nodos)
        sys.exit(0)
    time.sleep(4)

print(f"NO se pudo dejar la app en {MODO}: no se captura")
sys.exit(1)
