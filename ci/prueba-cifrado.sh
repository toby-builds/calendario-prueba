#!/usr/bin/env bash
# Prueba del cifrado con contrasena y codigo de recuperacion, contra un servidor de mentira.
# 1) la app pide crear la contrasena y despues enseña el codigo de recuperacion
# 2) cifra sola, y el servidor queda sin un solo titulo en claro
# 3) se cierra la app y se abre con la contrasena
# 4) telefono limpio: se borran los datos, se entra con el CODIGO y se pone una contrasena nueva
# 5) Instinct crea, edita y borra un evento cifrado desde fuera
set -euo pipefail
PACKAGE="${PACKAGE:?falta PACKAGE: se lee del APK en el paso de precondiciones}"
CLAVE="${CLAVE:?falta CLAVE de prueba}"
CLAVE2="${CLAVE2:?falta CLAVE2 de prueba}"
FLUJO="${FLUJO:-todo}"
case "$FLUJO" in
  todo|ClaveDialog#crear|Crypto#cifradoAutomatico|ClaveDialog#desbloquear|Crypto#abrirConCodigo|SyncApi#escribir|Recordatorios#pantalla) : ;;
  *) echo "FALLO: flujo desconocido: $FLUJO"; exit 1 ;;
esac

# El APK y los guiones tienen que estar antes de tocar el emulador.
for f in ci/clave.py ci/pantalla.py ci/captura.py ci/mock.mjs ci/escribir.mjs; do
  if [ ! -s "$PWD/$f" ]; then echo "FALLO: falta o esta vacio $PWD/$f"; exit 1; fi
done
APK=$(find "$PWD/apk" -name '*.apk' 2>/dev/null | head -1)
if [ -z "$APK" ]; then echo "FALLO: no hay APK en $PWD/apk"; exit 1; fi
echo "paquete de la prueba: $PACKAGE"
echo "APK de la prueba: $APK"

# Un arreglo por vez: la corrida corta termina en el flujo que se esta probando.
terminar_si_toca() {
  if [ "$FLUJO" = "$1" ]; then
    echo "== fin de la corrida corta: $1 en verde"
    adb logcat -d -b crash > evidencia/crash.txt || true
    exit 0
  fi
}

mkdir -p evidencia

adb wait-for-device
adb install "$APK"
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

echo "== 1b. el codigo de recuperacion que enseña la app"
sleep 5
timeout 120 python3 ci/pantalla.py volcar > evidencia/codigo.xml || true
timeout 180 python3 ci/captura.py evidencia/2-codigo-recuperacion.png "codigo de recuperacion" || true
python3 - <<'PY' | tee evidencia/codigo.txt
import re, sys
xml = open('evidencia/codigo.xml', errors='replace').read()
m = re.search(r'text="([0-9A-Z]{5}(?:-[0-9A-Z]{5}){9,}(?:-[0-9A-Z]{1,5})?)"', xml)
if not m:
    print("FALLO: la app no mostro el codigo de recuperacion")
    sys.exit(1)
codigo = m.group(1)
open('evidencia/codigo-valor.txt', 'w').write(codigo)
print("codigo mostrado:", len(codigo.replace('-', '')), "caracteres")
print("OK: la app enseña el codigo de recuperacion")
PY
timeout 120 python3 ci/pantalla.py tocar "Entendido" || true
sleep 40
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
adb exec-out screencap -p > evidencia/3-ya-cifrado.png || true

if [ "$FLUJO" = "Recordatorios#pantalla" ]; then
  echo "== R. la pantalla de recordatorios dentro del calendario"
  timeout 90 python3 ci/pantalla.py tocar-id cab_menu || true
  sleep 3
  timeout 90 python3 ci/pantalla.py tocar "Recordatorios" || true
  sleep 6
  timeout 120 python3 ci/pantalla.py volcar > evidencia/recordatorios.xml || true
  timeout 120 python3 ci/captura.py evidencia/R-recordatorios.png "Recordatorios" || true
  if grep -q "no esta instalada" evidencia/recordatorios.xml; then
    echo "OK: la pantalla abre y dice que la app Recordatorios no esta en este emulador"
  elif grep -q "recordatorios pendientes" evidencia/recordatorios.xml; then
    echo "OK: la pantalla abre y lista recordatorios"
  else
    echo "FALLO: la pantalla de recordatorios no mostro ni la lista ni el aviso"
    exit 1
  fi
  adb logcat -d -b crash > evidencia/crash.txt || true
  exit 0
fi

terminar_si_toca "ClaveDialog#crear"

echo "== 2. que la app haya cifrado sola y con que KDF"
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
print("OK: la app cifro sola al abrir")
k = re.search(r"calendario creado con (\S+) en (\d+) ms", texto)
if k:
    print(f"kdf={k.group(1)} tiempo_creacion_ms={k.group(2)}")
a = re.search(r"calendario abierto con la contrasena, derivacion en (\d+) ms", texto)
if a:
    print(f"tiempo_desbloqueo_ms={a.group(1)}")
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
if len(vivas) < 20 or claras:
    print("FALLO: el servidor tiene eventos en claro o faltan eventos")
    sys.exit(1)
print("OK: el servidor solo tiene cajas cerradas")
PY

terminar_si_toca "Crypto#cifradoAutomatico"

