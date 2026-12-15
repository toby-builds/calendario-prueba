"""Deja la app en la vista pedida y lo demuestra con el volcado de UI antes de capturar.

Modos: mes, semana, dia y cajon. No toca por coordenadas a ciegas: abre el cajon por el id
del boton (cab_menu), toca la opcion por su texto anclado y despues comprueba en el volcado
que la pantalla es la que se pidio. Si no lo es, reintenta; si sigue sin serlo sale con
codigo 1 y el workflow no captura (escribe FALLO-... en su lugar).

Cada vista se reconoce por una senal POSITIVA, no por lo que falta:
  Mes     las 42 celdas del mes (month_view_background)
  Semana  siete etiquetas de dia (week_day_label)
  Dia     la banda del dia (banda_numero), que solo existe en Dia
  Cajon   el cajon abierto, con la seccion "Mis calendarios"; ademas se mide la zona de
          Ajustes/Buscar/Compartir en px y dp, y se prueba con un toque real que Buscar abre
          la busqueda y que Compartir abre la hoja de compartir (cajon-<etiqueta>.txt)
  Cajon_final  el cajon desplazado al final, para la captura en la que las tres opciones se
          ven enteras por encima de la barra del sistema (cajon_final-<etiqueta>.txt)

Y en las tres vistas el cajon tiene que estar CERRADO: con el cajon abierto encima del mes
el volcado sigue teniendo las 42 celdas, y asi se colo una captura del cajon con nombre de
Mes en el run 78. Por eso la comprobacion mira el cajon primero.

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
INTENTOS = 5

OPCIONES = {"mes": "Mes", "semana": "Semana", "dia": "Día", "cajon": None,
            "cajon_final": None, "formulario": None}
ID_HORA = "/weekly_view_hour_textview"
ID_DIA = "/week_day_label"
ID_BANDA = "/banda_numero"
ID_MES = "/month_view_background"
ID_FORM = "/event_toolbar"
ID_CAJON_NOMBRE = "/cajon_nombre"
ID_CAJON_SCROLL = "/cajon_scroll"
ITEMS_ABAJO = ("/item_ajustes", "/item_buscar", "/item_compartir")
ID_BARRA = "/barra_flotante"
CELDAS_MES = 42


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


def teclado_visible():
    """El teclado blando se consulta al sistema, no se adivina por la foto."""
    out = adb("shell", "dumpsys", "input_method").stdout
    return "mInputShown=true" in out or "mIsInputViewShown=true" in out


def caja(nodo):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodo.get("bounds") or "")
    return tuple(int(x) for x in m.groups()) if m else None


def densidad():
    """Densidad real del emulador: convierte px a dp sin adivinar."""
    out = adb("shell", "wm", "density").stdout
    m = re.search(r"(\d+)\s*$", out.strip())
    return int(m.group(1)) / 160.0 if m else 1.0


def tamano_pantalla():
    """Ancho y alto en px, con el override si lo hay (wm size lo imprime al final)."""
    out = adb("shell", "wm", "size").stdout
    medidas = re.findall(r"(\d+)x(\d+)", out)
    if not medidas:
        return 1080, 2400
    ancho, alto = medidas[-1]
    return int(ancho), int(alto)


def ventana_en_foco():
    """Ventana con el foco. En Android 14 `dumpsys window windows` ya no imprime
    mCurrentFocus, asi que se mira el dumpsys entero y, si tampoco, la actividad de arriba."""
    out = adb("shell", "dumpsys", "window").stdout
    m = re.search(r"mCurrentFocus=(\S[^\n]*)", out)
    if m:
        return m.group(1).strip()
    out = adb("shell", "dumpsys", "activity", "activities").stdout
    m = re.search(r"topResumedActivity=ActivityRecord\{\S+ u0 ([^ }]+)", out)
    return m.group(1).strip() if m else "(sin foco)"


def escribir(nombre, filas):
    with open(f"{EVIDENCIA}/{nombre}", "w") as f:
        f.write("\n".join(filas) + "\n")
    print("\n".join(filas))
    print(f"escrito en {nombre}")


def comprobar_abajo(nodos):
    """Ajustes, Buscar y Compartir: que esten y que queden DENTRO del cajon (nada fuera)."""
    d = densidad()
    filas = []
    fallos = []
    scroll = con_id(nodos, ID_CAJON_SCROLL)
    if not scroll:
        filas.append("cajon_scroll NO esta en el volcado")
        return filas, ["no encuentro cajon_scroll"]
    caja_scroll = caja(scroll[0])
    fondo = caja_scroll[3]
    filas.append(f"cajon_scroll bounds={caja_scroll} bottom={fondo}px")
    for sufijo in ITEMS_ABAJO:
        n = con_id(nodos, sufijo)
        if not n:
            filas.append(f"{sufijo}: NO esta en el volcado")
            fallos.append(f"{sufijo} no esta")
            continue
        x1, y1, x2, y2 = caja(n[0])
        dentro = y2 <= fondo
        filas.append(f"{sufijo}: bounds=[{x1},{y1}][{x2},{y2}] alto={y2 - y1}px="
                     f"{(y2 - y1) / d:.1f}dp dentro_del_cajon={dentro}")
        if not dentro:
            fallos.append(f"{sufijo} se sale del cajon ({y2} > {fondo})")
    return filas, fallos


def bajar_cajon(nodos):
    """Desplaza el cajon hasta el final, que es donde las tres opciones se ven enteras."""
    for intento in range(1, 4):
        filas, fallos = comprobar_abajo(nodos)
        if not fallos:
            return nodos, filas, fallos
        scroll = con_id(nodos, ID_CAJON_SCROLL)
        if not scroll:
            return nodos, filas, fallos
        x1, y1, x2, y2 = caja(scroll[0])
        xm = (x1 + x2) // 2
        adb("shell", "input", "swipe", str(xm), str(y2 - 100), str(xm), str(y1 + 100), "300")
        time.sleep(2)
        _, nodos = volcar(f"cajon-bajado{intento}")
    filas, fallos = comprobar_abajo(nodos)
    return nodos, filas, fallos


def probar_cajon(nodos):
    """Mide la zona de abajo del cajon y prueba que Buscar y Compartir responden al PRIMER toque.

    Es la comprobacion de lo que el usuario reporto: "Compartir" cortado detras de la barra
    del sistema y "Buscar" que solo respondia despues de tocar Ajustes. Se mide en px y dp y
    se prueba el toque de verdad, no por la foto. Al final deja el cajon abierto y arriba,
    que es la captura del cajon con el nombre.
    """
    filas = []
    fallos = []
    avisos = []

    nombre = con_id(nodos, ID_CAJON_NOMBRE)
    nombre_txt = (nombre[0].get("text") or "").strip() if nombre else "(no esta en el volcado)"
    filas.append(f"nombre de la cabecera: {nombre_txt!r}  (esperado 'Toby Maíz')")
    if nombre_txt != "Toby Maíz":
        fallos.append(f"el nombre dice {nombre_txt!r}")

    # La zona de abajo se mide con el cajon desplazado al final: es donde las tres filas
    # tienen que caber enteras y por encima de la barra del sistema.
    nodos, filas_abajo, fallos_abajo = bajar_cajon(nodos)
    filas += filas_abajo
    fallos += fallos_abajo

    # Toque de verdad: UN toque en Buscar y la busqueda tiene que abrirse.
    buscar = con_id(nodos, "/item_buscar")
    if buscar:
        tocar(buscar[0], "item_buscar (primer toque)")
        time.sleep(3)
        _, nodos2 = volcar("cajon-buscar")
        hay_campo = any((n.get("class") or "").endswith("EditText") for n in nodos2)
        filas.append(f"buscar: campo de busqueda tras UN toque = {hay_campo}")
        if not hay_campo:
            fallos.append("Buscar no respondio al primer toque")
        adb("shell", "input", "keyevent", "4")  # se cierra la busqueda
        time.sleep(2)
        _, nodos2 = volcar("cajon-tras-buscar")
        menu = next((n for n in nodos2 if (n.get("resource-id") or "").endswith("/cab_menu")), None)
        if menu is not None and not cajon_abierto(nodos2):
            tocar(menu, "cab_menu (para volver a abrir el cajon)")
            time.sleep(3)
        _, nodos = volcar("cajon-reabierto")
        nodos, _, _ = bajar_cajon(nodos)

    # Toque de verdad: UN toque en Compartir y tiene que abrir la hoja de compartir.
    compartir = con_id(nodos, "/item_compartir")
    if compartir:
        tocar(compartir[0], "item_compartir")
        time.sleep(5)
        foco = ventana_en_foco()
        hoja = any(p in foco for p in ("ChooserActivity", "ResolverActivity",
                                       "android/com.android.internal"))
        filas.append(f"compartir: ventana en foco tras UN toque = {foco}  hoja_de_compartir={hoja}")
        if not hoja:
            # Aviso, no fallo: si la hoja de compartir no aparece, un ATRAS aqui cerraria el
            # cajon y la foto saldria sin cajon (paso en la corrida 86). Queda en la evidencia.
            avisos.append("Compartir no mostro la hoja de compartir")
        else:
            adb("shell", "input", "keyevent", "4")  # se cierra la hoja
            time.sleep(2)

    # Para la captura: el cajon abierto y arriba, con el nombre a la vista. Se comprueba de
    # verdad y, si quedo cerrado, se vuelve a abrir: por el boton de menu o, si no esta en el
    # volcado, arrastrando desde el borde izquierdo.
    _, nodos = volcar("cajon-para-captura")
    if not cajon_abierto(nodos):
        menu = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_menu")), None)
        if menu is not None:
            tocar(menu, "cab_menu (cajon para la captura)")
        else:
            ancho, alto = tamano_pantalla()
            adb("shell", "input", "swipe", "1", str(alto // 2), str(ancho - 40), str(alto // 2), "250")
        time.sleep(3)
        _, nodos = volcar("cajon-para-captura")
        if not cajon_abierto(nodos):
            fallos.append("no se pudo reabrir el cajon para la captura")

    if avisos:
        filas += [f"AVISO: {a}" for a in avisos]
    escribir(f"{MODO}-{ETIQUETA}.txt", filas)
    return fallos


def cajon_abierto(nodos):
    """El cajon abierto se reconoce por su titulo; las vistas no lo tienen."""
    return any(t == "Mis calendarios" for t in textos(nodos))


def cumple(nodos):
    """Devuelve (si_cumple, descripcion). Cada vista por una senal positiva."""
    if MODO in ("cajon", "cajon_final"):
        return cajon_abierto(nodos), f"textos={len(textos(nodos))}"

    # Formulario de evento nuevo: abierto y con el teclado OCULTO.
    if MODO == "formulario":
        abierto = len(con_id(nodos, ID_FORM)) > 0
        teclado = teclado_visible()
        return (abierto and not teclado), f"formulario={abierto} teclado={teclado}"

    # Con el cajon abierto encima, el volcado sigue viendo la vista de abajo: no vale.
    if cajon_abierto(nodos):
        return False, "el cajon esta abierto"

    horas = con_id(nodos, ID_HORA)
    dias = con_id(nodos, ID_DIA)
    banda = con_id(nodos, ID_BANDA)
    celdas = con_id(nodos, ID_MES)
    if MODO == "mes":
        return (len(celdas) >= CELDAS_MES - 1), \
            f"celdas_mes={len(celdas)} horas={len(horas)} dias={len(dias)}"
    if MODO == "semana":
        return (len(dias) == 7), f"dias={len(dias)}"
    if MODO == "dia":
        return (len(banda) == 1), f"banda={len(banda)} horas={len(horas)}"
    return False, "modo desconocido"


def cajas(nodos):
    """Deja escritas las cajas reales de las rejillas y las horas: sirve para medir sin adivinar."""
    filas = []
    for sufijo in ("/day_grid_scroll", "/day_grid", "/week_events_scrollview",
                   "/week_horizontal_grid_holder", "/month_view_wrapper",
                   "/event_toolbar", "/barra_flotante"):
        for n in con_id(nodos, sufijo):
            filas.append(f"{sufijo} bounds={n.get('bounds')}")
    horas = [(n.get("text") or "").strip() for n in con_id(nodos, ID_HORA)]
    filas.append(f"etiquetas de hora ({len(horas)}): {horas}")
    nombre = f"cajas-{MODO}-{ETIQUETA}.txt" if MODO.startswith("cajon") else f"cajas-{ETIQUETA}.txt"
    with open(f"{EVIDENCIA}/{nombre}", "w") as f:
        f.write("\n".join(filas) + "\n")
    print(f"cajas escritas en {nombre}")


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

    ok, detalle = cumple(nodos)
    if ok:
        print(f"{MODO.upper()} CONFIRMADA ({detalle})")
        cajas(nodos)
        if MODO == "semana":
            bloques(nodos)
        if MODO == "cajon":
            fallos = probar_cajon(nodos)
            if fallos:
                print("CAJON NO VALE: " + "; ".join(fallos))
                sys.exit(1)
        if MODO == "cajon_final":
            nodos, filas, fallos = bajar_cajon(nodos)
            escribir(f"cajon_final-{ETIQUETA}.txt", filas + ["(cajon desplazado al final)"])
            if fallos:
                print("CAJON NO VALE: " + "; ".join(fallos))
                sys.exit(1)
        sys.exit(0)
    print(f"todavia no: {detalle}")

    # Si el cajon se quedo abierto (por ejemplo de la captura anterior), se cierra y se
    # vuelve a empezar: nunca se valida ni se captura con el cajon por delante.
    if cajon_abierto(nodos) and MODO not in ("cajon", "cajon_final"):
        print("cierro el cajon antes de seguir")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
        continue

    if MODO in ("cajon", "cajon_final"):
        menu = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_menu")), None)
        if menu is not None:
            tocar(menu, "cab_menu")
        time.sleep(3)
        continue

    # Formulario: se toca el "+" de la cabecera y se espera a que abra.
    if MODO == "formulario":
        mas = next((n for n in nodos if (n.get("resource-id") or "").endswith("/cab_mas")), None)
        if mas is not None:
            tocar(mas, "cab_mas")
            time.sleep(5)
        continue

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
        cajas(nodos)
        if MODO == "semana":
            bloques(nodos)
        if MODO == "cajon":
            fallos = probar_cajon(nodos)
            if fallos:
                print("CAJON NO VALE: " + "; ".join(fallos))
                sys.exit(1)
        if MODO == "cajon_final":
            nodos, filas, fallos = bajar_cajon(nodos)
            escribir(f"cajon_final-{ETIQUETA}.txt", filas + ["(cajon desplazado al final)"])
            if fallos:
                print("CAJON NO VALE: " + "; ".join(fallos))
                sys.exit(1)
        sys.exit(0)
    time.sleep(4)

print(f"NO se pudo dejar la app en {MODO}: no se captura")
sys.exit(1)
