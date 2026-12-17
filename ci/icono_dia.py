import re, subprocess, sys, time, datetime

# Icono del dia: la app tiene un alias de actividad por cada dia del ano (Dia0101 ... Dia1231).
# Solo puede haber UNO encendido. El fallo que vio Toby: cada dia se encendia el nuevo y el
# anterior se quedaba, asi que el cajon se llenaba de iconos del mismo calendario.
#
# La prueba enciende a mano un dia viejo (como si hubiera quedado de ayer), abre la app y exige
# que quede encendido solo el de hoy.

PAQUETE = "com.calendario.propio.clon.debug"
ALIAS_VIEJO = "org.fossify.calendar.activities.SplashActivity.Dia0101"
PRINCIPAL = PAQUETE + "/org.fossify.calendar.activities.MainActivity"


def correr(*a):
    return subprocess.run(list(a), capture_output=True, text=True).stdout


def lanzadores():
    """Todos los iconos que el lanzador ve de esta app, sean del dia o no."""
    salida = correr("adb", "shell", "cmd", "package", "query-activities", "--brief",
                    "-a", "android.intent.action.MAIN",
                    "-c", "android.intent.category.LAUNCHER", PAQUETE)
    vistos = [l.strip() for l in salida.splitlines() if l.strip().startswith(PAQUETE + "/")]
    return sorted(set(vistos))


def dias_encendidos():
    # query-activities solo devuelve lo que el lanzador puede abrir: lo encendido.
    salida = correr("adb", "shell", "cmd", "package", "query-activities", "--brief",
                    "-a", "android.intent.action.MAIN",
                    "-c", "android.intent.category.LAUNCHER", PAQUETE)
    if "SplashActivity.Dia" not in salida:
        # respaldo: el volcado del paquete, buscando los alias marcados como encendidos
        volcado = correr("adb", "shell", "dumpsys", "package", PAQUETE)
        salida = "\n".join(l for l in volcado.splitlines() if "SplashActivity.Dia" in l and "enabled=true" in l)
    return sorted(set(re.findall(r"SplashActivity\.Dia(\d{4})", salida)))


def main():
    hoy = datetime.date.today().strftime("%m%d")
    print("dia de hoy segun el emulador: " + hoy)

    correr("adb", "shell", "pm", "enable", PAQUETE + "/" + ALIAS_VIEJO)
    time.sleep(1.5)
    antes = dias_encendidos()
    print("encendidos antes de abrir la app: " + (", ".join(antes) if antes else "ninguno"))
    if len(antes) < 2:
        print("AVISO: no se pudo dejar dos iconos encendidos para probar; se sigue igual")

    correr("adb", "shell", "am", "start", "-W", "-n", PRINCIPAL)
    time.sleep(5)
    despues = dias_encendidos()
    print("encendidos despues: " + (", ".join(despues) if despues else "ninguno"))
    if len(despues) != 1:
        print("FALLO: quedo mas de un icono del calendario encendido")
        return 1
    if despues[0] != hoy:
        print("FALLO: el icono encendido no es el del dia de hoy")
        return 1
    todos = lanzadores()
    print("iconos de la app en el lanzador: " + (", ".join(todos) if todos else "ninguno"))
    if len(todos) != 1 or not todos[0].endswith("Dia" + hoy):
        print("FALLO: el lanzador ve mas de un icono de la app")
        return 1
    print("OK: un solo icono, el de hoy (" + despues[0] + ")")

    # Deja el lanzador abierto para que el guion saque la foto del cajon.
    correr("adb", "shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    correr("adb", "shell", "input", "swipe", "540", "1500", "540", "500", "300")
    time.sleep(2)
    return 0


if __name__ == "__main__":
    sys.exit(main())
