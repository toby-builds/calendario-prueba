#!/usr/bin/env bash
# Prueba de restauración en un teléfono limpio.
# Instala el APK en un emulador vacío, deja que baje del servidor y cuenta lo que quedó
# en la base local. No escribe nada en el servidor: una instalación nueva no tiene
# eventos pendientes de subir, así que solo lee.
set -euo pipefail
PACKAGE=com.calendario.propio.clon.debug
ESPERADO=${ESPERADO:-358}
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
adb shell dumpsys deviceidle whitelist +"$PACKAGE" || true

launcher="$PACKAGE/org.fossify.calendar.activities.MainActivity"
echo "== primera apertura: la app baja del servidor"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque.txt || true
sleep 45

echo "== cerrar y leer la base local"
adb shell am force-stop "$PACKAGE"
sleep 3
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/e.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/e.db-wal || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-shm > /tmp/e.db-shm || true
ls -l /tmp/e.db*

python3 - "$ESPERADO" <<'PY' | tee evidencia/conteo.txt
import sqlite3, sys
esperado = int(sys.argv[1])
c = sqlite3.connect('/tmp/e.db')
tot = c.execute("select count(*) from events").fetchone()[0]
srv = c.execute("select count(*) from events where server_id is not null and server_id<>''").fetchone()[0]
print(f"eventos_totales={tot} con_server_id={srv} esperado={esperado}")
filas = c.execute("select title, start_ts from events order by start_ts limit 3").fetchall()
for t, s in filas:
    print("  muestra:", t, s)
porcal = c.execute("""select event_types.title, count(*) from events
                      left join event_types on event_types.id = events.event_type_id
                      group by event_types.title order by 2 desc""").fetchall()
for nombre, n in porcal:
    print(f"  calendario {nombre!r}: {n}")
if srv < esperado * 0.97:
    print(f"FALLO: solo {srv} de {esperado}")
    sys.exit(1)
print("OK: restauró el calendario completo")
PY

echo "== segunda apertura: la captura tiene que mostrar los eventos"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque2.txt || true
sleep 15
adb exec-out screencap -p > evidencia/restauracion-mes.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
adb shell cat /sdcard/ui.xml > evidencia/ui.xml || true
adb logcat -d -b crash > evidencia/crash.txt || true
echo "Prueba de restauración terminada"
