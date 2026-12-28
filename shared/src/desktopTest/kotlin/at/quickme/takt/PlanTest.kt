package at.quickme.takt

import java.time.ZonedDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class PlanTest {
    private val t = now(ZonedDateTime.parse("2026-12-28T10:00:00+01:00[Europe/Vienna]"))
    private val must = Todo("1", "Skizze", "Erste Fassung", Kind.MUST, 60)
    private val normal = Book(t, tasks = listOf(must))
    private fun store() = Store(createTempDirectory().toFile(), clock = { t })

    @Test fun freeTimeIsBudgetedOnlyOnceAndFixedEventsWin() {
        val fixed = listOf(Busy(600, 690), Busy(670, 720), Busy(780, 1440))
        val b = normal.copy(days = listOf(DayInfo(t.today, fixed)))
        val slots = b.plan()
        assertTrue(slots.all { it.start >= 720 && it.end <= 780 })
        assertTrue(slots.sumOf { it.duration } <= 30)
        assertTrue(b.copy(days = listOf(DayInfo(t.today, listOf(Busy(0, 1440))))).plan().isEmpty())
    }

    @Test fun capacityAndDailyFinishLine() {
        val crowded = normal.copy(tasks = (1..15).map { must.copy(id = it.toString()) })
        val plan = crowded.plan()
        assertEquals(3, plan.size)
        assertEquals(3, plan.map { it.todo.kind }.distinct().size)
        assertTrue(plan.last().start >= 1380)
        assertTrue(crowded.copy(tasks = plan.map { it.todo.copy(done = t.today) } + crowded.tasks).plan().isEmpty())
        assertTrue(normal.copy(time = t.copy(minute = 1430)).plan().isEmpty())
    }

    @Test fun shortNightOnlyAffectsTheDayItBelongsTo() {
        val s = store()
        s.save(must)
        s.sense("Test", 300, false, null)
        assertEquals(15, s.book.value.plan().first().duration)
        assertEquals(2, s.book.value.plan().last().duration)
        assertEquals(60, s.book.value.plan(true).first().duration)
        s.sense("Test", 440, false, null)
        assertEquals(60, s.book.value.plan().first().duration)
    }

    @Test fun stressPromptNeedsRestAndMovementCoverage() {
        val high = listOf(96L, 98L, 103L, 101L, 102L)
        assertTrue(possibleStrain(63.0, high, 1, false))
        assertFalse(possibleStrain(63.0, high, null, false))
        assertFalse(possibleStrain(null, high, 0, false))
        assertFalse(possibleStrain(63.0, high, 100, false))
        assertFalse(possibleStrain(63.0, high, 0, true))
        assertFalse(possibleStrain(63.0, listOf(160), 0, false))
    }

    @Test fun pauseIsExplicitAndCanBeDismissed() {
        val s = store()
        s.sense("Test", null, true, null)
        assertTrue(s.book.value.checkStress)
        assertFalse(s.book.value.resting)
        s.stress(false)
        assertFalse(s.book.value.checkStress)
        s.stress(true)
        assertTrue(s.book.value.resting)
        assertTrue(s.book.value.plan().first().start >= 605)
    }

    @Test fun feedbackIsReversibleAndDiarySurvivesRestart() {
        val dir = createTempDirectory().toFile()
        val s = Store(dir, clock = { t })
        val row = Review(t.monday, "Getanzt", "Lange Meetings", "mehr Pausen", Mode.NORMAL, Mode.BREAKS)
        s.review(row)
        s.save(must)
        assertEquals(20, s.book.value.plan().first().duration)
        s.review(row.copy(reversed = true))
        val reopened = Store(dir, clock = { t }).book.value
        assertEquals(Mode.NORMAL, reopened.mode)
        assertEquals(row.proud, reopened.reviews.single().proud)
        assertEquals(60, reopened.plan().first().duration)
    }

    @Test fun freeTextDoesNotRequireAnAiService() {
        assertEquals(Mode.QUIET, adapt("Das ist mir zu viel", Mode.NORMAL))
        assertEquals(Mode.REST, adapt("Ich mag früher schlafen gehen", Mode.NORMAL))
        assertEquals(Mode.BREAKS, adapt("Bitte kürzere Etappen", Mode.NORMAL))
        assertEquals(Mode.NORMAL, adapt("Keine kürzeren Blöcke", Mode.NORMAL))
        assertEquals(Mode.REST, adapt("Wieder viel tanzen", Mode.REST))
    }

    @Test fun oneNotificationAtTheEndOfFocusEvenAcrossRestart() {
        val dir = createTempDirectory().toFile()
        var at = t
        val s = Store(dir, clock = { at })
        s.start(Slot(must, t.minute, 10))
        assertNull(s.notification())
        at = t.copy(now = t.now + 600000, minute = 610)
        s.tick()
        assertNotNull(s.notification())
        assertNull(Store(dir, clock = { at }).notification())
        s.complete(must)
        assertNull(s.book.value.focus)
        assertEquals(1, s.book.value.wins.size)
    }

    @Test fun independentOfflineEditsConverge() {
        val older = Entry("a", stamp = 1, task = must)
        val newer = Entry("a", stamp = 2, task = must.copy(done = t.today))
        val other = Entry("b", stamp = 1, task = must.copy(id = "2"))
        val left = Journal().apply(older, true).apply(other, false).apply(newer, false)
        val right = Journal().apply(newer, true).apply(older, false).apply(other, false)
        assertEquals(left.records, right.records)
        assertTrue(left.pending.isEmpty())
        assertEquals(setOf("a"), right.pending)
    }

    @Test fun encryptedTransportAndLocalJournalRoundTrip() {
        val sync = Sync("37".repeat(32))
        val item = Entry("review", review = Review(t.monday, "unser Test", "x", "y", Mode.NORMAL, Mode.REST))
        assertTrue("\"stamp\":" in json.encodeToString(item))
        assertEquals(item, sync.decrypt(item.id, sync.encrypt(item)))
        assertEquals(item, json.decodeFromString<Entry>(json.encodeToString(item)))
    }

    @Test fun goalsAlternateWithoutAddingSlots() {
        val b = normal.copy(compass = Compass(more = listOf(Aim("Musik", "Tonleiter"))))
        assertTrue(b.plan().any { it.todo.title.contains("Timing") })
        assertTrue(b.plan(true).any { it.todo.title == "Tonleiter" })
        assertEquals(3, b.plan(true).size)
    }

    @Test fun yesterdayCannotPinTheAppInFocus() {
        val dir = createTempDirectory().toFile()
        val s = Store(dir, clock = { t })
        s.start(Slot(must, t.minute, 10))
        val later = Store(dir, clock = { t.copy(now = t.now + 86400000L, today = t.tomorrow) })
        assertNull(later.book.value.focus)
        assertNull(later.notification())
    }

    @Test fun neverOverlapsFixedMeetings() {
        val random = kotlin.random.Random(91)
        repeat(150) {
            val calendar = List(12) {
                val start = random.nextInt(480, 1360)
                Busy(start, start + random.nextInt(5, 120))
            }
            val slots = normal.copy(days = listOf(DayInfo(t.today, calendar))).plan()
            for (s in slots) {
                assertTrue(s.start >= t.minute && s.end <= normal.stop)
                assertFalse(calendar.any { it.start < s.end && s.start < it.end })
            }
            assertTrue(slots.zipWithNext().all { it.first.end <= it.second.start })
        }
    }
}
