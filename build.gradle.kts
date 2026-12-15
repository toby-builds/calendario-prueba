plugins {
    alias(libs.plugins.android).apply(false)
    alias(libs.plugins.ksp).apply(false)
    alias(libs.plugins.detekt).apply(false)
    // Avisos de Google. Se aplica en el modulo de la app y solo en las apps registradas
    // en app/google-services.json (ver app/build.gradle.kts).
    alias(libs.plugins.googleServices).apply(false)
}

tasks.register<Delete>("clean") {
    delete {
        rootProject.buildDir
    }
}
