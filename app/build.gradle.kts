import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.konan.properties.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.detekt)
}

// Avisos de Google (Firebase Cloud Messaging).
// app/google-services.json solo tiene registradas las dos apps del clon
// (com.calendario.propio.clon y com.calendario.propio.clon.debug). En una compilacion
// sin -PCLON el plugin no encontraria su cliente y tumbaria el build, asi que se aplica
// solo cuando se compila el clon. Cuando la app oficial tenga su entrada en ese archivo,
// se quita esta condicion y el plugin va para todas.
if (project.hasProperty("CLON")) {
    apply(plugin = "com.google.gms.google-services")
}

val keystorePropertiesFile: File = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

fun hasSigningVars(): Boolean {
    val nombres = listOf("SIGNING_KEY_ALIAS", "SIGNING_KEY_PASSWORD", "SIGNING_STORE_FILE", "SIGNING_STORE_PASSWORD")
    if (nombres.any { providers.environmentVariable(it).orNull.isNullOrBlank() }) return false
    return file(providers.environmentVariable("SIGNING_STORE_FILE").get()).exists()
}

base {
    val versionCode = project.property("VERSION_CODE").toString().toInt()
    archivesName = "calendar-$versionCode"
}

android {
    compileSdk = project.libs.versions.app.build.compileSDKVersion.get().toInt()

    defaultConfig {
        // El clon de prueba va con su propio id para no pisar la app oficial en el telefono.
        val esClon = project.hasProperty("CLON")
        // Copia de prueba con paquete propio y llave propia: entra al lado de cualquier otra
        // copia, sin desinstalar nada, y las actualizaciones se instalan encima.
        val esPruebaCaptura = project.hasProperty("PRUEBA_CAPTURA")
        applicationId = when {
            esPruebaCaptura -> "com.calendario.propio.prueba2"
            esClon -> "com.calendario.propio.clon"
            else -> "com.calendario.propio"
        }
        manifestPlaceholders["appLabel"] = when {
            esPruebaCaptura -> "Calendario prueba 2"
            esClon -> "Toby Calendario"
            else -> "@string/app_nombre_marca"
        }
        // Solo las compilaciones de prueba lo ponen en true: el APK de verdad no habla http en claro.
        manifestPlaceholders["cleartext"] = (project.findProperty("CLEARTEXT") ?: "false").toString()
        minSdk = project.libs.versions.app.build.minimumSDK.get().toInt()
        targetSdk = project.libs.versions.app.build.targetSDK.get().toInt()
        versionCode = project.property("VERSION_CODE").toString().toInt()
        versionName = project.property("VERSION_NAME").toString()
        val syncUrl = System.getenv("SYNC_BASE_URL") ?: ""
        val syncToken = System.getenv("SYNC_TOKEN") ?: ""
        // El tema de Firebase es configurable para probar los avisos en un tema aparte,
        // sin mandarle un aviso de prueba al telefono de nadie.
        val syncTopic = System.getenv("SYNC_TOPIC") ?: "calendario"
        // Lector de capturas: direccion del Worker y su token, inyectados al compilar.
        val visionUrl = System.getenv("VISION_BASE_URL") ?: ""
        val visionToken = System.getenv("VISION_TOKEN") ?: ""
        buildConfigField("String", "SYNC_BASE_URL", "\"$syncUrl\"")
        buildConfigField("String", "SYNC_TOKEN", "\"$syncToken\"")
        buildConfigField("String", "SYNC_TOPIC", "\"$syncTopic\"")
        buildConfigField("String", "VISION_BASE_URL", "\"$visionUrl\"")
        buildConfigField("String", "VISION_TOKEN", "\"$visionToken\"")
        vectorDrawables.useSupportLibrary = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }

    signingConfigs {
        // Llave fija de la copia de prueba (va en el repositorio, no protege nada: es la app de
        // prueba, sin datos). Asi cada compilacion nueva entra encima de la anterior.
        val llavePrueba = rootProject.file("prueba-captura.jks")
        if (llavePrueba.exists()) {
            register("prueba") {
                storeFile = llavePrueba
                storePassword = "prueba123"
                keyAlias = "prueba"
                keyPassword = "prueba123"
            }
        }
        if (keystorePropertiesFile.exists()) {
            register("release") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        } else if (hasSigningVars()) {
            register("release") {
                keyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").get()
                storeFile = file(providers.environmentVariable("SIGNING_STORE_FILE").get())
                storePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").get()
            }
        } else {
            logger.warn("Warning: No signing config found. Build will be unsigned.")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all { it.maxHeapSize = "700m" }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            if (project.hasProperty("PRUEBA_CAPTURA") && signingConfigs.findByName("prueba") != null) {
                signingConfig = signingConfigs.getByName("prueba")
            } else if (keystorePropertiesFile.exists() || hasSigningVars()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists() || hasSigningVars()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    flavorDimensions.add("variants")
    productFlavors {
        register("foss")
        register("gplay")
    }

    sourceSets {
        getByName("main").java.directories.add("src/main/kotlin")
    }

    compileOptions {
        val currentJavaVersionFromLibs = JavaVersion.valueOf(libs.versions.app.build.javaVersion.get().toString())
        sourceCompatibility = currentJavaVersionFromLibs
        targetCompatibility = currentJavaVersionFromLibs
    }

    dependenciesInfo {
        includeInApk = false
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }

    tasks.withType<KotlinCompile> {
        compilerOptions.jvmTarget.set(
            JvmTarget.fromTarget(project.libs.versions.app.build.kotlinJVMTarget.get())
        )
    }

    namespace = project.property("APP_ID").toString()

    lint {
        checkReleaseBuilds = false
        abortOnError = true
        warningsAsErrors = false
        baseline = file("lint-baseline.xml")
        lintConfig = rootProject.file("lint.xml")
    }

    bundle {
        language {
            enableSplit = false
        }
    }
}

detekt {
    baseline = file("detekt-baseline.xml")
    config.setFrom("$rootDir/detekt.yml")
    buildUponDefaultConfig = true
    allRules = false
}

dependencies {
    implementation(libs.fossify.commons)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.print)
    implementation(libs.bundles.room)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    // Leer el texto de la captura en el propio telefono (sin internet, sin cuota).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation(libs.argon2kt)
    // Avisos de Google: el despertador que sustituye a la conexion permanente.
    implementation(libs.firebase.messaging)
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.work:work-testing:2.12.0")
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.ext.truth)
    ksp(libs.androidx.room.compiler)
    detektPlugins(libs.compose.detekt)
}
