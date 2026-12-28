# Takt

A German-language personal planner for Android 14+ and Apple Silicon Macs (macOS 14+).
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

## Data

Single owner. Local files live in the app sandbox or the private Takt
Application Support directory. They are readable by that account. The same
random pairing code on both devices protects synchronized changes using
AES-GCM. Ktor receives a separate authentication value, a random change ID
and ciphertext. Keep a safe copy of the pairing code. Server backups alone
cannot restore the journal. Calendar titles and raw health readings stay
off the service. Busy intervals and the short-day flag sync. The server
keeps an append-only history. Concurrent edits of one item use the newest
timestamp, then the change ID. Use automatic device time.

## Build and verification

Use JDK 21, the Android SDK 37.1 and Xcode on macOS. Run the following in
this checkout.

- `./gradlew :android:assembleDebug :android:lintRelease :shared:desktopTest`
- `scripts/test-service` runs the full suite including two clients with a disposable local PostgreSQL cluster.
- `scripts/mac` packages the app, WidgetKit extension and helper. Set FLEET_SIGNER to the fleet Developer ID signer for a shared app group.
- `./gradlew :android:assembleRelease` signs when the owner's release keystore and pass file are available outside the repository.
- `./gradlew :server:bundle` then `python3 scripts/platform.py ../selfhosted-platform` updates the deployment inputs for the existing GitOps application. Review and deploy from that checkout.
- Overdub 0.1.0-beta.5 is pinned. Keep both manifests for release 0.1.0.
  Only signed updates belong in server/src/main/resources/updates. The installed
  clients check the updates directory at startup. Feedback cannot publish code.

Manrope is distributed under the SIL Open Font License in brand/Manrope-OFL.txt.
