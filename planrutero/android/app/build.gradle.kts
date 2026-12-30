plugins { id("com.android.application") }

fun env(n: String): String? = System.getenv(n)?.takeIf { it.isNotEmpty() }

android {
    namespace = "com.planrutero.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.planrutero.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 100
        versionName = "0.1.0"
    }
    // La clave de firma no está en el repositorio, que es público. Ver LEEME.md
    signingConfigs {
        env("PLANRUTERO_KEYSTORE")?.let { k ->
            create("planrutero") {
                storeFile = file(k); storePassword = env("PLANRUTERO_KEYSTORE_PASSWORD"); keyAlias = "planrutero"; keyPassword = env("PLANRUTERO_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.findByName("planrutero") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets["main"].java.srcDir("../../motor")
    androidResources { noCompress += listOf("bin", "webp", "woff2") }
    lint { checkReleaseBuilds = false }
}

dependencies { implementation(files("../../motor/brouter.jar")) }

// www y perfiles se montan fuera (montar.sh); sin ellos la APK saldría vacía
tasks.register("comprobarWeb") { doLast { check(file("src/main/assets/www/app.js").exists() && file("src/main/assets/perfiles/mixta.brf").exists()) { "Falta la web: ejecuta antes montar.sh" } } }
tasks.named("preBuild") { dependsOn("comprobarWeb") }
