package com.trailsync.nativo

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cifrado del grupo, idéntico al de la PWA (v18) para que web y app nativa compartan grupo:
 * - topic: trailsync/e2e/v18/<16 primeros bytes de SHA-256("trailsync-topic-v18|" + código) en hex>
 * - clave: PBKDF2-SHA256(código, "trailsync-v18-salt|" + código, 600.000 iteraciones) -> AES-256-GCM
 * - mensaje: {"iv":[12 bytes],"data":[cifrado + etiqueta GCM]} con el JSON del mensaje dentro
 */
class GroupCrypto(val code: String) {

    val topicBase: String = "trailsync/e2e/v18/" + topicId(code)

    /** Derivar la clave cuesta 1-3 s en el móvil: se hace una vez por código, fuera del hilo principal. */
    val key: SecretKeySpec by lazy { deriveKey(code) }

    fun encrypt(json: JSONObject, iv: ByteArray = ByteArray(12).also { rnd.nextBytes(it) }): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val out = c.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        return JSONObject().put("iv", toJsonArray(iv)).put("data", toJsonArray(out)).toString()
    }

    fun decrypt(raw: String): JSONObject {
        val o = JSONObject(raw)
        val iv = fromJsonArray(o.getJSONArray("iv"))
        val data = fromJsonArray(o.getJSONArray("data"))
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return JSONObject(String(c.doFinal(data), Charsets.UTF_8))
    }

    companion object {
        private val rnd = SecureRandom()
        const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val CODE_RE = Regex("^[A-Z0-9]{8,64}$")

        fun isValidCode(code: String) = CODE_RE.matches(code)

        fun newCode(len: Int = 12): String {
            val b = ByteArray(len).also { rnd.nextBytes(it) }
            return b.joinToString("") { CODE_ALPHABET[(it.toInt() and 0xFF) % CODE_ALPHABET.length].toString() }
        }

        fun topicId(code: String): String {
            val d = MessageDigest.getInstance("SHA-256").digest("trailsync-topic-v18|$code".toByteArray(Charsets.UTF_8))
            return d.copyOf(16).joinToString("") { String.format("%02x", it.toInt() and 0xFF) }
        }

        fun deriveKey(code: String): SecretKeySpec {
            val spec = PBEKeySpec(code.toCharArray(), "trailsync-v18-salt|$code".toByteArray(Charsets.UTF_8), 600_000, 256)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        }

        private fun toJsonArray(b: ByteArray) = JSONArray().also { a -> b.forEach { a.put(it.toInt() and 0xFF) } }
        private fun fromJsonArray(a: JSONArray) = ByteArray(a.length()) { a.getInt(it).toByte() }
    }
}
