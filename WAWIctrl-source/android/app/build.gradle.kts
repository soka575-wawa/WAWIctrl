plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.wiwi.wawictrl.android"
    compileSdk = 35

    val releaseStoreFile = providers.gradleProperty("WAWICTRL_STORE_FILE").orNull
    val releaseStorePassword = providers.gradleProperty("WAWICTRL_STORE_PASSWORD").orNull
    val releaseKeyAlias = providers.gradleProperty("WAWICTRL_KEY_ALIAS").orNull
    val releaseKeyPassword = providers.gradleProperty("WAWICTRL_KEY_PASSWORD").orNull
    val releaseSigningConfigured = listOf(
        releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword
    ).all { !it.isNullOrBlank() }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword!!
                keyAlias = releaseKeyAlias!!
                keyPassword = releaseKeyPassword!!
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".motion"
            versionNameSuffix = "-motion"
        }
        getByName("release") {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    defaultConfig {
        applicationId = "com.wiwi.wawictrl.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 22
        versionName = "2.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
