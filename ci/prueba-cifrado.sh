#!/usr/bin/env bash
# Prueba del cifrado de punta a punta, contra un servidor de mentira con 20 eventos inventados.
# 1) la app pide el codigo, se lo damos y sube todo cifrado
# 2) el servidor queda sin un solo titulo en claro
# 3) se borran los datos de la app (telefono nuevo), se vuelve a poner el codigo y tiene que
#    restaurar los 20 eventos
set -euo pipefail
PACKAGE=com.calendario.propio.clon.debug
CODIGO="${CODIGO:?falta CODIGO de prueba}"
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

# Si algo se cae, queda la captura de donde se quedo: una corrida sin capturas no vale.
al_salir() {
  adb exec-out screencap -p > evidencia/ultima-pantalla.png 2>/dev/null || true
  adb logcat -d -s CalendarioSync:V AndroidRuntime:E > evidencia/log-sync-final.txt 2>/dev/null || true
}
trap al_salir EXIT

echo "== 1. primera apertura: tiene que pedir el codigo"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque1.txt || true
sleep 12
adb exec-out screencap -p > evidencia/1-pide-codigo.png || true
timeout 180 python3 ci/codigo.py "$CODIGO"
sleep 35
# Los avisos del sistema y el de Fossify tapan el calendario: se cierran por su texto
# y solo se hace la captura cuando los eventos se ven en pantalla.
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Prueba 01" 90 || true
adb exec-out screencap -p > evidencia/2-ya-cifrado.png || true

echo "== 1b. que tiene la app en la base local"
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e0.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e0.db-wal || true
python3 ci/contar.py /tmp/e0.db "select count(*) from events" eventos_locales 0 | tee evidencia/local0.txt || true
python3 ci/contar.py /tmp/e0.db "select count(*) from events where server_id is not null and server_id<>''" con_server_id 0 | tee -a evidencia/local0.txt || true
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8

echo "== 1c. lo que dijo la app de la migracion"
adb logcat -d -s CalendarioSync:V AndroidRuntime:E > evidencia/log-sync.txt || true
tail -30 evidencia/log-sync.txt || true

echo "== 2. el servidor no puede tener nada en claro"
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

echo "== 3. la app tiene los 20 con titulo"
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e1.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e1.db-wal || true
python3 - <<'PY' | tee evidencia/local1.txt
import sqlite3
c = sqlite3.connect('/tmp/e1.db')
n = c.execute("select count(*) from events").fetchone()[0]
t = c.execute("select count(*) from events where title like 'Prueba%'").fetchone()[0]
print(f"eventos_locales={n} con_titulo={t}")
assert n >= 20 and t >= 20, "la app no tiene los eventos con su titulo"
print("OK: la app los lee descifrados")
PY

echo "== 4. telefono nuevo: se borran los datos y se restaura con el codigo"
adb shell pm clear "$PACKAGE" >/dev/null
# Al borrar los datos se van tambien los permisos: sin ellos el sistema pone su propio
# dialogo encima y no se llega al del codigo.
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque2.txt || true
sleep 12
adb exec-out screencap -p > evidencia/4-pide-codigo-otra-vez.png || true
timeout 180 python3 ci/codigo.py "$CODIGO"
sleep 35
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Prueba 01" 90 || true
adb exec-out screencap -p > evidencia/5-restaurado.png || true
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
print("OK: restaurado completo en un telefono limpio")
PY

echo "== 5. Instinct crea un evento cifrado desde fuera"
NUEVO=$(node ci/escribir.mjs "$CODIGO" crear | tee evidencia/escribir1.txt | tail -1)
adb shell am force-stop "$PACKAGE"
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 22
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e3.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e3.db-wal || true
python3 ci/contar.py /tmp/e3.db "select count(*) from events where title like 'Instinct creo%'" evento_creado_visible | tee evidencia/creado.txt
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 10
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Instinct creo" 90 || true
adb exec-out screencap -p > evidencia/6-creado.png || true

echo "== 6. Instinct lo edita"
node ci/escribir.mjs "$CODIGO" editar "$NUEVO" | tee evidencia/escribir2.txt >/dev/null
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 22
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e4.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e4.db-wal || true
python3 ci/contar.py /tmp/e4.db "select count(*) from events where title = 'Instinct edito este'" titulo_nuevo | tee evidencia/editado.txt

adb shell am start -W -n "$launcher" || true
sleep 12
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Instinct edito" 90 || true
adb exec-out screencap -p > evidencia/cifrado-mes.png

adb logcat -d -b crash > evidencia/crash.txt || true
echo "Prueba de cifrado terminada"
