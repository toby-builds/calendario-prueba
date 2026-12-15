# calendario-android

App de calendario en Kotlin (basada en Fossify Calendar), con compilación automática en GitHub Actions.

Cada push a `main` compila el APK de depuración con JDK 17, el SDK de Android (compileSdk 36) y Gradle 9.9.3, y lo deja como artefacto descargable en la pestaña **Actions**.

- Compilar en local: `gradle assembleFossDebug` (o `./gradlew` si añades el wrapper).
- El APK sale en `app/build/outputs/apk/foss/debug/`.
- Descargar el último APK: pestaña **Actions** → última ejecución verde → sección **Artifacts** → `apk-debug`.
- El emulador de las pruebas se corre siempre acelerado, con KVM habilitado antes de lanzarlo.

## Versión final

**1.6.71** — versionCode 71 — 14 de diciembre de 2026

La vista Día abre en la hora del primer evento, con la misma fila de hora que la vista Semana, y el formulario del evento ya no fuerza el teclado al abrirse.
