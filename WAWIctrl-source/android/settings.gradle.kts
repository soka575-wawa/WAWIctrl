pluginManagement {
    repositories {
        google()
        // Prefer the Google Cloud Storage mirror to avoid Maven Central 429 responses.
        maven {
            name = "Google Maven Central mirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Keep canonical Maven Central as a fallback if the mirror is unavailable.
        maven {
            name = "Google Maven Central mirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}

rootProject.name = "WAWIctrl for Android"
include(":app")
include(":motion-probe")
