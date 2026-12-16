#!/usr/bin/env bash
# Prueba del cifrado de punta a punta, contra un servidor de mentira con 20 eventos inventados.
# 1) la app pide el codigo, se lo damos y baja todo, pero NO cifra nada sola
# 2) aparece el ofrecimiento de cifrar con la cuenta exacta; se toca "Cifrar ahora"
# 3) el servidor queda sin un solo titulo en claro y la app sigue leyendo todo
# 4) se borran los datos de la app (telefono nuevo), se vuelve a poner el codigo y restaura
# 5) Instinct crea, edita y borra un evento cifrado desde fuera y la app lo refleja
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

al_salir() {
  adb exec-out screencap -p > evidencia/ultima-pantalla.png 2>/dev/null || true
  adb logcat -d -s CalendarioSync:V AvisosFcm:V AndroidRuntime:E > evidencia/log-final.txt 2>/dev/null || true
}
trap al_salir EXIT

echo "== 1. primera apertura: pide el codigo y baja los 20, sin cifrar nada"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque1.txt || true
sleep 12
adb exec-out screencap -p > evidencia/1-pide-codigo.png || true
timeout 180 python3 ci/codigo.py "$CODIGO"
sleep 35
timeout 240 python3 ci/pantalla.py cerrar-avisos || true

echo "== 2. que NO se haya cifrado solo"
curl -s http://127.0.0.1:8787/_debug/rows > evidencia/mock-sin-cifrar.json
python3 - <<'PY' | tee evidencia/sin-cifrar.txt
import json, sys
filas = json.load(open('evidencia/mock-sin-cifrar.json'))
vivas = [f for f in filas if not f['deleted']]
cifradas = [f for f in vivas if f.get('enc')]
print(f"vivas={len(vivas)} cifradas={len(cifradas)}")
if len(vivas) < 20:
    print("FALLO: no bajaron los eventos")
    sys.exit(1)
if cifradas:
    print("FALLO: la app cifro sola, y no debe")
    sys.exit(1)
print("OK: la app no cifro nada por su cuenta")
PY

echo "== 3. el ofrecimiento de cifrar y el boton"
timeout 240 python3 ci/pantalla.py esperar "Cifrar ahora" 120 || true
adb exec-out screencap -p > evidencia/3-ofrece-cifrar.png || true
timeout 120 python3 ci/pantalla.py tocar "Cifrar ahora"
timeout 240 python3 ci/pantalla.py esperar "Cifrado terminado" 180 || true
adb exec-out screencap -p > evidencia/4-cifrado-hecho.png || true
timeout 120 python3 ci/pantalla.py volcar > evidencia/resumen-cifrado.xml || true

echo "== 4. el servidor no puede tener nada en claro"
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

echo "== 5. la app sigue leyendo los 20 con titulo"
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

echo "== 6. telefono nuevo: se borran los datos y se restaura con el codigo"
adb shell pm clear "$PACKAGE" >/dev/null
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque2.txt || true
sleep 12
adb exec-out screencap -p > evidencia/5-pide-codigo-otra-vez.png || true
timeout 180 python3 ci/codigo.py "$CODIGO"
sleep 35
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Prueba 01" 90 || true
adb exec-out screencap -p > evidencia/6-restaurado.png || true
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

echo "== 7. Instinct crea un evento cifrado desde fuera"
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
adb exec-out screencap -p > evidencia/7-creado.png || true

echo "== 8. Instinct lo edita"
node ci/escribir.mjs "$CODIGO" editar "$NUEVO" | tee evidencia/escribir2.txt >/dev/null
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 22
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e4.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e4.db-wal || true
python3 ci/contar.py /tmp/e4.db "select count(*) from events where title = 'Instinct edito este'" titulo_nuevo | tee evidencia/editado.txt

echo "== 9. Instinct lo borra"
node ci/escribir.mjs "$CODIGO" borrar "$NUEVO" | tee evidencia/escribir3.txt >/dev/null
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 22
adb shell am force-stop "$PACKAGE"
sleep 2
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e5.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e5.db-wal || true
python3 ci/contar.py /tmp/e5.db "select count(*) from events where title like 'Instinct %'" quedan_borrados 0 | tee evidencia/borrado.txt

adb shell am start -W -n "$launcher" || true
sleep 12
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
adb exec-out screencap -p > evidencia/8-final.png

adb logcat -d -b crash > evidencia/crash.txt || true
echo "Prueba de cifrado terminada"
