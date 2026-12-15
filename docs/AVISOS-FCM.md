# Avisos del calendario por Firebase (paso 2 del plan aprobado)

El 15 de diciembre de 2026 Toby aprobó cambiar la tubería de avisos para que la app no necesite
la notificación permanente. Esto es lo que quedó hecho en el código y lo que falta para probarlo.

## Qué había antes

La app mantenía abierta una conexión (WebSocket) contra el worker del calendario dentro de un
**servicio en primer plano** (`LiveService`), con una notificación fija que no se podía quitar.
Esa conexión servía para dos cosas:

1. Recibir al instante los eventos que crea Instinct desde fuera.
2. Al recibirlos, guardarlos y **programar la alarma del recordatorio** con `scheduleNextEventReminder`.

El aviso que suena no lo pinta el servidor: lo pinta la app con su alarma de siempre, su canal y su
trino (`evento_trio.mp3`). El servicio solo hacía que el evento llegara a tiempo para que esa alarma
quedara programada.

## Qué hay ahora

- **`app/google-services.json`** en el módulo de la app, tal como lo descargó el proyecto
  "Calendario Toby" (`calendario-toby`, número 873968048743, plan Spark). Trae registradas dos apps:
  `com.calendario.propio.clon` y `com.calendario.propio.clon.debug`.
- **SDK y plugin**: `firebase-messaging` 24.1.2 y el plugin de Google Services 4.6.0, declarados en
  `gradle/libs.versions.toml`. El plugin se aplica **solo cuando se compila con `-PCLON`**, porque el
  archivo de configuración no tiene entrada para la app oficial (`com.calendario.propio`) y el plugin
  tumba la compilación cuando no encuentra su cliente. Cuando la app oficial esté registrada en
  Firebase, se quita la condición en `app/build.gradle.kts` y el plugin va para todas.
- **`push/AvisosFcm.kt`**: el servicio de mensajes de Firebase.
  - `onNewToken`: guarda el token del teléfono.
  - `onMessageReceived`: si el aviso trae los eventos dentro (`datos["eventos"]`), los aplica con
    `SyncRunner.applyPush`; si no, hace una sola bajada con `SyncScheduler.pullNow`. En los dos casos
    el recordatorio se programa igual que hoy, con la misma alarma y el mismo trino. No se pinta
    ninguna cortinilla propia.
  - `registrar()`: se llama al arrancar la app (`App.onCreate`), pide el token y se apunta al tema
    `calendario`. Si el teléfono no tiene los servicios de Google o la compilación no lleva Firebase,
    no hace nada y queda la red de seguridad.
- **Servicio en primer plano quitado**: se borró `services/LiveService.kt`, su entrada del manifiesto,
  el permiso `FOREGROUND_SERVICE_SPECIAL_USE` y las llamadas que lo arrancaban (al abrir la app y en
  el receptor del icono del día). La conexión viva (`LiveSync`) se queda **solo mientras la app está
  abierta**: se abre en `onResume` y se cierra en `onPause`. Así lo que se ve en pantalla sigue
  actualizándose al instante, sin notificación permanente.
- **Red de seguridad intacta**: la bajada de cada 15 minutos (`SyncWorker`) sigue igual.

## Qué falta del lado del servidor

`worker/fcm.js` firma el token de Google con la llave de servicio y manda el mensaje a FCM
(API v1). **La llave no está en el repositorio ni se pide por chat**: se lee del secreto del worker
`FCM_SERVICE_ACCOUNT` (el JSON completo de la cuenta de servicio de Google), que deja el otro agente
en la bóveda. Sin ese secreto, `enviarAviso` devuelve `sin_llave` y no manda nada; el resto del
worker funciona igual.

Rutas nuevas del worker:

- `POST /api/aviso` (con el mismo `Authorization: Bearer <API_TOKEN>`): manda un aviso suelto.
  Cuerpo: `{ "titulo": "...", "cuerpo": "...", "datos": { "clave": "valor" } }`. Sirve para probar
  que el aviso llega al teléfono.
- `POST /api/events` y `POST /api/events/delete` mandan además el aviso por Firebase, con los
  eventos (o las lápidas) dentro del mensaje. Si el contenido no cabe, el aviso llega incompleto y la
  app hace la bajada normal: nunca se queda con datos a medias.

El mensaje va **sin bloque `notification`**: es un aviso de datos con prioridad alta, para que
despierte la app y sea ella la que pinte el aviso con su alarma. Si se añadiera el bloque, Android
pintaría además una segunda notificación por su cuenta.

## Cómo se pone la llave del servidor

- Cuenta de servicio: `firebase-adminsdk-fbsvc@calendario-toby.iam.gserviceaccount.com`
  (proyecto `calendario-toby`, número 873968048743, API de FCM v1 habilitada).
- El JSON completo está en la bóveda de Toby como
  **"Firebase Cloud Messaging - cuenta de servicio (calendario-toby)"**. Ojo: son ~2.4 KB y la
  bóveda topa en 512 bytes el campo de contraseña, así que no se saca a un archivo con las
  herramientas normales.
- En el worker se guarda como secreto con el nombre **`FCM_SERVICE_ACCOUNT`** (el JSON entero,
  tal cual). Nunca va en el código ni en el repositorio.
- Después hay que volver a publicar el worker para que tome `worker/fcm.js` y la ruta nueva.

El tema es **`calendario`**, igual en la suscripción de la app y en el envío. Si cambia en un
lado y no en el otro, el aviso no llega.

## Cómo se prueba

1. Compilar el clon en Actions (`APK` → *Run workflow*, o un push a `main`) y bajar el `apk-debug`.
2. Instalarlo en el teléfono y abrir la app una vez.
   - La notificación "Calendario conectado" ya no debe aparecer.
   - En Ajustes del sistema, la app no debe tener ningún servicio en primer plano.
3. Con la app cerrada, crear un evento desde el servidor (o llamar a `POST /api/aviso`).
   - El evento tiene que aparecer al abrir la app.
   - Su recordatorio tiene que sonar con el trino de siempre a la hora que toca.
4. `ci/prueba.sh` (workflow *Emulador*) deja en `evidencia/firebase.txt` el servicio de avisos del
   paquete instalado y el rastro de Firebase en el registro, y marca `FALLO` si el servicio no está.

## Límites que conviene saber

- **Teléfono con los servicios de Google**: el Tecno Pova 4 los tiene. Si algún día se pasa a un
  teléfono sin ellos (Huawei nuevos), FCM no llega y hay que volver al canal propio.
- **App forzada a cerrar**: Android no entrega avisos a una app que el usuario detuvo a mano hasta
  que la vuelve a abrir. La bajada de 15 minutos tampoco corre en ese estado.
- **Ahorro de batería del fabricante**: si el teléfono duerme la app, el aviso puede tardar. Es la
  misma limitación que tenía el servicio, pero ahora no hay notificación fija que lo delate.
- **Plan Spark**: los avisos por FCM no tienen costo en el plan gratuito.
- **La app oficial no está registrada**: hasta que se registre en Firebase y se quite la condición
  del plugin, la oficial sigue sin avisos por Firebase (y sin el servicio en primer plano si se le
  quita, por eso ese cambio va junto con el registro).

## Cómo se vuelve atrás

El cambio va en un commit propio. `git revert` de ese commit devuelve el servicio en primer plano,
la notificación fija y la conexión permanente tal como estaban.
