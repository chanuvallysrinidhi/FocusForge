# Validation — 25 October 2026

## Checks that passed

- All production Java sources compiled to Java 17 bytecode using Eclipse ECJ 3.38.0. Runtime checks used OpenJDK 17.0.20.
- **32 core checks:** effort allocation, daily time-window limit, session length, break spacing, chosen weekdays, overload warning, remaining effort, logged time consuming daily capacity, historic schedule retention, completed tasks, expired deadlines, midnight bounds, avoiding past hours, exhausted estimates, streaks, snapshot round trip, correct/incorrect login, duplicate accounts, username validation, persistence, previous-save backup and corrupt-file rejection.
- **JDBC integration:** schema creation, password login, goals, tasks, schedules, logs, reflections, reminders, settings, repeat saves, per-account isolation and rollback after a foreign-key failure. Tested using H2 2.3.232 in MySQL compatibility mode with a disposable in-memory database.
- **JavaFX workflow against the packaged application JAR:** login, sample workspace, goal and milestone creation, manual effort logging, completion checkbox, live timer start/pause/end, check-in save, custom reminder creation, all nine pages, chart rendering, sign-out and reload verification.
- Rendered Overview, Goals and Insights to PNG for visual inspection at 1200 × 820. Checked spacing, readable labels, scrolling and charts.
- Maven `validate` passed. The delivery JAR was assembled from the compiled production classes and resources. `mvn package` itself was not run because this environment has a JRE rather than a full JDK compiler; Maven source builds are intended for a normal JDK installation.

## Not verified here

- Native Windows launch, Windows PowerShell foreground capture and system-specific JavaFX graphics behavior. Windows x64 JavaFX native libraries are bundled; these need a laptop check.
- A real MySQL server. Compatibility-mode tests verify the JDBC mapping and transaction paths but do not replace a live integration test.
- A macOS native build, multi-instance editing, crash recovery of an unfinished timer, or reminders with the application closed.
- External AI integration: not implemented. The shipped Java rule planner works independently.

The UI test uses Monocle 17.0.10 for headless rendering with software graphics. Monocle, ECJ and H2 are validation tools and are not required or bundled for normal application use. The dependency-free `CoreTest` can be run on Windows using `test-core.bat`. It intentionally runs with database configuration cleared.
