package at.quickme.takt

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.http.content.staticResources
import io.ktor.server.http.content.staticFiles
import io.ktor.server.http.content.CompressedFileType
import java.io.File
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import java.security.MessageDigest
import java.util.UUID

private const val limit = 131072

/** Single owner. Store immutable, client-encrypted mutations. Retried requests have the same UUID. */
fun main() {
    val token = requireNotNull(System.getenv("TAKT_TOKEN")).also { require(it.length >= 40) }
    val pool = HikariDataSource(HikariConfig().apply {
        jdbcUrl = requireNotNull(System.getenv("JDBC_URL"))
        username = "takt"
        password = requireNotNull(System.getenv("PGPASSWORD"))
        maximumPoolSize = 1
        minimumIdle = 1
        connectionTimeout = 4000
    })
    pool.connection.use { db ->
        db.createStatement().use { it.execute("""
            CREATE TABLE IF NOT EXISTS changes (
              seq bigint generated always as identity primary key,
              id uuid unique not null,
              packet text not null check(length(packet) between 40 and $limit)
            )
        """.trimIndent()) }
    }
    embeddedServer(CIO, host = "0.0.0.0", port = System.getenv("PORT")?.toInt() ?: 8080) {
        routing {
            System.getenv("TAKT_WEB_ROOT")?.let { dir ->
                val root = File(dir)
                check(root.resolve("index.html").isFile) { "Web distribution missing" }
                staticFiles("/", root) {
                    enableAutoHeadResponse()
                    preCompressed(CompressedFileType.GZIP)
                    contentType { if (it.extension == "wasm") ContentType("application", "wasm") else null }
                    modify { file, call ->
                        val cache = if (file.extension == "wasm") "public, max-age=31536000, immutable" else "no-cache"
                        call.response.header(HttpHeaders.CacheControl, cache)
                        call.response.header(HttpHeaders.Vary, "Accept-Encoding")
                        call.response.header("X-Content-Type-Options", "nosniff")
                        call.response.header("Referrer-Policy", "no-referrer")
                        call.response.header("Content-Security-Policy",
                            "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; " +
                            "font-src 'self' data:; img-src 'self' data: blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'")
                    }
                }
            }
            // The distributable may include signed Overdub files. No directory listing or write endpoint.
            staticResources("/updates", "updates", index = null)
            get("/health") {
                val ok = withContext(Dispatchers.IO) { pool.connection.use { it.isValid(2) } }
                call.respondText(if (ok) "ok" else "unavailable", status = if (ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable)
            }
            route("/v1/changes") {
                interceptAuth(token)
                get {
                    val after = call.request.queryParameters["after"]?.toLongOrNull() ?: 0L
                    val lines = withContext(Dispatchers.IO) {
                        pool.connection.use { db ->
                            db.prepareStatement("SELECT seq, id, packet FROM changes WHERE seq > ? ORDER BY seq LIMIT 32").use { query ->
                                query.setLong(1, after)
                                query.executeQuery().use { rows ->
                                    buildString {
                                        while (rows.next()) appendLine("${rows.getLong(1)} ${rows.getString(2)} ${rows.getString(3)}")
                                    }
                                }
                            }
                        }
                    }
                    call.respondText(lines)
                }
                put("/{id}") {
                    val id = runCatching { UUID.fromString(call.parameters["id"]) }.getOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest)
                    val body = call.receiveChannel().readBuffer(limit.toLong() + 1).readByteArray().decodeToString()
                    if (body.length !in 40..limit || body.any { it !in alphabet }) {
                        return@put call.respond(HttpStatusCode.BadRequest)
                    }
                    withContext(Dispatchers.IO) {
                        pool.connection.use { db ->
                            // Serialize allocation through commit. A reader must never skip a slower insert.
                            db.autoCommit = false
                            db.createStatement().use { it.execute("LOCK TABLE changes IN SHARE ROW EXCLUSIVE MODE") }
                            db.prepareStatement("INSERT INTO changes(id,packet) VALUES (?,?) ON CONFLICT(id) DO NOTHING").use {
                                it.setObject(1, id)
                                it.setString(2, body)
                                it.executeUpdate()
                            }
                            db.commit()
                        }
                    }
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }.start(wait = true)
}

private const val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+/="

private fun Route.interceptAuth(token: String) {
    val guard = createRouteScopedPlugin("Owner") {
        onCall { call ->
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val provided = call.request.headers[HttpHeaders.Authorization].orEmpty()
            if (!MessageDigest.isEqual(provided.toByteArray(), "Bearer $token".toByteArray())) {
                call.respond(HttpStatusCode.Unauthorized)
            }
        }
    }
    install(guard)
}
