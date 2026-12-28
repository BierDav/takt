package at.quickme.takt

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import java.time.ZonedDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertTrue

class UiTest {
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun renderDayAndDiary() {
        val time = now(ZonedDateTime.parse("2026-12-28T10:15:00+01:00[Europe/Vienna]"))
        val s = Store(createTempDirectory().toFile(), clock = { time })
        s.add("Die erste Skizze zeichnen", "die drei wichtigsten Ansichten auf Papier stehen.", Kind.MUST, 25, false)
        s.sense("Test", null, false, mapOf(time.today to listOf(Busy(690, 745), Busy(930, 1020))))
        for ((name, width, page) in listOf(Triple("desktop", 990, 0), Triple("phone", 390, 0), Triple("review", 390, 2), Triple("narrow", 320, 3))) {
            val scene = ImageComposeScene(width, 830, Density(1f)) { Takt(s, phone = width < 500, initialPage = page) }
            try {
                val bytes = scene.render().encodeToData()!!.bytes
                assertTrue(bytes.size > 5000)
                File("build/screens").mkdirs()
                File("build/screens/$name.png").writeBytes(bytes)
            } finally { scene.close() }
        }
    }
}
