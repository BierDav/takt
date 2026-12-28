package at.quickme.takt

import kotlinx.serialization.Serializable

@Serializable
enum class Kind(val label: String) { MUST("Pflicht"), GOAL("Ziel"), SMALL("Klein") }

@Serializable
data class Todo(
    val id: String, val title: String, val finish: String, val kind: Kind, val minutes: Int,
    val earliest: String = "", val done: String = "", val parked: Boolean = false,
)

val Todo.routine get() = id.startsWith("yoga-") || id.startsWith("habit-") || id.startsWith("goal-")

@Serializable
data class Aim(val title: String = "", val step: String = "")

@Serializable
data class Compass(
    val values: String = "",
    val goal: String = "Einen WCS-Novice-Punkt bekommen",
    val step: String = "Einen Song lang Timing üben",
    val yoga: Boolean = true,
    val stop: Int = 23 * 60 + 30,
    val more: List<Aim> = emptyList(),
) {
    fun goalFor(day: Int): Aim? {
        val active = (listOf(Aim(goal, step)) + more).filter { it.title.isNotBlank() && it.step.isNotBlank() }
        return if (active.isEmpty()) null else active[(day - 1) % active.size]
    }
}

@Serializable
data class Busy(val start: Int, val end: Int)

@Serializable
data class DayInfo(val date: String, val busy: List<Busy> = emptyList(), val lighter: Boolean = false)

data class Moment(
    val today: String, val tomorrow: String, val monday: String, val weekday: Int,
    val minute: Int, val now: Long, val dateLabel: String,
)

@Serializable
data class Focus(val todo: Todo, val since: Long, val until: Long)

@Serializable
data class Review(
    val week: String, val proud: String, val cost: String, val change: String,
    val before: Mode, val after: Mode, val reversed: Boolean = false,
)

enum class Mode(val label: String, val effect: String, val evidence: String, val doi: String) {
    NORMAL("Übersicht", "Zeigt bis zu drei Schritte und die Erfolge der Woche.",
        "138 Studien mit 19.951 Personen fanden einen positiven Effekt der Fortschrittsmessung auf die Zielerreichung (d = 0,40).", "10.1037/bul0000025"),
    QUIET("Ein Schritt", "Blendet die nächsten Schritte aus, bis du sie öffnest. Kurze Pausen bleiben sichtbar.",
        "22 Stichproben mit 2.335 Personen zeigten etwas weniger Ermüdung durch kurze Pausen (d = 0,35). Die reduzierte Ansicht ist dein persönlicher Versuch.", "10.1371/journal.pone.0272460"),
    REST("Früher Schluss", "Dein Plan endet 30 Minuten früher. Den Abend hält Takt für Yoga frei.",
        "In 44 Studien beeinträchtigte eine Nacht mit 2–6 Stunden Schlafgelegenheit die Daueraufmerksamkeit. Die 30 Minuten sind ein Versuch.", "10.1016/j.smrv.2024.101940"),
    BREAKS("Kurze Etappen", "Begrenzt Fokuszeiten auf 20 Minuten und lässt 10 Minuten Pause.",
        "22 Stichproben zeigten weniger Ermüdung (d = 0,35) nach kurzen Pausen. Ein genereller Leistungsgewinn war unklar. Die Dauer ist ein Test.", "10.1371/journal.pone.0272460"),
}

/** Match requests for next week only. Narrative and past achievements never issue commands. */
fun adapt(change: String, current: Mode): Mode {
    val text = change.lowercase().trim()
    if (listOf("nicht ", "kein", "nichts", "beibehalten", "so lassen", "don’t ", "no change").any { it in text }) return current
    return when {
        listOf("mehr anzeigen", "zur übersicht", "wie vorher", "alles sehen", "zurücksetzen").any { it in text } -> Mode.NORMAL
        listOf("früher schlaf", "schlaf", "bett", "früher schluss", "früher aufhören", "sleep", "bedtime").any { it in text } -> Mode.REST
        listOf("pause", "kürzer", "kurze blöcke", "hyperfokus", "hyperfocus", "shorter", "breaks").any { it in text } -> Mode.BREAKS
        listOf("zu viel", "weniger", "überforder", "nur ein", "ruhiger", "übersichtlich", "stress", "less clutter", "too much", "overwhelmed").any { it in text } -> Mode.QUIET
        else -> current
    }
}

data class Slot(val todo: Todo, val start: Int, val duration: Int) {
    val end get() = start + duration
    val time get() = "${clock(start)} – ${clock(end)}"
}
fun clock(min: Int) = (min / 60).toString().padStart(2, '0') + ":" + (min % 60).toString().padStart(2, '0')

