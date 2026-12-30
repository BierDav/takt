package at.quickme.takt

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

fun now(date: ZonedDateTime = ZonedDateTime.now()): Moment {
    val day = date.toLocalDate()
    return Moment(day.toString(), day.plusDays(1).toString(), day.with(DayOfWeek.MONDAY).toString(),
        day.dayOfWeek.value, date.hour * 60 + date.minute, date.toInstant().toEpochMilli(),
        day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.forLanguageTag("de-AT"))))
}

private fun File.replace(text: String) {
    val tmp = resolveSibling(name + ".new")
    tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
    Files.move(tmp.toPath(), toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
}

/** One store per process. Persist on every mutation before reporting success to an assistant or widget. */
class Store(
    private val dir: File, private val requestAccess: () -> Unit = {},
    clock: () -> Moment = { now() },
) : PlannerActions(clock, { day, count -> LocalDate.parse(day).plusDays(count.toLong()).toString() }) {
    private val journalFile = dir.resolve("journal.json")
    private val codeFile = dir.resolve("pairing")
    private var db = if (journalFile.exists()) json.decodeFromString<Journal>(journalFile.readText()) else Journal()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncing = AtomicBoolean()
    private var status = if (taktOrigin.isNotEmpty() && codeFile.exists()) "Verbinde …" else "Lokal gespeichert"
    private var sensors = ""
    private var sleep: Pair<String, Int>? = null
    private var strainUntil = 0L
    private var dismissedUntil = dir.resolve("dismissed").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0L
    private val state = MutableStateFlow(snapshot())
    override val book = state.asStateFlow()
    var changed: (Book) -> Unit = {}
    init { if (dir.mkdirs()) { dir.setReadable(false, false); dir.setReadable(true, true); dir.setExecutable(false, false); dir.setExecutable(true, true) } }

    private fun snapshot() = db.snapshot(clock(), status, sensors, sleep, strainUntil, dismissedUntil)

    @Synchronized fun tick() {
        state.value = snapshot()
        changed(state.value)
    }

    private fun persist(next: Journal) {
        journalFile.replace(json.encodeToString(next))
        db = next
    }

    @Synchronized internal override fun write(vararg changes: Entry) {
        persist(db.edit(changes))
        tick()
        refresh()
    }

    override fun pairing() = codeFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
    @Synchronized override fun connect(code: String) {
        if (taktOrigin.isEmpty()) { status = "Kein Server konfiguriert"; tick(); return }
        val clean = code.trim().lowercase()
        if (!clean.matches(Regex("[0-9a-f]{64}"))) { status = "Kopplungscode ungültig"; tick(); return }
        if (pairing().isNotEmpty() && status != "Kopplungscode ungültig" && pairing() != clean) {
            status = "Bereits gekoppelt"; tick(); return
        }
        codeFile.replace(clean)
        status = "Verbinde …"
        tick()
        refresh()
    }
    @Synchronized fun refresh() {
        if (taktOrigin.isEmpty()) return
        val code = pairing()
        if (code.isBlank() || !syncing.compareAndSet(false, true)) return
        scope.launch {
            try {
                val sync = Sync(code)
                val outbound = synchronized(this@Store) { db.pending.mapNotNull { db.records[it] } }
                outbound.forEach { sync.upload(it) }
                do {
                    val page = sync.pull(synchronized(this@Store) { db.cursor })
                    synchronized(this@Store) {
                        val next = db.merge(page, outbound)
                        if (next != db) persist(next)
                        status = "Synchronisiert"
                        tick()
                    }
                } while (page.size == 32)
            } catch (e: Exception) {
                synchronized(this@Store) {
                    status = if (e is IllegalArgumentException) "Kopplungscode ungültig" else "Offline · lokal gespeichert"
                    tick()
                }
            } finally { syncing.set(false) }
        }
    }

    override fun permissions() = requestAccess()
    @Synchronized override fun stress(value: Boolean) {
        dismissedUntil = clock().now + 90 * 60000L
        dir.resolve("dismissed").replace(dismissedUntil.toString())
        if (value) pause(5) else tick()
    }

    @Synchronized fun sense(label: String, minutes: Int?, possible: Boolean, busy: Map<String, List<Busy>>?) {
        val time = clock()
        sensors = label
        sleep = minutes?.let { time.today to it }
        strainUntil = if (possible) time.now + 15 * 60000L else 0
        val changes = listOf(time.today, time.tomorrow).mapNotNull { date ->
            val old = db.records["day-$date"]?.day ?: DayInfo(date)
            val day = old.copy(busy = busy?.get(date) ?: old.busy,
                lighter = if (date == time.today && minutes != null) minutes < 360 else old.lighter)
            if (old == day) null else Entry("day-$date", day = day)
        }
        if (changes.isEmpty()) tick() else write(*changes.toTypedArray())
    }

    /** At most one message per event on this device. No diary text or measurements on lock screens. */
    @Synchronized fun notification(): String? {
        val b = book.value
        val time = b.time
        val (key, text) = when {
            b.focus != null && time.now >= b.focus.until -> "focus-${b.focus.since}" to "Zeit ist um. Schritt sichern und Pause machen."
            time.minute < 480 || time.minute >= b.stop + 15 -> return null
            b.checkStress -> "check-${time.today}" to "Wie geht es dir gerade? Fünf Minuten Pause sind frei."
            time.weekday == 7 && time.minute in 1080..1139 && b.reviews.none { it.week == time.monday } ->
                "week-${time.monday}" to "Deine Woche in Takt. Worauf bist du stolz?"
            time.minute in (b.stop - 30)..b.stop && b.compass.yoga && b.tasks.none { it.id == "yoga-${time.today}" && it.done.isNotBlank() } ->
                "yoga-${time.today}" to "Laptop zu, Matte ausrollen. Zwei Minuten zählen."
            b.mode != Mode.QUIET && time.minute in minOf(1290, b.stop - 60)..minOf(1320, b.stop - 31) -> "plan-${time.today}" to "Dein Plan für morgen ist bereit."
            b.mode != Mode.QUIET && b.sleepMinutes != null && time.minute < 720 -> "wake-${time.today}" to "Guten Morgen. Dein nächster Schritt ist bereit."
            else -> return null
        }
        val events = dir.resolve("notified")
        if (events.exists() && key in events.readLines()) return null
        events.appendText(key + "\n")
        return text
    }
}
