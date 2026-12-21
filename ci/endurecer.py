import sys

# 1) driver: adb con tiempo limite corto y tolerante, menos reintentos
p = 'ci/camino_suscripciones.py'
s = open(p, encoding='utf-8').read()

old = """def adb(*a, timeout=240):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)"""
new = """class Resultado:
    def __init__(self, stdout=""):
        self.stdout = stdout


def adb(*a, timeout=45):
    # Nunca dejar que un adb colgado se coma la corrida entera.
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        print("AVISO: adb %r se paso de tiempo" % (a[:3],), flush=True)
        return Resultado()


def exec_out(*a, timeout=120):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=timeout).stdout or b""
    except subprocess.TimeoutExpired:
        print("AVISO: adb %r se paso de tiempo" % (a[:3],), flush=True)
        return b\"\""""
assert s.count(old) == 1
s = s.replace(old, new, 1)

# los exec-out que quedaban sueltos
s = s.replace(
    """        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)""",
    """        f.write(exec_out("exec-out", "screencap", "-p"))""", 1)
s = s.replace(
    """    xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout""",
    """    xml = exec_out("exec-out", "cat", "/sdcard/ui.xml").decode("utf-8", "replace")""", 1)
s = s.replace(
    """        datos = subprocess.run(
            ["adb", "exec-out", "run-as", PAQUETE, "cat", "databases/events.db" + sufijo],
            capture_output=True).stdout""",
    """        datos = exec_out("exec-out", "run-as", PAQUETE, "cat", "databases/events.db" + sufijo)""", 1)

s = s.replace("def pulsa(etiquetas, nombre, intentos=5, pausa=2, obligatorio=True, desplazar=False):",
              "def pulsa(etiquetas, nombre, intentos=4, pausa=1.5, obligatorio=True, desplazar=False):", 1)
open(p, 'w', encoding='utf-8').write(s)
print('driver endurecido')

# 2) workflow: tope de 15 minutos para el recorrido y que el paso falle si falla
w = '.github/workflows/oficial.yml'
s = open(w, encoding='utf-8').read()
old = """          python3 ci/camino_suscripciones.py
          echo 'Listo'"""
new = """          set +e
          timeout 900 python3 ci/camino_suscripciones.py
          CODIGO=$?
          set -e
          echo "codigo del recorrido: $CODIGO" | tee -a evidencia/resumen.txt || true
          test "$CODIGO" -eq 0
          echo 'Listo'"""
assert s.count(old) == 1
s = s.replace(old, new, 1)
open(w, 'w', encoding='utf-8').write(s)
print('workflow endurecido')
