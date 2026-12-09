# FocusForge

A Java desktop prototype that turns goals into a realistic study plan, then helps you track, reflect and adjust. Built around everyday student goals such as learning DSA, preparing for GATE and finishing a project.

## Start on Windows — no Maven or database needed

1. Extract this entire ZIP into a new folder. Do not run files from inside the ZIP.
2. Open the extracted `FocusForge` folder.
3. Double-click `run-windows.bat`.
4. Choose **Create account**. Use a new username (letters, numbers or underscores) and a password of at least 8 characters.
5. Click **Load sample workspace** to explore, or **New goal** to enter your own goals.

Your installed Java 21 works. The app needs Java 17 or newer, 64-bit Windows. JavaFX and the MySQL driver are included. No API key, subscription, browser server or database setup is required for offline use.

If Windows opens the batch file in an editor, open Command Prompt in the extracted folder and type:

```bat
run-windows.bat
```

If it says Java is missing, run `java -version` in Command Prompt and check your Java installation/PATH. The launcher keeps its console open so errors remain visible.

## Try the full workflow

1. Open **Settings**. Choose daily availability, start time, study days, session length and breaks. Save.
2. Open **Goals → New goal**. Enter your outcome, motivation, deadline, priority and experience level.
3. Enter concrete milestones as `title | estimated minutes`, one per line. **Suggest editable milestones** offers small Java templates for DSA, GATE or a general goal; edit them to match your syllabus.
4. Use **Build / Rebuild My Plan**. It schedules remaining effort and reports anything that cannot fit before its deadline.
5. Browse dates in **Today & Calendar**. The planner skips hours that have already passed and avoids scheduling beyond midnight.
6. Open **Focus room**, choose a milestone and start a session. Pause/resume, end and log, or discard. A reminder pauses the timer after the selected session length. Resume starts another session-length interval.
7. Or use **Log time** to enter actual effort for today or a past date. Check a milestone when its outcome is finished; spending the estimated minutes does not automatically finish it.
8. Save your mood, energy, missed-task reason, screen time and reflection in **Check-in**.
9. Read **Insights** and compare daily, weekly and monthly planned/actual effort. Export time logs to CSV if useful.
10. When work is missed, adjust the deadline/effort/availability if necessary and use **Rebuild My Plan**. Earlier schedules and logs remain; today's and future schedule is replaced using unfinished effort.

Sample data only loads into an empty workspace. It contains no invented study history or automatic completion.

## What works

- Account creation and password login; PBKDF2-HMAC-SHA256 password hashing with unique random salts.
- Multiple goals, deadlines, priorities, motivation and experience level.
- Editable goal/milestone templates, add/edit/delete milestones, progress percentages and explicit completion.
- Rule-based planning across all goals, earliest deadline first, with priority as the tie-breaker.
- Daily availability, selected weekdays, session limits, breaks, deadline capacity warnings and remaining-effort replanning.
- Calendar agenda, manual dated time logs, focus timer, streaks and three chart views.
- Mood/energy/regret check-ins, missed-task reasons and progress-based recommendations.
- Custom dated reminder/alarm notifications, session reminders and configurable water reminders while the app is open.
- Manual screen-time entry on every platform. Optional Windows foreground-process sampling while enabled.
- Local persistence with atomic replacement and a previous-save backup; optional JDBC/MySQL persistence.
- CSV export with spreadsheet-formula prefixes escaped.

## Screen-time capture

Open **Screen time → Enable Windows capture** and accept the in-app choice. Windows PowerShell samples the foreground process name every five seconds and ignores samples with at least 60 seconds of keyboard/mouse inactivity. It collects approximate active-computer time while FocusForge stays open. It never collects window titles, keystrokes, URLs or page content.

Capture is off by default and stops at sign-out or exit. Totals are saved about once a minute and on normal exit. Use **Refresh totals** to see new samples, **Stop capture** to stop, or **Clear captured screen history** to erase saved samples. In Check-in, **Use captured computer minutes** copies today's total into your editable screen-time entry.

This is not whole-device or historical screen time, and it cannot measure phone usage. PowerShell restrictions may prevent capture; manual entry remains usable. The Windows-specific capture helper is included but was not executable in the Linux validation environment.

