import subprocess, sys

# Toque por coordenadas: no depende del volcado de uiautomator, que desde el cambio
# de la barra devuelve el arbol del lanzador en vez del de la app.
x = int(sys.argv[1])
y = int(sys.argv[2])
print(f"toco en {x},{y}")
subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
