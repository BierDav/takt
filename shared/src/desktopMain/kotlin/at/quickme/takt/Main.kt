package at.quickme.takt

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import at.quickme.takt.resources.Res
import at.quickme.takt.resources.takt
import java.awt.Desktop
import java.awt.Dimension
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.painterResource

private val helper = System.getProperty("jpackage.app-path")?.let { File(it).resolveSibling("TaktBridge") }
private val events = Executors.newSingleThreadExecutor { Thread(it, "WidgetKit").apply { isDaemon = true } }

private fun native(event: String, vararg fields: String) {
    val executable = helper?.takeIf { it.isFile } ?: return
    events.submit {
        // Keep task titles out of the system process list.
        val process = ProcessBuilder(executable.absolutePath, event).start()
        process.outputStream.bufferedWriter().use { out ->
            fields.forEach { out.appendLine(it.replace('\n', ' ').replace('\r', ' ')) }
        }
        process.waitFor(12, java.util.concurrent.TimeUnit.SECONDS)
    }
}

fun main() {
    val home = File(System.getProperty("user.home"), "Library/Application Support/Takt")
    loadUpdates(File(home, "updates").apply { mkdirs() }.path, true)
    val store = Store(home, requestAccess = { native("authorize") })
    var previous = ""
    store.changed = { b ->
        val title = if (b.resting) "Durchatmen" else b.next?.title ?: "Zeit für dich"
        val whenText = if (b.resting) "Pause" else if (b.focus != null) "Fokus bis " +
            clock(java.time.Instant.ofEpochMilli(b.focus.until).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60)
            else b.plan().firstOrNull()?.time ?: "Feierabend"
        val fields = listOf(title, whenText, "${b.wins.size} diese Woche geschafft", b.time.today)
        if (fields.toString() != previous) {
            previous = fields.toString()
            native("widget", *fields.toTypedArray())
        }
        if (helper != null) store.notification()?.let { native("notify", it) }
    }
    application {
        var visible by remember { mutableStateOf(true) }
        val icon = painterResource(Res.drawable.takt)
        LaunchedEffect(Unit) {
            if (Desktop.isDesktopSupported()) {
                runCatching { Desktop.getDesktop().addAppEventListener(java.awt.desktop.AppReopenedListener { visible = true }) }
            }
            withContext(Dispatchers.IO) {
                while (isActive) {
                    store.refresh()
                    repeat(3) { store.tick(); delay(10_000) }
                }
            }
        }
        if (isTraySupported) {
            Tray(icon, tooltip = "Takt", onAction = { visible = true }, menu = {
                Item("Tagesplan öffnen") { visible = true }
                Item("Takt beenden") { exitApplication() }
            })
        }
        Window(onCloseRequest = { if (isTraySupported) visible = false else exitApplication() },
            visible = visible, title = "Takt", icon = icon, state = rememberWindowState(width = 990.dp, height = 800.dp)) {
            window.minimumSize = Dimension(380, 510)
            NativeTakt(store)
        }
    }
}
