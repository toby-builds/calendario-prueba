#!/usr/bin/env bash
# El perro guardian con la app cerrada: los eventos ya estan cifrados, se manda un aviso real
# de Firebase y la app tiene que aplicar el cambio sin que nadie la abra.
set -euo pipefail
PACKAGE=com.calendario.propio.clon.debug
CODIGO="${CODIGO:?falta CODIGO de prueba}"
mkdir -p evidencia

adb wait-for-device
adb install apk/*.apk
adb shell setprop persist.sys.timezone America/Caracas || true
adb shell settings put system time_12_24 12 || true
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

echo "== 1. arranque, codigo y sincronizacion"
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque.txt || true
sleep 10
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 180 python3 ci/codigo.py "$CODIGO"
sleep 30
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Prueba 01" 90 || true
adb exec-out screencap -p > evidencia/1-cifrado-en-pantalla.png || true

echo "== 2. que la app tenga su llave de Firebase"
adb logcat -d -s AvisosFcm:V > evidencia/log-token.txt || true
adb shell am force-stop "$PACKAGE"
sleep 2

echo "== 3. app cerrada: llega un evento cifrado y su aviso real"
adb shell dumpsys activity activities | grep -c "$PACKAGE" > evidencia/app-cerrada.txt || true
NUEVO=$(node ci/avisar.mjs "$CODIGO" | tee evidencia/avisar.txt | tail -1)
echo "evento del aviso: $NUEVO"
adb logcat -c
sleep 45

echo "== 4. se aplico sin abrir la app"
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/a1.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/a1.db-wal || true
python3 ci/contar.py /tmp/a1.db "select count(*) from events where title like 'Aviso del perro%'" aviso_aplicado | tee evidencia/aplicado.txt
adb logcat -d -s CalendarioSync:V AvisosFcm:V > evidencia/log-aviso.txt || true

echo "== 5. la captura: abrir la app y verlo"
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 12
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
timeout 240 python3 ci/pantalla.py esperar "Aviso del perro" 90 || true
adb exec-out screencap -p > evidencia/2-aviso-en-pantalla.png || true
echo "Perro guardian: terminado"
