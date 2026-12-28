package at.quickme.takt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class ExchangeTest {
    @Test fun encryptedChangesBetweenDevices() {
        val code = System.getenv("TAKT_INTEGRATION_KEY")
        assumeTrue("Run scripts/test-service for the two-client test", code != null)
        val endpoint = "http://127.0.0.1:58405/v1/changes"
        val phone = Sync(code!!, endpoint)
        val desktop = Sync(code, endpoint)
        val entry = Entry("task-integration", task = Todo("integration", "Schritt", "Fertig", Kind.MUST, 20))
        phone.upload(entry)
        phone.upload(entry)
        val (cursor, received) = desktop.pull(0).single()
        assertEquals(entry, received)
        val done = Entry(entry.key, task = received.task!!.copy(done = "2026-12-28"))
        desktop.upload(done)
        val (last, result) = phone.pull(cursor).single()
        assertEquals(done, result)
        assertTrue(phone.pull(last).isEmpty())
    }
}
