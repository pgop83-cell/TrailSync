import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

plugins { id("com.android.application") }

fun env(n: String): String? = System.getenv(n)?.takeIf { it.isNotEmpty() }

// Servidor del grupo (PLANRUTERO_SERVIDOR y PLANRUTERO_CLAVE), cifrado con la huella de la firma. Lo abre Grupo.java
fun grupo(): String {
    val u = env("PLANRUTERO_SERVIDOR") ?: return ""; val c = env("PLANRUTERO_CLAVE") ?: error("Falta PLANRUTERO_CLAVE"); val pw = env("PLANRUTERO_KEYSTORE_PASSWORD")!!.toCharArray()
    val cert = KeyStore.getInstance(file(env("PLANRUTERO_KEYSTORE")!!), pw).getCertificate("planrutero").encoded
    val k = MessageDigest.getInstance("SHA-256").run { update("PlanRutero grupo".toByteArray()); digest(cert) }; val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
    return Base64.getEncoder().encodeToString(iv + Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv)); doFinal("$u\n$c".toByteArray()) })
}

android {
    namespace = "com.planrutero.app"
    compileSdk = 36
    defaultConfig {
        buildConfigField("String", "GRUPO", "\"\"")
        applicationId = "com.planrutero.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1100
        versionName = "0.11.0"
    }
    // La clave de firma no está en el repositorio, que es público. Ver LEEME.md
    signingConfigs {
        env("PLANRUTERO_KEYSTORE")?.let { k ->
            create("planrutero") {
                storeFile = file(k); storePassword = env("PLANRUTERO_KEYSTORE_PASSWORD"); keyAlias = "planrutero"; keyPassword = env("PLANRUTERO_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes { release { isMinifyEnabled = false; buildConfigField("String", "GRUPO", "\"${grupo()}\""); signingConfig = signingConfigs.findByName("planrutero") } }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets["main"].java.srcDir("../../motor")
    androidResources { noCompress += listOf("bin", "webp", "woff2") }
    lint { checkReleaseBuilds = false }
}

dependencies { implementation(files("../../motor/brouter.jar")) }

// www y perfiles se montan fuera (montar.sh); sin ellos la APK saldría vacía
tasks.register("comprobarWeb") { doLast { check(file("src/main/assets/www/app.js").exists() && file("src/main/assets/perfiles/mixta.brf").exists()) { "Falta la web: ejecuta antes montar.sh" } } }
tasks.named("preBuild") { dependsOn("comprobarWeb") }
