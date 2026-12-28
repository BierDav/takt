package at.quickme.takt

import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json

internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal class Sync(code: String, private val base: String = "https://takt.quickme.at/v1/changes") {
    private val key = code.chunked(2).map { it.toInt(16).toByte() }.toByteArray().also { require(it.size == 32) }
    private val auth = MessageDigest.getInstance("SHA-256").digest(key).toHexString()
    private val random = SecureRandom()

    internal fun encrypt(entry: Entry): String {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, iv, entry.id)
        return Base64.getEncoder().encodeToString(iv + cipher.doFinal(json.encodeToString(entry).toByteArray(UTF_8)))
    }

    private fun cipher(mode: Int, iv: ByteArray, id: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        updateAAD(id.toByteArray(UTF_8))
    }

    internal fun decrypt(id: String, packet: String): Entry {
        val bytes = Base64.getDecoder().decode(packet)
        val cipher = cipher(Cipher.DECRYPT_MODE, bytes.copyOfRange(0, 12), id)
        val clear = cipher.doFinal(bytes, 12, bytes.size - 12)
        return json.decodeFromString<Entry>(String(clear, UTF_8)).also { require(it.id == id) }
    }

    private fun request(suffix: String, packet: String? = null): String {
        val connection = URI(base + suffix).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 8000
            connection.setRequestProperty("Authorization", "Bearer $auth")
            if (packet != null) {
                connection.requestMethod = "PUT"
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(packet.length)
                connection.setRequestProperty("Content-Type", "application/octet-stream")
                connection.outputStream.use { it.write(packet.toByteArray(UTF_8)) }
            }
            if (connection.responseCode == 401) throw IllegalArgumentException("Invalid pairing")
            check(connection.responseCode in 200..299)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
    }

    fun upload(entry: Entry) { request("/" + entry.id, encrypt(entry)) }
    fun pull(cursor: Long): List<Pair<Long, Entry>> =
        request("?after=$cursor").lineSequence().filter { it.isNotBlank() }.map {
            val (sequence, id, packet) = it.split(' ', limit = 3)
            sequence.toLong() to decrypt(id, packet)
        }.toList()
}
