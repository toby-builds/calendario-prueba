pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // copia parcheada de la libreria de Fossify (sin el aviso de "version falsa")
        mavenLocal()
        google()
        mavenCentral()
        maven { setUrl("https://www.jitpack.io") }
    }
}
include(":app")
