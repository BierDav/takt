package at.quickme.takt

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val GUEST = "takt.local"
private const val QUEUE = "takt.outbox."

/** A local workspace and the owner's encrypted journal are deliberately separate. */
internal class BrowserStore : PlannerActions(::browserTime, ::plusDays), WebActions {
    private val scope = MainScope()
    private val lock = Mutex()
    private var db = Journal()
    private var remote: BrowserSync? = null
    private var status = "Nur in diesem Browser"
    private var lastPull = 0L
    private var notified = 0L
    private var guestText: String? = null
    private val state = MutableStateFlow(db.snapshot(clock(), status))
    override val book = state.asStateFlow()
    val connected = MutableStateFlow(false)

    fun restore() {
        try {
            readLocal()
            val code = sessionCode()
            if (code != null) connect(code)
        } catch (_: Throwable) {
            status = "Browserspeicher nicht verfügbar"
        }
        publish()
    }

    private fun readLocal() {
        val value = localGet(GUEST)
        if (value == guestText) return
        db = value?.let { json.decodeFromString<Journal>(it) } ?: Journal()
        guestText = value
    }

    private fun publish() {
        val b = db.snapshot(clock(), status, sensors = permission())
        state.value = b
        preventClose(remote != null && db.pending.isNotEmpty())
        b.focus?.let { focus ->
            if (focus.until <= b.time.now && focus.since != notified) {
                notified = focus.since
                if (permission() == "granted") notifyFocus()
            }
        }
    }

    fun tick() {
        if (remote == null) {
            try { readLocal() } catch (_: Throwable) { status = "Browserspeicher nicht verfügbar" }
        } else if (active() && !lock.isLocked && clock().now - lastPull >= 30000) {
            refresh()
        }
        publish()
    }

    override fun write(vararg changes: Entry) {
        if (remote == null) {
            try {
                readLocal()
                val next = db.edit(changes).copy(pending = emptySet())
                val text = json.encodeToString(next)
                localSet(GUEST, text)
                guestText = text
                db = next
                status = "Nur in diesem Browser"
            } catch (_: Throwable) { status = "Speichern fehlgeschlagen. Prüfe deinen Browserspeicher." }
            publish()
            return
        }
        db = db.edit(changes)
        status = "Speichere …"
        publish()
        refresh()
    }

    override fun pairing() = remote?.code.orEmpty()
    override fun permissions() { askNotifications() }
    override fun stress(value: Boolean) { if (value) pause(5) }
    override fun disconnect() {
        if (db.pending.isEmpty()) signOut()
        else { status = "Speichern läuft noch"; publish() }
    }

    override fun connect(code: String) {
        if (lock.isLocked || remote != null) return
        val clean = code.trim().lowercase()
        if (!clean.matches(Regex("[0-9a-f]{64}"))) {
            status = "Kopplungscode ungültig"
            publish()
            return
        }
        scope.launch {
            lock.withLock {
                status = "Verbinde …"
                publish()
                try {
                    val client = BrowserSync.create(clean)
                    // Verify the code and read the complete personal plan before switching workspaces.
                    val initial = pull(client)
                    keepForTab(clean)
                    remote = client
                    db = initial
                    connected.value = true
                    status = "Synchronisiert"
                    lastPull = clock().now
                } catch (_: Unpaired) {
                    status = "Kopplungscode ungültig"
                } catch (_: Throwable) {
                    status = "Verbindung fehlgeschlagen. Lokaler Plan bleibt geöffnet."
                }
                publish()
            }
            if (remote != null && outboxKeys().isNotBlank()) refresh()
        }
    }

    private suspend fun pull(sync: BrowserSync): Journal {
        var next = Journal()
        do {
            val page = sync.pull(next.cursor)
            next = next.merge(page, emptyList())
        } while (page.size == 32)
        return next
    }

    private fun refresh() {
        val sync = remote ?: return
        scope.launch {
            lock.withLock {
                lastPull = clock().now
                try {
                    val pending = db.pending.mapNotNull { db.records[it] }
                    // Save encrypted packets before sending. Retries reuse their change IDs.
                    for (entry in pending) localSet(QUEUE + entry.id, sync.encrypt(entry))
                    db = db.merge(emptyList(), pending)
                    preventClose(db.pending.isNotEmpty())
                    val keys = outboxKeys().split(',').filter { it.isNotBlank() }
                    for (key in keys) {
                        val value = localGet(key) ?: continue
                        val id = key.removePrefix(QUEUE)
                        val entry = sync.decrypt(id, value)
                        db = db.apply(entry, local = false)
                        sync.upload(id, value)
                        localRemove(key)
                    }
                    do {
                        val page = sync.pull(db.cursor)
                        // A UI action may have arrived while awaiting fetch or Web Crypto.
                        db = db.merge(page, emptyList())
                    } while (page.size == 32)
                    status = if (db.pending.isEmpty()) "Synchronisiert" else "Speichere …"
                } catch (_: Unpaired) {
                    status = "Zugriff abgelehnt. Bitte erneut koppeln."
                } catch (_: Throwable) {
                    status = if (db.pending.isEmpty()) "Offline · neuer Versuch folgt" else "Noch nicht gespeichert. Tab offen lassen."
                }
                publish()
            }
        }
    }
}
