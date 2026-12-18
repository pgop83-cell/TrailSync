package com.trailsync.nativo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vectores generados con WebCrypto (el mismo código que la PWA) para garantizar la compatibilidad. */
class GroupCryptoTest {
    private val code = "ABCDEFGH2345"
    private val webPayload = """{"iv":[1,2,3,4,5,6,7,8,9,10,11,12],"data":[209,80,223,127,166,187,223,95,48,218,20,251,216,56,95,97,73,44,233,205,15,228,131,41,51,239,97,108,242,140,87,219,227,57,27,248,219,252,160,223,45,240,186,72,231,229,247,1,92,27,239,200,22,107,88,120,200,54,243,183,239,51,168,166,243,195,195,215,121,55,210,160,193,164,38,79,121,8,6,188,133,64,51,128,252,228,195,105,182,155,227,111,137,19,243,189,68,231,241,129,4,85,248,164,238,50,62,84,64,170,215,50]}"""

    @Test
    fun topicMatchesWeb() {
        assertEquals("trailsync/e2e/v18/4eacc49893dd63924ce0d645ad1543f5", GroupCrypto(code).topicBase)
    }

    @Test
    fun keyMatchesWeb() {
        val hex = GroupCrypto(code).key.encoded.joinToString("") { String.format("%02x", it.toInt() and 0xFF) }
        assertEquals("7e301befa8947f75934e93fed7533f1b65f1bf674e59a0b926dbcff0ccca4926", hex)
    }

    @Test
    fun decryptsWebMessageAndRoundTrips() {
        val g = GroupCrypto(code)
        val m = g.decrypt(webPayload)
        assertEquals("Pablo ñ", m.getString("nick"))
        assertEquals("POS", m.getString("kind"))
        assertEquals(40.1, m.getDouble("lat"), 0.0)
        // Con el mismo IV, el cifrado nativo produce exactamente lo mismo que la web
        val again = g.encrypt(JSONObject(m.toString()), byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12))
        assertEquals(m.toString(), g.decrypt(again).toString())
    }

    @Test
    fun newCodesAreValid() {
        repeat(20) {
            val c = GroupCrypto.newCode()
            assertEquals(12, c.length)
            assertTrue(GroupCrypto.isValidCode(c))
            assertTrue(c.all { it in GroupCrypto.CODE_ALPHABET })
        }
    }
}

class GroupMessagesTest {
    @Test
    fun handlesWebMessages() {
        val g = GroupManager
        g.handle(JSONObject("""{"peerId":"peer_web1","nick":"Ana","kind":"POS","lat":40.2,"lon":-3.6,"heading":90,"speedKmh":45,"ts":${System.currentTimeMillis()}}"""))
        val p = g.state.value.peers["peer_web1"]!!
        assertEquals("Ana", p.nick)
        assertEquals(45, p.speedKmh)

        g.handle(JSONObject("""{"peerId":"peer_web1","nick":"Ana","kind":"STOP","reason":"Ana ha pedido parar","lat":40.2,"lon":-3.6,"ts":${System.currentTimeMillis()}}"""))
        assertEquals("Ana ha pedido parar", g.state.value.stopAlert)

        g.handle(JSONObject("""{"peerId":"peer_web1","nick":"Ana","kind":"SHARED_ROUTE","ts":1,"route":{"id":"rt_1","title":"Circular","author":"Ana","color":"#22c55e","coords":[[40.0,-3.0],[40.1,-3.1]]}}""".replace("\"ts\":1", "\"ts\":${System.currentTimeMillis()}")))
        assertEquals(2, g.state.value.route!!.points.size)
        assertEquals(-3.1, g.state.value.route!!.points[1].lon, 0.0)

        // Coordenadas no válidas: se descartan
        g.handle(JSONObject("""{"peerId":"peer_bad","nick":"X","kind":"POS","lat":999,"lon":0,"ts":${System.currentTimeMillis()}}"""))
        assertTrue(!g.state.value.peers.containsKey("peer_bad"))

        g.handle(JSONObject("""{"peerId":"peer_web1","nick":"Ana","kind":"LEAVE_GROUP","lat":0,"lon":0,"ts":${System.currentTimeMillis()}}"""))
        assertTrue(!g.state.value.peers.containsKey("peer_web1"))
    }

    @Test
    fun parsesInvites() {
        assertEquals("ABCDEFGH2345" to "Ruta sábado", GroupManager.parseInvite("https://x.github.io/TrailSync/?grupo=ABCDEFGH2345&nombre=Ruta%20s%C3%A1bado"))
        assertEquals("ABCDEFGH2345" to "", GroupManager.parseInvite("abcdefgh2345"))
        assertEquals(null, GroupManager.parseInvite("hola"))
    }
}
