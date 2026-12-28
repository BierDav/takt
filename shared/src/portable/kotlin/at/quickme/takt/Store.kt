package at.quickme.takt

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
internal data class Entry(
    val key: String, val id: String = UUID.randomUUID().toString(), val stamp: Long = System.currentTimeMillis(),
    val task: Todo? = null, val focus: Focus? = null, val day: DayInfo? = null, val compass: Compass? = null,
    val review: Review? = null, val until: Long = 0, val habit: String = "", val expires: String = "", val begins: String = "",
)

@Serializable
internal data class Journal(
    val records: Map<String, Entry> = emptyMap(),
    val pending: Set<String> = emptySet(),
    val cursor: Long = 0,
) {
    fun apply(entry: Entry, local: Boolean): Journal {
        val previous = records[entry.key]
        if (previous != null && !local && compareValuesBy(previous, entry, Entry::stamp, Entry::id) >= 0) return this
        return copy(records = records + (entry.key to entry),
            pending = if (local) pending + entry.key else pending - entry.key)
    }
}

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
    private val clock: () -> Moment = { now() },
) : Actions {
    private val journalFile = dir.resolve("journal.json")
    private val codeFile = dir.resolve("pairing")
    private var db = if (journalFile.exists()) json.decodeFromString<Journal>(journalFile.readText()) else Journal()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncing = AtomicBoolean()
    private var status = if (codeFile.exists()) "Verbinde …" else "Lokal gespeichert"
    private var sensors = ""
    private var sleep: Pair<String, Int>? = null
    private var strainUntil = 0L
    private var dismissedUntil = dir.resolve("dismissed").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0L
    private val state = MutableStateFlow(snapshot())
    override val book = state.asStateFlow()
    var changed: (Book) -> Unit = {}
    init { if (dir.mkdirs()) { dir.setReadable(false, false); dir.setReadable(true, true); dir.setExecutable(false, false); dir.setExecutable(true, true) } }

    private fun snapshot(): Book {
        val items = db.records.values
        val time = clock()
        return Book(time, db.records["compass"]?.compass ?: Compass(),
            items.mapNotNull { it.task }.sortedBy { it.id }, items.mapNotNull { it.review }.sortedByDescending { it.week },
            items.mapNotNull { it.day },
            db.records["focus"]?.focus?.takeIf { f -> f.until + 30 * 60000L > time.now && items.none { it.task?.id == f.todo.id && (it.task.done != "" || it.task.parked) } },
            db.records["rest"]?.until ?: 0, time.now in dismissedUntil until strainUntil,
            sleep?.takeIf { it.first == time.today }?.second, status, sensors,
            db.records["habit"]?.habit.orEmpty(), db.records["habit"]?.expires.orEmpty(), db.records["habit"]?.begins.orEmpty())
    }

    @Synchronized fun tick() {
        state.value = snapshot()
        changed(state.value)
    }

    private fun persist(next: Journal) {
        journalFile.replace(json.encodeToString(next))
        db = next
    }

    @Synchronized private fun write(vararg changes: Entry) {
        var next = db
        for (change in changes) {
            val stamp = maxOf(change.stamp, (next.records[change.key]?.stamp ?: 0L) + 1)
            next = next.apply(change.copy(stamp = stamp), local = true)
        }
        persist(next)
        tick()
        refresh()
    }

    override fun pairing() = codeFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
    @Synchronized override fun connect(code: String) {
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
                        var next = db
                        for ((seq, entry) in page) next = next.apply(entry, local = false).copy(cursor = seq)
                        val ack = outbound.filter { next.records[it.key]?.id == it.id }.map { it.key }.toSet()
                        next = next.copy(pending = next.pending - ack)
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

    override fun add(title: String, finish: String, kind: Kind, minutes: Int, tomorrow: Boolean) {
        require(title.isNotBlank() && title.length <= 160 && finish.length <= 300 && minutes in 1..90)
        save(Todo("${clock().now}-${UUID.randomUUID()}", title.trim(), finish.trim(), kind, minutes,
            if (tomorrow) clock().tomorrow else clock().today))
    }
    private fun task(t: Todo) = Entry("task-" + t.id, task = t)
    private fun clearing(todo: Todo): Array<Entry> =
        if (book.value.focus?.todo?.id == todo.id) arrayOf(Entry("focus")) else emptyArray()
    override fun save(todo: Todo) = write(task(todo), *clearing(todo))
    override fun complete(todo: Todo) = save(todo.copy(done = clock().today))
    override fun defer(todo: Todo) = save(todo.copy(earliest = clock().tomorrow, parked = todo.routine))
    override fun start(slot: Slot) {
        val at = clock().now
        write(Entry("focus", focus = Focus(slot.todo, at, at + slot.duration * 60000L)), Entry("rest"))
    }
    override fun stop() = write(Entry("focus"))
    override fun pause(minutes: Int) = write(Entry("rest", until = clock().now + minutes * 60000L), Entry("focus"))
    override fun save(compass: Compass) = write(Entry("compass", compass = compass))
    override fun review(review: Review) = write(Entry("review-" + review.week, review = review))
    override fun habit(title: String) = write(Entry("habit", habit = title, begins = clock().today, expires = LocalDate.parse(clock().today).plusDays(14).toString()))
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