echo "== 4. cerrar la app y abrirla con la contrasena"
adb shell am force-stop "$PACKAGE"
sleep 3
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 180 python3 ci/captura.py evidencia/4-pide-contrasena.png "Calendario cerrado" || true
timeout 180 python3 ci/clave.py abrir "$CLAVE"
sleep 20
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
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
assert n >= 20 and t >= 20, "no lee los eventos tras abrir con la contrasena"
print("OK: abierta con la contrasena y leyendo descifrado")
PY

echo "== 4b. salir con Inicio y volver NO debe pedir contrasena"
adb shell input keyevent 3
sleep 4
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 8
timeout 90 python3 ci/pantalla.py volcar > evidencia/vuelta-segundo-plano.xml || true
if grep -q "Calendario cerrado" evidencia/vuelta-segundo-plano.xml; then
  echo "FALLO: pidio la contrasena al volver del segundo plano"
  exit 1
fi
echo "OK: volver del segundo plano no pide contrasena"

echo "== 4c. cerrar de verdad SI debe pedirla"
for intento in 1 2 3; do
  adb shell input keyevent 4
  sleep 2
  en_primer_plano=$(adb shell dumpsys activity activities | grep -c 'mResumedActivity.*calendario' || true)
  if [ "$en_primer_plano" = "0" ]; then break; fi
done
sleep 3
adb shell am start -W -n "$launcher" >/dev/null 2>&1 || true
sleep 10
timeout 90 python3 ci/pantalla.py volcar > evidencia/tras-cerrar.xml || true
if ! grep -q "Calendario cerrado" evidencia/tras-cerrar.xml; then
  echo "FALLO: tras cerrar de verdad no pidio la contrasena"
  exit 1
fi
echo "OK: cerrar de verdad pide contrasena"
timeout 180 python3 ci/clave.py abrir "$CLAVE" || true
sleep 10

terminar_si_toca "ClaveDialog#desbloquear"

echo "== 5. telefono limpio: se borran los datos, se entra con el CODIGO y se pone contrasena nueva"
adb shell pm clear "$PACKAGE" >/dev/null
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell am start -W -n "$launcher" 2>&1 | tee evidencia/arranque2.txt || true
sleep 15
timeout 180 python3 ci/captura.py evidencia/5-pide-contrasena-otra-vez.png "Calendario cerrado" || true
timeout 120 python3 ci/pantalla.py tocar "No recuerdo la contrasena"
CODIGO=$(cat evidencia/codigo-valor.txt)
timeout 180 python3 ci/clave.py codigo "$CODIGO"
timeout 180 python3 ci/clave.py guardar "$CLAVE2"
sleep 40
timeout 240 python3 ci/pantalla.py cerrar-avisos || true
# La app abre en el mes, donde los titulos no se dibujan. Se abre el dia de hoy con el enlace
# que la propia app declara para eso (content://com.android.calendar/time/<milisegundos>), sin
# coordenadas y sin depender de menus.
vista_del_dia() {
  AHORA=$(adb shell date +%s%3N | tr -d '\r')
  adb shell am start -a android.intent.action.VIEW -d "content://com.android.calendar/time/$AHORA" \
    -n "$launcher" >/dev/null 2>&1 || true
  sleep 8
}
vista_del_dia
timeout 240 python3 ci/captura.py evidencia/6-restaurado.png "Prueba 01" || true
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
assert n >= 20 and t >= 20, "no restauro con el codigo y la contrasena nueva"
print("OK: restaurado en telefono limpio entrando con el codigo")
PY
adb logcat -d -s CalendarioCifrado:V > evidencia/log-recuperacion.txt || true
python3 - <<'PY' | tee evidencia/recuperacion.txt
import re, sys
texto = open('evidencia/log-recuperacion.txt', errors='replace').read()
if 'calendario abierto con el codigo de recuperacion' not in texto:
    print("FALLO: no se registro la entrada con el codigo")
    sys.exit(1)
print("OK: entro con el codigo de recuperacion")
m = re.search(r"calendario abierto con el codigo de recuperacion en (\d+) ms", texto)
if m:
    print("tiempo_codigo_ms=" + m.group(1))
PY

terminar_si_toca "Crypto#abrirConCodigo"

echo "== 6. Instinct crea un evento cifrado desde fuera"
SAL=$(adb shell run-as "$PACKAGE" cat shared_prefs/cifrado_calendario.xml | grep -o '<string name="sal_contrasena">[^<]*' | sed 's/.*>//')
SOBRE=$(adb shell run-as "$PACKAGE" cat shared_prefs/cifrado_calendario.xml | grep -o '<string name="sobre_contrasena">[^<]*' | sed 's/.*>//')
export SAL SOBRE
echo "sal leida del telefono: ${#SAL} caracteres en base64" | tee evidencia/sal.txt
echo "sobre leido del telefono: ${#SOBRE} caracteres en base64" | tee -a evidencia/sal.txt
if [ ${#SAL} -lt 16 ] || [ ${#SOBRE} -lt 40 ]; then echo "FALLO: el telefono no tiene sal o sobre"; exit 1; fi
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
vista_del_dia
timeout 240 python3 ci/captura.py evidencia/7-creado.png "Instinct creo" || true

echo "== 7. Instinct lo edita"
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

echo "== 8. Instinct lo borra desde fuera"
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

adb logcat -d -b crash > evidencia/crash.txt || true
echo "Prueba con contrasena y codigo terminada"
