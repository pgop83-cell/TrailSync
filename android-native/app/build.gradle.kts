import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Variable de entorno no vacía (los secretos que no existen llegan como cadena vacía)
fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotEmpty() }

// Servidor de mapas del grupo: llega por secretos de GitHub Actions (nunca en el repositorio)
// y se guarda ofuscado en el APK para que no aparezca en texto plano.
val mapsMask = "TrailSync-mapas-2026".toByteArray()
fun obf(v: String): String = Base64.getEncoder().encodeToString(
    v.toByteArray().mapIndexed { i, b -> (b.toInt() xor mapsMask[i % mapsMask.size].toInt()).toByte() }.toByteArray()
)
fun q(v: String) = "\"" + v + "\""
val mapsUrlRaw = (env("TRAILSYNC_MAPS_URL") ?: "").replace(Regex("\\s"), "").trimEnd('/')
val mapsUrlOk = mapsUrlRaw.startsWith("https://") && '.' in mapsUrlRaw.removePrefix("https://").substringBefore('/')
if (mapsUrlRaw.isNotEmpty() && !mapsUrlOk) {
    logger.warn("TrailSync: TRAILSYNC_MAPS_URL no es válida (debe empezar por https:// y el servidor llevar un punto; tiene ${mapsUrlRaw.length} caracteres). Se compila sin servidor de mapas.")
}
val mapsUrl = if (mapsUrlOk) mapsUrlRaw else ""
val mapsKey = (env("TRAILSYNC_MAPS_KEY") ?: "").replace(Regex("\\s"), "")
if (mapsUrl.isEmpty() || mapsKey.isEmpty()) {
    logger.warn("TrailSync: servidor de mapas sin configurar (URL ${if (mapsUrl.isEmpty()) "vacía" else "ok"}, clave ${if (mapsKey.isEmpty()) "vacía" else "ok"}); la descarga queda oculta")
}

// Versión de la app nativa: 0.<fase>.<n>. versionCode = fase * 1000 + n
val nativeVersionName = "0.10.0"
val nativeVersionCode = 10000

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
        buildConfigField("String", "MAPS_URL", q(obf(if (mapsKey.isEmpty()) "" else mapsUrl)))
        buildConfigField("String", "MAPS_KEY", q(obf(mapsKey)))
        buildConfigField("String", "MAPS_FILES", q(env("TRAILSYNC_MAPS_FILES") ?: "ES=es,IC=ic,FR=fr,PT=pt,AD=ad,MA=ma"))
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
