# Takt

A German-language personal planner for the web,
Android 14+ and Apple Silicon Macs (macOS 14+).
The shared UI is Compose Multiplatform. Android provides AppFunctions, Health
Connect, calendar availability and a home widget. macOS ships a WidgetKit
extension and a notification helper. Android notifications may mirror to Wear OS.

## Everyday use

Open **Kompass** to enter values, up to three goals, their daily steps and
the end of the day. On Android grant the permissions you want. Copy the
Mac's pairing code into the same tab on the phone. Treat it as a password.
Mac notifications need the button in Kompass. Keep Takt running in the menu bar.

**Tag** recomputes today and tomorrow around busy periods from the Android
calendar, reserving at least half the available time when proposing steps.
Starting a block pins its timer. **Liste** holds captured and parked tasks.
On **Woche** record what went well, what took energy and a wish. Only that
last field selects a preset, using local phrases such as “mehr Pausen”.
Saving applies the displayed change. Undo keeps the diary. Studies support
general principles. The timing and thresholds are personal experiments.

Android checks on opening, every minute while visible and via a periodic
background job (15 minutes or longer). The data source may lag. Only finished
sleep sessions are considered. Under six hours limits new sessions to 15
minutes. Elevated pulse with recent low step counts and no recorded training
can suggest a check-in. It cannot determine stress. The owner chooses a break.

Prism can discover getDay, addTask and completeTask with Android AppFunctions
where supported and permitted. These functions cannot read the diary or
sensor history. Linking Prism and granting phone permissions are user actions.

## Browser

Open your Takt server in a browser with WebAssembly GC.
The first plan is local to this browser. Anyone using the same browser profile
can read it. Local entries stay separate from the synced plan.

On a trusted device, choose **Gerät koppeln** and enter the code from
**Kompass → Code anzeigen** on your Mac or phone. The tab keeps the code
in session storage across reloads. **Kompass → Verbindung trennen** clears
it and returns to the local plan. Use this before leaving a shared device.
Queued changes to the paired plan are stored encrypted and retried on
reconnection. Focus notifications require an open tab and browser permission.
Health Connect and calendar access run on Android.

## Data

Single owner. Local files live in the app sandbox or the private Takt
Application Support directory. They are readable by that account. The same
random pairing code across devices protects synchronized changes using
AES-GCM. Ktor receives a separate authentication value, a random change ID
and ciphertext. Keep a safe copy of the pairing code. Server backups alone
cannot restore the journal. Calendar titles and raw health readings stay
off the service. Busy intervals and the short-day flag sync. The server
keeps an append-only history. Concurrent edits of one item use the newest
timestamp, then the change ID. Use automatic device time.

## Build and verification

Use JDK 21, the Android SDK 37.1 and Xcode on macOS. Run the following in
this checkout.

Native builds store data locally by default. To enable pairing, pass
`-PtaktOrigin=https://planner.example.org` to Gradle. To enable signed updates,
also pass `-PtaktUpdateKey=` followed by the Base64 Overdub public key.
You can set both properties in your user Gradle properties file.

- `./gradlew :android:assembleDebug :android:lintRelease :shared:desktopTest`
- `scripts/test-service` tests two clients with a disposable local PostgreSQL cluster.
- `scripts/test-service --web` also builds Kotlin/Wasm and runs the browser tests. Provide Node with `playwright-core` on its module path and a compatible Chromium via `CHROME`.
- For local web hosting, set `TAKT_WEB_ROOT` to the absolute path of `web/build/dist/wasmJs/productionExecutable` when starting Ktor. Web Crypto needs HTTPS or localhost.
- `scripts/mac` packages the app, WidgetKit extension and helper. Set `APPLE_TEAM_ID` and `SIGN_ID` for a signed shared app group. An external signing helper can be supplied through `FLEET_SIGNER`.
- `./gradlew :android:assembleRelease` signs when the owner's release keystore and pass file are available outside the repository.
- `./gradlew :server:bundle :web:wasmJsBrowserDistribution` then `TAKT_HOST=planner.example.org python3 scripts/platform.py ../selfhosted-platform` updates the deployment inputs for the existing GitOps application. Review and deploy from that checkout.
- Overdub 0.1.0-beta.5 is pinned. Keep both manifests for release 0.1.0.
  Only signed updates belong in server/src/main/resources/updates. The installed
  clients check the updates directory at startup. Feedback cannot publish code.

Manrope is distributed under the SIL Open Font License in brand/Manrope-OFL.txt.
