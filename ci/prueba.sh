set -euo pipefail
PACKAGE=com.calendario.propio.clon.debug
LAUNCHER="$PACKAGE/org.fossify.calendar.activities.MainActivity"
mkdir -p evidencia
adb wait-for-device
adb root >/dev/null 2>&1 || true
adb remount >/dev/null 2>&1 || true
# El emulador se pone al tamano del telefono de Toby: 360 x 816 dp a 320 dpi,
# o sea 720 x 1632 px. El perfil del emulador es 411 x 914 dp y sale mas holgado:
# la foto ensenaria un hueco que su telefono no tiene.
adb shell wm size 720x1632 || true
adb shell wm density 320 || true
{ adb shell wm size; adb shell wm density; } | tee evidencia/pantalla-inicio.txt
if ! grep -q "720x1632" evidencia/pantalla-inicio.txt; then
  echo "FALLO: el emulador no quedo en 720x1632 px; no se captura nada" | tee -a evidencia/pantalla-inicio.txt
  exit 1
fi
echo "android=$(adb shell getprop ro.build.version.release) sdk=$(adb shell getprop ro.build.version.sdk)" | tee evidencia/sistema.txt
echo "kvm=$(test -c /dev/kvm && echo si || echo no)" | tee -a evidencia/sistema.txt
# Sin red: la app no puede traer ni subir nada del calendario de verdad.
adb shell svc wifi disable || true
adb shell svc data disable || true
adb shell settings put global airplane_mode_on 1 || true
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true || true
adb install -r apk/*.apk | tee evidencia/instalacion.txt
adb shell setprop persist.sys.timezone America/Caracas || true
adb shell settings put system time_12_24 12 || true
adb shell cmd locale set-app-locales "$PACKAGE" --locales es-ES || true
for permiso in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR \
              android.permission.POST_NOTIFICATIONS android.permission.READ_CONTACTS; do
  adb shell pm grant "$PACKAGE" "$permiso" || true
done
adb shell cmd appops set "$PACKAGE" RUN_IN_BACKGROUND allow || true
adb shell cmd appops set "$PACKAGE" RUN_ANY_IN_BACKGROUND allow || true
adb shell dumpsys deviceidle whitelist +"$PACKAGE" || true
# Sin animaciones y sin teclado blando: la pantalla se queda quieta y nada tapa.
for escala in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global $escala 0 || true
done
adb shell settings put secure show_ime_with_hard_keyboard 0 || true

# Primera apertura: la app crea la base y los calendarios por defecto.
adb shell am start -W -n "$LAUNCHER" 2>&1 | tee evidencia/arranque.txt || true
sleep 12
adb shell am force-stop "$PACKAGE"
sleep 2
# La base recien creada vive en el -wal: se bajan los tres y se juntan al abrirla.
adb exec-out run-as "$PACKAGE" cat databases/events.db > /tmp/events.db || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-wal > /tmp/events.db-wal || true
adb exec-out run-as "$PACKAGE" cat databases/events.db-shm > /tmp/events.db-shm || true
SEMBRAR_CUALES=1,3 python3 ci/sembrar.py /tmp/events.db | tail -3 | tee evidencia/siembra.txt || true
adb push /tmp/events.db /data/local/tmp/events.db >/dev/null
adb shell run-as "$PACKAGE" rm -f databases/events.db-wal databases/events.db-shm
adb shell run-as "$PACKAGE" cp /data/local/tmp/events.db databases/events.db

# Una pantalla: se abre la app, ci/vista.py la deja en la vista pedida y lo demuestra
# con el volcado, y solo entonces se captura. Si no lo consigue, queda FALLO-... y se
# apunta en fallos.txt; el resto de las vistas se capturan igual.
# Ademas, dos pantallas distintas no pueden salir identicas: si el sha256 de la captura
# ya existe en otra, se marca FALLO-duplicado (en el run 78 el Mes salio igual que el
# cajon y se colo con nombre bueno).
capturar() {  # $1 = mes|semana|dia|cajon, $2 = claro|oscuro
  local modo="$1" tema="$2" nombre hash previo otro
  nombre="$(echo "$modo" | tr 'a-z' 'A-Z')-$tema.png"
  adb shell am start -W -n "$LAUNCHER" >/dev/null 2>&1 || true
  sleep 6
  if ! python3 ci/vista.py "$modo" evidencia "$tema"; then
    echo "SIN CONFIRMAR: $modo $tema" | tee -a evidencia/fallos.txt
    adb exec-out screencap -p > "evidencia/FALLO-$modo-$tema.png"
    return 0
  fi
  adb exec-out screencap -p > "evidencia/$nombre"
  hash="$(sha256sum "evidencia/$nombre" | cut -d' ' -f1)"
  otro=""
  for previo in evidencia/*.png; do
    [ -e "$previo" ] || continue
    [ "$previo" = "evidencia/$nombre" ] && continue
    if [ "$(sha256sum "$previo" | cut -d' ' -f1)" = "$hash" ]; then
      otro="$previo"
      break
    fi
  done
  if [ -n "$otro" ]; then
    mv "evidencia/$nombre" "evidencia/FALLO-duplicado-$modo-$tema.png"
    echo "DUPLICADA: $modo $tema es identica a $(basename "$otro")" | tee -a evidencia/fallos.txt
  else
    echo "capturada $nombre $hash" | tee -a evidencia/capturas.txt
  fi
}

for tema in claro oscuro; do
  if [ "$tema" = claro ]; then
    adb shell cmd uimode night no || true
  else
    adb shell cmd uimode night yes || true
  fi
  adb shell am force-stop "$PACKAGE"
  sleep 2
  capturar cajon     "$tema"
  # El mismo cajon desplazado al final: es la foto en la que Ajustes, Buscar y
  # Compartir se ven ENTEROS por encima de la barra del sistema.
  capturar cajon_final "$tema"
  capturar mes       "$tema"
  capturar semana    "$tema"
  capturar dia       "$tema"
  # El formulario de evento nuevo: comprueba que abre con el teclado OCULTO y con
  # la barra del chulo y el menu a la vista (ci/vista.py mira el estado del teclado
  # en el sistema y las cajas de la barra flotante).
  capturar formulario "$tema"
done

# Medidas reales de la pantalla, para comparar con el calco sin adivinar.
adb shell wm size | tee evidencia/pantalla.txt
adb shell wm density | tee -a evidencia/pantalla.txt
adb logcat -d -b crash > evidencia/crash.txt || true
echo 'Capturas de cajon, Mes, Semana y Dia listas'

# El hueco de arriba del formulario: se toca el TITULO donde esta y tiene que quedar enfocado.
# Si la barra flotante vuelve a taparlo, esto falla y no se publica.
if python3 ci/titulo_formulario.py; then
  echo "toque del titulo: OK" | tee -a evidencia/formulario.txt
else
  echo "FALLO: el titulo del formulario no se deja tocar" | tee -a evidencia/formulario.txt evidencia/fallos.txt
fi

# El aplazo: tiene que quedar en la cortina cuanto se aplazo y a que hora vuelve a sonar.
if python3 ci/aplazo.py; then
  echo "aplazo: OK" | tee -a evidencia/aplazo.txt
else
  echo "FALLO: el aplazo no muestra el tiempo ni la hora" | tee -a evidencia/aplazo.txt evidencia/fallos.txt
fi

# Un solo icono del calendario: se enciende un dia viejo y la app tiene que apagarlo.
if python3 ci/icono_dia.py; then
  echo "icono del dia: OK" | tee -a evidencia/icono.txt
else
  echo "FALLO: quedo mas de un icono del calendario" | tee -a evidencia/icono.txt evidencia/fallos.txt
fi

# Avisos de Google: el paquete instalado tiene que llevar el servicio de Firebase y la app
# tiene que haber pedido su token al arrancar. Sin eso el aviso no llega al telefono.
{
  echo "=== servicio de avisos en el paquete instalado ==="
  adb shell dumpsys package "$PACKAGE" | grep -i "AvisosFcm" | head -5
  echo "=== Firebase en el registro del arranque ==="
  adb logcat -d | grep -iE "firebase|FirebaseMessaging|FCM" | tail -25
} | tee evidencia/firebase.txt
if ! grep -qi "AvisosFcm" evidencia/firebase.txt; then
  echo "FALLO: el paquete instalado no lleva el servicio de avisos de Firebase" | tee -a evidencia/fallos.txt
fi
if ! grep -qiE "Firebase|token" evidencia/firebase.txt; then
  echo "SIN CONFIRMAR: la app no dejo rastro de Firebase en el registro" | tee -a evidencia/fallos.txt
fi
