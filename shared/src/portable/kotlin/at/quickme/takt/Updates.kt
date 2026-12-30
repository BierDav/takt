package at.quickme.takt

import at.quickme.overdub.app.OverdubApp

/** Only signed application releases go through Overdub. Reviews can only change local preferences. */
fun loadUpdates(path: String, hasUi: Boolean) {
    if (taktUpdateKey.isEmpty()) return
    OverdubApp.start(path, taktUpdateKey, "$taktOrigin/updates", withUi = hasUi)
}

@androidx.compose.runtime.Composable
fun NativeTakt(actions: Actions, phone: Boolean = false) {
    if (taktUpdateKey.isNotEmpty()) OverdubApp.UpdateEffect()
    Takt(actions, phone)
}
