package at.quickme.takt

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
internal data class Entry(
    val key: String, val id: String = Uuid.random().toString(), val stamp: Long = Clock.System.now().toEpochMilliseconds(),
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

    fun edit(changes: Array<out Entry>): Journal = changes.fold(this) { previous, change ->
        val stamp = maxOf(change.stamp, (previous.records[change.key]?.stamp ?: 0L) + 1)
        previous.apply(change.copy(stamp = stamp), local = true)
    }

    fun merge(page: List<Pair<Long, Entry>>, sent: List<Entry>): Journal {
        var next = this
        for ((seq, entry) in page) next = next.apply(entry, local = false).copy(cursor = seq)
        val ack = sent.filter { next.records[it.key]?.id == it.id }.map { it.key }.toSet()
        return next.copy(pending = next.pending - ack)
    }

    fun snapshot(
        time: Moment, status: String, sensors: String = "", sleep: Pair<String, Int>? = null,
        strainUntil: Long = 0L, dismissedUntil: Long = 0L,
    ): Book {
        val items = records.values
        return Book(time, records["compass"]?.compass ?: Compass(),
            items.mapNotNull { it.task }.sortedBy { it.id }, items.mapNotNull { it.review }.sortedByDescending { it.week },
            items.mapNotNull { it.day },
            records["focus"]?.focus?.takeIf { f -> f.until + 30 * 60000L > time.now && items.none { it.task?.id == f.todo.id && (it.task.done != "" || it.task.parked) } },
            records["rest"]?.until ?: 0, time.now in dismissedUntil until strainUntil,
            sleep?.takeIf { it.first == time.today }?.second, status, sensors,
            records["habit"]?.habit.orEmpty(), records["habit"]?.expires.orEmpty(), records["habit"]?.begins.orEmpty())
    }
}

/** Mutations must have the same keys, payloads and semantics on every device. */
abstract class PlannerActions(
    protected val clock: () -> Moment,
    private val plusDays: (String, Int) -> String,
) : Actions {
    internal abstract fun write(vararg changes: Entry)

    override fun add(title: String, finish: String, kind: Kind, minutes: Int, tomorrow: Boolean) {
        require(title.isNotBlank() && title.length <= 160 && finish.length <= 300 && minutes in 1..90)
        save(Todo("${clock().now}-${Uuid.random()}", title.trim(), finish.trim(), kind, minutes,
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
    override fun habit(title: String) = write(Entry("habit", habit = title, begins = clock().today, expires = plusDays(clock().today, 14)))
}
