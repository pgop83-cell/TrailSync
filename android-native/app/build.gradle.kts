plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Variable de entorno no vacía (los secretos que no existen llegan como cadena vacía)
fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotEmpty() }

// Versión de la app nativa: 0.<fase>.<n>. versionCode = fase * 1000 + n
val nativeVersionName = "0.6.2"
val nativeVersionCode = 6020

android {
    namespace = "com.trailsync.nativo"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.trailsync.nativo"
        minSdk = 26
        targetSdk = 36
        versionCode = nativeVersionCode
        versionName = nativeVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Solo móviles ARM: el APK pasa de ~60 MB a ~30 MB (sin x86, que solo usan los emuladores)
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            // -PextraAbis=x86_64 solo para el emulador de las capturas de pantalla
            providers.gradleProperty("extraAbis").orNull?.split(",")?.filter { it.isNotBlank() }?.let { abiFilters += it }
        }
    }

    // Misma clave que el APK de Capacitor (ver ANDROID.md): secretos si existen, si no la del repositorio
    signingConfigs {
        create("trailsync") {
            storeFile = file(env("TRAILSYNC_KEYSTORE") ?: "../../android/trailsync-sideload.keystore")
            storePassword = env("TRAILSYNC_KEYSTORE_PASSWORD") ?: "trailsync"
            keyAlias = env("TRAILSYNC_KEY_ALIAS") ?: "trailsync"
            keyPassword = env("TRAILSYNC_KEY_PASSWORD") ?: "trailsync"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("trailsync")
        }
        release {
            signingConfig = signingConfigs.getByName("trailsync")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.service)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre)
    implementation(libs.paho)
    implementation(libs.stream.webrtc)
    implementation(libs.zxing.core)
    implementation(libs.zxing.embedded)
    implementation(libs.car.app)
    implementation(libs.car.app.projected)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
