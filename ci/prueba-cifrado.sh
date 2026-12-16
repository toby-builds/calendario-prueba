#!/usr/bin/env bash
# Prueba del cifrado con contrasena, contra un servidor de mentira con 20 eventos inventados.
# 1) la app pide crear la contrasena; se crea y cifra sola los eventos
# 2) el servidor queda sin un solo titulo en claro y la app sigue leyendo todo
# 3) se cierra la app y se abre con la contrasena
# 4) se cambia la contrasena y todo se vuelve a cifrar con la nueva
# 5) telefono limpio: se borran los datos y se restaura con la contrasena
# 6) Instinct crea, edita y borra un evento cifrado desde fuera
set -euo pipefail
PACKAGE=com.calendario.propio.clon.debug
CLAVE="${CLAVE:?falta CLAVE de prueba}"
CLAVE2="${CLAVE2:?falta CLAVE2 de prueba}"
mkdir -p evidencia

adb wait-for-device
adb install apk/*.apk
adb shell setprop persist.sys.timezone America/Caracas || true
adb shell settings put system time_12_24 12 || true
adb shell cmd locale set-app-locales "$PACKAGE" --locales es-ES || true
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell cmd appops set "$PACKAGE" RUN_IN_BACKGROUND allow || true
launcher="$PACKAGE/org.fossify.calendar.activities.MainActivity"

al_salir() {
  adb exec-out screencap -p > evidencia/ultima-pantalla.png 2>/dev/null || true
  adb logcat -d -s CalendarioSync:V CalendarioCifrado:V AvisosFcm:V AndroidRuntime:E > evidencia/log-final.txt 2>/dev/null || true
}
trap al_salir EXIT

echo "== 1. primera apertura: crear la contrasena"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque1.txt || true
sleep 12
timeout 180 python3 ci/captura.py evidencia/1-crear-contrasena.png "Crea la contrasena" || true
timeout 180 python3 ci/clave.py crear "$CLAVE"
sleep 40
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
adb exec-out screencap -p > evidencia/2-ya-cifrado.png || true

echo "== 2. que la app haya cifrado sola, segun su propio registro"
adb logcat -d -s CalendarioSync:V CalendarioCifrado:V > evidencia/log-sincronizacion.txt || true
python3 - <<'PY' | tee evidencia/automatico.txt
import re, sys
texto = open('evidencia/log-sincronizacion.txt', errors='replace').read()
m = re.search(r"cifrar todo: terminado, cifrados=(\d+) fallidos=(\d+) pendientes=(\d+)", texto)
if not m:
    print("FALLO: la app no registro el cifrado automatico")
    sys.exit(1)
cifrados, fallidos, pendientes = map(int, m.groups())
print(f"cifrados={cifrados} fallidos={fallidos} pendientes={pendientes}")
if cifrados < 20 or pendientes != 0:
    print("FALLO: no cifro los 20 o quedo algo pendiente")
    sys.exit(1)
print("OK: la app cifro sola al abrir, sin boton ni preguntas")
PY

echo "== 2b. el KDF y su tiempo"
python3 - <<'PY' | tee evidencia/kdf.txt
import re, sys
texto = open('evidencia/log-sincronizacion.txt', errors='replace').read()
m = re.search(r"contrasena creada con (\S+) en (\d+) ms", texto)
if not m:
    print("FALLO: no se registro el KDF ni su tiempo")
    sys.exit(1)
print(f"kdf={m.group(1)} tiempo_creacion_ms={m.group(2)}")
d = re.search(r"calendario abierto, derivacion en (\d+) ms", texto)
if d:
    print(f"tiempo_desbloqueo_ms={d.group(1)}")
PY

echo "== 3. el servidor no puede tener nada en claro"
curl -s http://127.0.0.1:8787/_debug/rows > evidencia/mock-despues.json
python3 - <<'PY' | tee evidencia/cifrado.txt
import json, sys
filas = json.load(open('evidencia/mock-despues.json'))
vivas = [f for f in filas if not f['deleted']]
cifradas = [f for f in vivas if f.get('enc')]
claras = [f for f in vivas if not f.get('enc')]
print(f"filas={len(filas)} vivas={len(vivas)} cifradas={len(cifradas)} en_claro={len(claras)}")
if len(vivas) < 20:
    print("FALLO: faltan eventos en el servidor")
    sys.exit(1)
if claras:
    print("FALLO: quedaron eventos en claro en el servidor")
    sys.exit(1)
print("OK: el servidor solo tiene cajas cerradas")
PY

echo "== 4. cerrar la app y abrirla con la contrasena"
adb shell am force-stop "$PACKAGE"
sleep 3
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/captura.py evidencia/3-pide-contrasena.png "Calendario cerrado" || true
timeout 180 python3 ci/clave.py abrir "$CLAVE"
sleep 20
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Prueba 01" 90 || true
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e1.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e1.db-wal || true
python3 - <<'PY' | tee evidencia/local1.txt
import sqlite3
c = sqlite3.connect('/tmp/e1.db')
n = c.execute("select count(*) from events").fetchone()[0]
t = c.execute("select count(*) from events where title like 'Prueba%'").fetchone()[0]
print(f"eventos_locales={n} con_titulo={t}")
assert n >= 20 and t >= 20, "la app no tiene los eventos con su titulo tras abrir con la contrasena"
print("OK: abierta con la contrasena y leyendo descifrado")
PY

echo "== 5. cambiar la contrasena y volver a cifrar todo"
timeout 120 python3 ci/pantalla.py tocar-desc "Mas opciones" || timeout 120 python3 ci/pantalla.py tocar-desc "More options" || true
timeout 120 python3 ci/pantalla.py tocar "Cambiar la contrasena del calendario" || true
timeout 180 python3 ci/clave.py cambiar "$CLAVE" "$CLAVE2"
sleep 40
adb logcat -d -s CalendarioSync:V CalendarioCifrado:V > evidencia/log-cambio.txt || true
python3 - <<'PY' | tee evidencia/cambio.txt
import re, sys
texto = open('evidencia/log-cambio.txt', errors='replace').read()
if not re.search(r"contrasena cambiada con (\S+) en (\d+) ms", texto):
    print("FALLO: no se registro el cambio de contrasena")
    sys.exit(1)
m = re.search(r"cifrar todo: terminado, cifrados=(\d+) fallidos=(\d+) pendientes=(\d+)", texto)
if not m:
    print("FALLO: no se volvio a cifrar tras el cambio")
    sys.exit(1)
print("recifrados=" + m.group(1) + " pendientes=" + m.group(3))
if int(m.group(1)) < 20 or m.group(3) != "0":
    print("FALLO: no se recifro todo con la contrasena nueva")
    sys.exit(1)
print("OK: la contrasena nueva cifro todo otra vez")
PY

echo "== 6. telefono nuevo: se borran los datos y se restaura con la contrasena nueva"
adb shell pm clear "$PACKAGE" >/dev/null
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque2.txt || true
sleep 12
timeout 180 python3 ci/clave.py crear "$CLAVE2"
sleep 40
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/captura.py evidencia/4-restaurado.png "Prueba 01" || true
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e2.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e2.db-wal || true
python3 - <<'PY' | tee evidencia/local2.txt
import sqlite3
c = sqlite3.connect('/tmp/e2.db')
n = c.execute("select count(*) from events").fetchone()[0]
t = c.execute("select count(*) from events where title like 'Prueba%'").fetchone()[0]
print(f"restaurados={n} con_titulo={t}")
assert n >= 20 and t >= 20, "no restauro el calendario en el telefono limpio"
print("OK: restaurado completo con la contrasena")
PY

echo "== 7. Instinct crea un evento cifrado desde fuera"
SAL=$(adb shell run-as "$PACKAGE" cat shared_prefs/cifrado_calendario.xml | grep -o '<string name="sal">[^<]*' | sed 's/.*>//')
export SAL
echo "sal leida del telefono: ${#SAL} caracteres en base64" | tee evidencia/sal.txt
NUEVO=$(node ci/escribir.mjs "$CLAVE2" crear | tee evidencia/escribir1.txt | tail -1)
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/clave.py abrir "$CLAVE2" || true
sleep 20
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e3.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e3.db-wal || true
python3 ci/contar.py /tmp/e3.db "select count(*) from events where title like 'Instinct creo%'" evento_creado_visible | tee evidencia/creado.txt
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/clave.py abrir "$CLAVE2" || true
sleep 10
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/captura.py evidencia/5-creado.png "Instinct creo" || true

echo "== 8. Instinct lo edita"
node ci/escribir.mjs "$CLAVE2" editar "$NUEVO" | tee evidencia/escribir2.txt >/dev/null
adb shell am force-stop "$PACKAGE"
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/clave.py abrir "$CLAVE2" || true
sleep 20
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e4.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e4.db-wal || true
python3 ci/contar.py /tmp/e4.db "select count(*) from events where title = 'Instinct edito este'" titulo_nuevo | tee evidencia/editado.txt

echo "== 9. Instinct lo borra desde fuera"
node ci/escribir.mjs "$CLAVE2" borrar "$NUEVO" | tee evidencia/escribir3.txt >/dev/null
adb shell am force-stop "$PACKAGE"
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/clave.py abrir "$CLAVE2" || true
sleep 20
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e5.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e5.db-wal || true
python3 ci/contar.py /tmp/e5.db "select count(*) from events where title like 'Instinct %'" quedan_borrados 0 | tee evidencia/borrado.txt

adb shell am start -W -n "$launcher" || true
sleep 8
timeout 180 python3 ci/clave.py abrir "$CLAVE2" || true
sleep 10
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
adb exec-out screencap -p > evidencia/6-final.png

adb logcat -d -b crash > evidencia/crash.txt || true
echo "Prueba de cifrado con contrasena terminada"
