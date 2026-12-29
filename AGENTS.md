# Takt

The personal planner shares Kotlin logic and UI across web, Android and
macOS. Check the clients and Ktor server together for sync changes.
Keep calendar titles and raw health readings off the service. Preserve
the append-only history and the journal recovery boundary.

Use [the development guide](README.md) for platform builds and deployment.
`scripts/test-service` uses disposable PostgreSQL and two clients.
Add `--web` for browser coverage. Keep deployment inputs in the GitOps
checkout separate from the application sources.
