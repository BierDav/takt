package at.quickme.takt

import at.quickme.overdub.app.OverdubApp

/** Only signed application releases go through Overdub. Reviews can only change local preferences. */
fun loadUpdates(path: String, hasUi: Boolean) {
    OverdubApp.start(path, "BGiyWWu1jPKHfhQaM+w5wPGWlCVDj5vGwNTycWmUn2Odw5AGYOyxFqLmCSmhzFa+HFivud4FWEHZttpy6To8dL8=",
        "https://takt.quickme.at/updates", withUi = hasUi)
}

@androidx.compose.runtime.Composable
fun NativeTakt(actions: Actions, phone: Boolean = false) {
    OverdubApp.UpdateEffect()
    Takt(actions, phone)
}