## Storage and MySQL

Offline data is kept in `%USERPROFILE%\.focusforge-v1` on Windows, one account and workspace per username. Workspaces and backups are not encrypted. The app does not import or overwrite your older Swing prototype's `focusforge.dat`.

MySQL is optional. Offline and database accounts are separate; switching modes does not migrate accounts or data.

1. Install and start MySQL, create a database named `focusforge`, and create a dedicated database account with access to that database. Do not use a public database server for this classroom prototype.
2. In Command Prompt, inside the project folder, set your connection details:

```bat
set "FF_DB_URL=jdbc:mysql://localhost:3306/focusforge"
set "FF_DB_USER=your_database_username"
set "FF_DB_PASSWORD=your_database_password"
run-windows.bat
```

3. The app creates its tables automatically. Create a FocusForge app account in that database mode.

Tables: `ff_users`, `ff_goals`, `ff_tasks`, `ff_schedules`, `ff_time_logs`, `ff_reflections`, `ff_reminders`, and `ff_state` for per-user settings and screen-time aggregates. Domain records are relational; settings use a Java snapshot. Saves use a transaction, prepared statements and per-user filtering. The readable DDL is in `schema.sql`.

If database connection fails, the app reports the failure. It does not silently switch storage modes. To return to offline mode in a fresh Command Prompt, leave the FF_DB variables unset.

This prototype saves a user's relational records together in a transaction. It is intended for one running instance per workspace, not concurrent editing or production multi-user deployment. There is no password reset service.

## Source and editing

The desktop UI is JavaFX. Core logic, models, authentication, planning, screen-time integration and JDBC are Java. CSS supplies visual styling. The short PowerShell resource is only a Windows API bridge for opt-in foreground sampling. There is no React, Spring Boot or machine-learning dependency.

```
src/main/java/com/focusforge/
  Launcher.java        executable entry point
  FocusForgeApp.java   JavaFX screens and UI events
  Model.java           goals, tasks, schedules, logs, check-ins, settings
  Planner.java         planner interface, Java fallback, insights
  Store.java           local/JDBC storage and account authentication
  ScreenTracker.java   optional Windows sampler process lifecycle
src/main/resources/
  style.css
  screen-tracker.ps1
src/test/java/com/focusforge/
  CoreTest.java        deterministic planning/storage/authentication checks
  JdbcTest.java        disposable JDBC integration test
  UiSmokeTest.java     headless JavaFX workflow checks
```

Open the folder containing `pom.xml` in VS Code with the Java Extension Pack. To rebuild from source, install Maven and use:

```bat
build-windows.bat
```

Then run `run-windows.bat` again. **The included launcher runs the packaged build; rebuild after editing source.** Maven needs internet for its first dependency download.

Alternatively, from the source folder:

```sh
mvn clean package
mvn javafx:run
```

On Linux x64 with a desktop, `sh run.sh` uses the included Linux JavaFX libraries. macOS users must build from source with Maven to obtain the appropriate native dependencies.

## Scope and honest limits

This is a working college-project prototype, not a finished commercial product. The shipped planner uses Java rules and editable templates. `Planner` is an extension point for optional future AI integration; no external AI call is implemented or required. Experience level is saved as context; users set the corresponding effort estimates. Recommendations use explicit progress/check-in rules rather than predictive AI.

Reminders require the application to stay open. After login, pending overdue reminders are delivered. Timer time is saved when you end the session or close normally; an abrupt crash can lose an unfinished session. A session spanning midnight is attributed to its end date. Partial minutes round up once on ending a session. A previous local-save backup is retained, but restoring a corrupt workspace is a manual operation. Historical charts use recorded schedules; a rebuild replaces the current day's plan as well as future sessions. Deleting a goal or milestone intentionally deletes its schedule/time history after confirmation.

JavaFX UI and core behavior were tested in Linux headless mode. JDBC behavior was tested using H2's MySQL compatibility mode, not a live MySQL server. Native Windows launch and Windows capture need verification on your laptop. See `VALIDATION.md` for the checks actually run.

JavaFX/OpenJFX and MySQL Connector/J retain their upstream licenses/notices inside the bundled JARs. Source changes here belong to this prototype; see the upstream notices before redistributing dependencies.
