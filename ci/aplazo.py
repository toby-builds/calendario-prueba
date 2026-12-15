import re, sqlite3, subprocess, sys, time

# Prueba del aplazo: al posponer un aviso tiene que quedar en la cortina cuanto se aplazo y a
# que hora vuelve a sonar ("Pospuesto 10 min - suena a las 3:55 p. m."), en silencio.
#
# Se lanza la pantalla del aplazo con el id de un evento de la base, se toca una opcion del
# dialogo y se mira la notificacion que queda puesta.

PAQUETE = "com.calendario.propio.clon.debug"
ACTIVIDAD = PAQUETE + "/org.fossify.calendar.activities.SnoozeReminderActivity"
ESPERA = 2.5


def correr(*a):
    return subprocess.run(list(a), capture_output=True, text=True).stdout


def crudo(*a):
    return subprocess.run(list(a), capture_output=True).stdout


def id_de_un_evento():
    datos = crudo("adb", "exec-out", "run-as", PAQUETE, "cat", "databases/events.db")
    if not datos:
        return None
    with open("/tmp/aplazo.db", "wb") as f:
        f.write(datos)
    wal = crudo("adb", "exec-out", "run-as", PAQUETE, "cat", "databases/events.db-wal")
    if wal:
        with open("/tmp/aplazo.db-wal", "wb") as f:
            f.write(wal)
    try:
        c = sqlite3.connect("/tmp/aplazo.db")
        fila = c.execute("select id from events order by id limit 1").fetchone()
        return fila[0] if fila else None
    except Exception as e:
        print("no se pudo leer la base: " + str(e))
        return None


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


def tocar_texto(texto, buscado):
    for m in re.finditer(r"<node[^>]*>", texto):
        tag = m.group(0)
        if buscado not in tag:
            continue
        c = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not c:
            continue
        l, t, r, b = (int(v) for v in c.groups())
        if r > l and b > t:
            correr("adb", "shell", "input", "tap", str((l + r) // 2), str((t + b) // 2))
            return True
    return False


def main():
    evento = id_de_un_evento()
    if evento is None:
        print("FALLO: no hay ningun evento en la base para aplazar")
        return 1
    print("evento de prueba: " + str(evento))
    correr("adb", "shell", "am", "start", "-W", "-n", ACTIVIDAD, "--el", "event_id", str(evento))
    time.sleep(ESPERA)
    texto = volcado()
    if not tocar_texto(texto, "minutos"):
        print("FALLO: no aparecio el dialogo del aplazo con sus opciones")
        return 1
    time.sleep(ESPERA)
    avisos = correr("adb", "shell", "dumpsys", "notification", "--noredact")
    if "Pospuesto" not in avisos:
        print("FALLO: no quedo la notificacion del aplazo")
        return 1
    linea = ""
    for l in avisos.splitlines():
        if "Pospuesto" in l:
            linea = l.strip()
            break
    print("aviso: " + linea[:200])
    if "suena a las" not in avisos:
        print("FALLO: el aviso no dice a que hora vuelve a sonar")
        return 1
    print("OK: el aplazo deja en la cortina cuanto se aplazo y a que hora vuelve")
    return 0


if __name__ == "__main__":
    sys.exit(main())
