package at.quickme.takt

import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val store = BrowserStore()
    ComposeViewport {
        val paired by store.connected.collectAsState()
        LaunchedEffect(store) {
            showApp()
            store.restore()
            while (true) {
                store.tick()
                delay(5000)
            }
        }
        key(paired) { Takt(store) }
    }
}