data class Book(
    val time: Moment,
    val compass: Compass = Compass(),
    val tasks: List<Todo> = emptyList(),
    val reviews: List<Review> = emptyList(),
    val days: List<DayInfo> = emptyList(),
    val focus: Focus? = null,
    val recoveryUntil: Long = 0,
    val checkStress: Boolean = false,
    val sleepMinutes: Int? = null,
    val sync: String = "Lokal",
    val sensors: String = "",
    val habit: String = "",
    val habitEnd: String = "", val habitStart: String = "",
) {
    val mode get() = reviews.maxByOrNull { it.week }?.let { if (it.reversed) it.before else it.after } ?: Mode.NORMAL
    val stop get() = compass.stop - if (mode == Mode.REST) 30 else 0
    val wins get() = tasks.filter { it.done >= time.monday && it.done <= time.today }
    val resting get() = recoveryUntil > time.now
    val next get() = focus?.todo ?: plan().firstOrNull()?.todo
    val suggestion get() = when (mode) {
        Mode.QUIET, Mode.BREAKS -> "Nach dem ersten Block kurz aufstehen"
        Mode.REST -> "Abends den nächsten Schritt auf Papier festhalten"
        Mode.NORMAL -> "Nach dem Abendessen einen Erfolg aufschreiben"
    }
    fun candidates(date: String): List<Todo> {
        val list = tasks.filter { it.done.isEmpty() && !it.parked && it.earliest <= date &&
            (!it.routine || it.id.endsWith(date)) }.toMutableList()
        fun add(t: Todo) { if (tasks.none { it.id == t.id }) list += t }
        compass.goalFor(if (date == time.today) time.weekday else time.weekday % 7 + 1)?.let {
            add(Todo("goal-$date", it.step, it.title, Kind.GOAL, 15, date))
        }
        if (compass.yoga) add(Todo("yoga-$date", "Abend-Yoga", "Zwei Minuten auf der Matte zählen.", Kind.SMALL, 10, date))
        if (habit.isNotBlank() && date >= habitStart && date < habitEnd)
            add(Todo("habit-$date", habit, "Einmal ausprobiert.", Kind.SMALL, 2, date))
        return list
    }

    /** Re-plan from the next free minute, preserving fixed events and the already running timer. */
    fun plan(tomorrow: Boolean = false): List<Slot> {
        val date = if (tomorrow) time.tomorrow else time.today
        val day = days.firstOrNull { it.date == date } ?: DayInfo(date)
        val start = if (tomorrow) 540 else maxOf(540, time.minute)
        val end = stop
        val busy = day.busy.toMutableList()
        val active = if (tomorrow) null else focus
        if (active != null) busy += Busy(start, start + ((active.until - time.now).coerceAtLeast(0) / 60000).toInt() + 5)
        if (!tomorrow && resting) busy += Busy(start, start + ((recoveryUntil - time.now + 59999) / 60000).toInt())
        val left = (start until end).count { minute -> busy.none { minute >= it.start && minute < it.end } }
        var budget = left / 2
        val result = mutableListOf<Slot>()
        val pending = candidates(date).filter { it.id != active?.todo?.id }
        val completed = tasks.count { it.done == date }
        val capacity = (3 - completed - if (active == null) 0 else 1).coerceAtLeast(0)
        fun schedule(task: Todo): Boolean {
            val yoga = task.id == "yoga-$date"
            val cap = when {
                day.lighter -> 15
                mode == Mode.BREAKS -> 20
                else -> 90
            }
            val duration = if (yoga && (day.lighter || budget < 10)) 2 else minOf(cap, task.minutes)
            if (duration > budget) return false
            val earliest = if (yoga) maxOf(start, end - 30) else start
            val at = (earliest..end - duration).firstOrNull { minute ->
                busy.none { minute < it.end && minute + duration > it.start }
            } ?: return false
            result += Slot(task, at, duration)
            busy += Busy(at, at + duration + if (mode == Mode.BREAKS) 10 else 5)
            budget -= duration
            return true
        }
        val preferred = Kind.entries.mapNotNull { k ->
            val same = pending.filter { it.kind == k }
            if (k == Kind.SMALL) same.firstOrNull { it.id.startsWith("yoga-") } ?: same.firstOrNull()
            else same.firstOrNull()
        }
        for (t in (preferred + pending).distinctBy { it.id }) {
            if (result.size >= capacity) break
            schedule(t)
        }
        return result.sortedBy { it.start }
    }
}

/** Pulse is an invitation to check in, never a diagnosis. No inference without movement coverage. */
fun possibleStrain(rest: Double?, bpm: List<Long>, steps: Long?, exercising: Boolean): Boolean {
    if (rest == null || rest !in 35.0..110.0 || steps == null || steps > 10 || exercising || bpm.size < 5) return false
    return bpm.sorted()[bpm.size / 2] >= maxOf(95.0, rest + 30.0)
}
