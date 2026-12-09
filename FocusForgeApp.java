
package com.focusforge;

import javafx.application.*;
import javafx.animation.*;
import javafx.collections.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import javafx.util.Duration;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.focusforge.Model.*;

/** JavaFX presentation layer. Planning and persistence remain ordinary Java. */
public class FocusForgeApp extends Application {

    private Stage stage;
    private Store store;
    private State state;
    private String user;
    private BorderPane shell;
    private VBox content;
    private String page = "Overview";

    private final Map<String, Button> navButtons = new LinkedHashMap<>();

    private final Label status = new Label();
    private final Label clock = new Label("Ready when you are");

    private final Planner planner = new Planner.RuleBased();

    private Timeline pulse;
    private Work timerTask;
    private long elapsedSeconds;
    private long tickNanos;
    private long sessionTargetSeconds;
    private boolean running;
    private int waterTicks;
    private String lastSlotReminder = "";
    private ScreenTracker screenTracker;
    private String captureStatus =
            "Capture is off. You can enable it for this session.";
    private int saveTicks;

    private final DateTimeFormatter time =
            DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("FocusForge · Make room for what matters");

        try {
            store = new Store(
                    Path.of(System.getProperty("user.home"), ".focusforge-v1")
            );
        } catch (Exception e) {
            error("Storage could not start", e);
            Platform.exit();
            return;
        }

        login();

        stage.setOnCloseRequest(e -> {
            if (state != null && timerTask != null
                    && !confirm("End your focus session and save it before closing?")) {
                e.consume();
                return;
            }

            if (timerTask != null) endTimer();

            if (state != null && !save()) {
                e.consume();
                return;
            }

            if (screenTracker != null) screenTracker.close();

            try {
                store.close();
            } catch (Exception ignored) {
            }
        });

        pulse = new Timeline(
                new KeyFrame(Duration.seconds(1), e -> heartbeat())
        );
        pulse.setCycleCount(Timeline.INDEFINITE);
        pulse.play();

        stage.show();
    }

    private void scene(Parent root, int width, int height) {
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(
                getClass().getResource("/style.css").toExternalForm()
        );
        stage.setScene(scene);
        stage.setMinWidth(900);
        stage.setMinHeight(650);
    }

    private void login() {
        Label brand = label("FocusForge", "brand");
        Label tag = label("Big goals. Small steps. Real progress.", "subtitle");

        TextField username = new TextField();
        username.setPromptText("Username");

        PasswordField password = new PasswordField();
        password.setPromptText("Password (at least 8 characters)");

        Label note = new Label(
                "Your workspace is private to this account. " + store.mode()
        );
        note.setWrapText(true);

        VBox card = new VBox(
                18,
                brand,
                tag,
                new Separator(),
                label("Your next chapter starts here", "heading"),
                username,
                password
        );

        card.setMaxWidth(430);
        card.getStyleClass().add("card");

        card.getChildren().addAll(
                row(
                        button("Sign in", () -> authenticate(username, password, false)),
                        button("Create account", () -> authenticate(username, password, true))
                ),
                note
        );

        StackPane root = new StackPane(card);
        root.getStyleClass().add("login");

        scene(root, 1100, 760);

        password.setOnAction(e -> authenticate(username, password, false));
    }

    private void authenticate(TextField name, PasswordField pass, boolean create) {
        char[] password = pass.getText().toCharArray();

        try {
            String candidate = name.getText().trim();

            if (create) store.register(candidate, password);

            if (!store.login(candidate, password)) {
                throw new IllegalArgumentException(
                        "Username or password is incorrect."
                );
            }

            State loaded = store.load(candidate);

            user = candidate;
            state = loaded;
            pass.clear();

            workspace();

        } catch (Exception e) {
            error("Could not open your workspace", e);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void workspace() {
        shell = new BorderPane();
        shell.getStyleClass().add("shell");

        navButtons.clear();

        VBox sidebar = new VBox(
                12,
                label("FocusForge", "brand"),
                label("YOUR PERSONAL WORKSPACE", "eyebrow")
        );

        sidebar.setPadding(new Insets(28, 18, 20, 18));
        sidebar.setPrefWidth(215);
        sidebar.getStyleClass().add("sidebar");

        for (String item : List.of(
                "Overview",
                "Goals",
                "Today & Calendar",
                "Focus room",
                "Insights",
                "Check-in",
                "Screen time",
                "Reminders",
                "Settings"
        )) {
            Button b = button(item, () -> {
                page = item;
                render();
            });

            b.getStyleClass().add("nav");
            b.setMaxWidth(Double.MAX_VALUE);

            navButtons.put(item, b);
            sidebar.getChildren().add(b);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        sidebar.getChildren().addAll(
                spacer,
                label(user, "subtitle"),
                button("Sign out", () -> {
                    if (timerTask != null) {
                        info("Finish or discard your focus session first.");
                        return;
                    }

                    if (save()) {
                        if (screenTracker != null) {
                            screenTracker.close();
                            screenTracker = null;
                        }

                        captureStatus =
                                "Capture is off. You can enable it for this session.";

                        state = null;
                        user = null;
                        navButtons.clear();
                        login();
                    }
                })
        );

        shell.setLeft(sidebar);

        BorderPane footer = new BorderPane();
        footer.setPadding(new Insets(12, 20, 12, 20));
        footer.setLeft(status);
        footer.setRight(clock);

        shell.setBottom(footer);

        scene(shell, 1200, 820);
        render();
    }

    private void render() {
        if (state == null) return;

        // Highlight the currently selected navigation item.
        for (Map.Entry<String, Button> entry : navButtons.entrySet()) {
            Button b = entry.getValue();

            b.getStyleClass().remove("active");

            if (entry.getKey().equals(page)) {
                b.getStyleClass().add("active");
            }
        }

        content = new VBox(20);
        content.setPadding(new Insets(30));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        shell.setCenter(scroll);

        content.getChildren().addAll(
                label(page, "title"),
                label(switch (page) {
                    case "Overview" ->
                            "A little structure for the things you care about.";
                    case "Goals" ->
                            "Describe the outcome. Break it into milestones you can actually finish.";
                    case "Today & Calendar" ->
                            "Your schedule includes breaks and respects your available time.";
                    case "Focus room" ->
                            "Choose one task. Give it your attention.";
                    case "Insights" ->
                            "Understand your patterns without turning progress into pressure.";
                    case "Check-in" ->
                            "A missed day is information. Write down what happened.";
                    case "Screen time" ->
                            "See where active computer time goes, one small sample at a time.";
                    case "Reminders" ->
                            "Gentle nudges while FocusForge is open.";
                    default ->
                            "Set a rhythm that fits your life.";
                }, "subtitle")
        );

        switch (page) {
            case "Overview" -> overview();
            case "Goals" -> goals();
            case "Today & Calendar" -> calendar();
            case "Focus room" -> focus();
            case "Insights" -> insights();
            case "Check-in" -> reflection();
            case "Screen time" -> screenTime();
            case "Reminders" -> reminders();
            case "Settings" -> settings();
        }

        status.setText(store.mode() + "  ·  " + state.goals.size() + " goals");
    }

    // ==================== OVERVIEW DASHBOARD ====================

    private void overview() {
        LocalDate today = LocalDate.now();

        // Welcome hero
        VBox hero = new VBox(12);
        hero.getStyleClass().add("hero-card");

        Label welcome = label("Welcome back, " + user, "welcome-title");

        Label date = label(
                today.format(DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy")),
                "hero-date"
        );

        Label subtitle = wrapped(
                "Stay focused, track your progress, and turn your goals "
                        + "into daily achievements."
        );
        subtitle.getStyleClass().add("hero-subtitle");

        hero.getChildren().addAll(welcome, date, subtitle);

        content.getChildren().add(hero);

        // Metrics
        content.getChildren().add(
                row(
                        metric("FOCUS TODAY", state.actual(today) + " min"),
                        metric("PLANNED TODAY", state.planned(today) + " min"),
                        metric("CURRENT STREAK", state.streak(today) + " days")
                )
        );

        // Overall milestone progress
        long total = state.tasks.size();

        long completed = state.tasks.stream()
                .filter(t -> t.done)
                .count();

        double progress = total == 0
                ? 0
                : (double) completed / total;

        ProgressBar overallProgress = new ProgressBar(progress);
        overallProgress.setMaxWidth(Double.MAX_VALUE);

        VBox progressCard = new VBox(
                12,
                label("Overall Goal Progress", "heading"),
                wrapped(completed + " of " + total + " milestones completed"),
                overallProgress
        );

        content.getChildren().add(card(progressCard));

        // Quick actions
        VBox actions = new VBox(
                12,
                label("Quick Actions", "heading"),
                row(
                        button("+ New Goal", () -> goalDialog(null)),
                        button("Build My Plan", this::rebuild),
                        button("Load Sample", this::demo)
                )
        );

        content.getChildren().add(card(actions));

        // Today's agenda
        VBox agendaCard = new VBox(
                12,
                label("Today's Agenda", "heading"),
                agenda(today),
                button("Open Calendar", () -> {
                    page = "Today & Calendar";
                    render();
                })
        );

        content.getChildren().add(card(agendaCard));

        // Planner insights
        VBox notes = new VBox(
                12,
                label("Your Planner Insights", "heading")
        );

        List<String> insights = Planner.insights(state, today);

        if (insights.isEmpty()) {
            notes.getChildren().add(
                    wrapped("Add a goal and milestones to receive planning insights.")
            );
        } else {
            insights.forEach(s -> notes.getChildren().add(wrapped(s)));
        }

        content.getChildren().add(card(notes));
    }

    // ==================== GOALS ====================

    private void goals() {
        content.getChildren().add(
                row(
                        button("+ New goal", () -> goalDialog(null)),
                        button("Rebuild My Plan", this::rebuild)
                )
        );

        if (state.goals.isEmpty()) {
            content.getChildren().add(
                    card(wrapped(
                            "Start with one goal, such as Learn DSA. "
                                    + "Add milestones and estimated effort, then build your plan."
                    ))
            );
        }

        for (Goal g : state.goals) {
            List<Work> tasks = state.tasks.stream()
                    .filter(t -> t.goalId.equals(g.id))
                    .toList();

            long done = tasks.stream()
                    .filter(t -> t.done)
                    .count();

            ProgressBar bar = new ProgressBar(
                    tasks.isEmpty() ? 0 : (double) done / tasks.size()
            );

            bar.setMaxWidth(Double.MAX_VALUE);

            VBox box = new VBox(
                    12,
                    label(g.title, "heading"),
                    wrapped("Due " + g.deadline + "  ·  Priority "
                            + g.priority + "  ·  " + g.difficulty),
                    wrapped(g.motivation),
                    bar,
                    wrapped(done + " / " + tasks.size() + " milestones complete"),
                    row(
                            button("Add milestone", () -> taskDialog(g, null)),
                            button("Edit goal", () -> goalDialog(g)),
                            button("Delete goal", () -> deleteGoal(g))
                    )
            );

            for (Work t : tasks) {
                CheckBox check = new CheckBox();
                check.setSelected(t.done);

                check.setOnAction(e -> {
                    t.done = check.isSelected();
                    t.completed = t.done ? LocalDate.now() : null;
                    save();
                    render();
                });

                Label title = wrapped(
                        t.title + "  ·  " + t.spent + " / " + t.estimate + " min"
                );

                HBox.setHgrow(title, Priority.ALWAYS);

                box.getChildren().add(
                        row(
                                check,
                                title,
                                button("Log time", () -> logDialog(t)),
                                button("Edit", () -> taskDialog(g, t)),
                                button("Delete", () -> deleteTask(t))
                        )
                );
            }

            content.getChildren().add(card(box));
        }
    }

    private void goalDialog(Goal g) {
        TextField title = new TextField(g == null ? "" : g.title);
        TextField why = new TextField(g == null ? "" : g.motivation);

        DatePicker deadline = new DatePicker(
                g == null ? LocalDate.now().plusDays(14) : g.deadline
        );

        ComboBox<String> difficulty = new ComboBox<>(
                FXCollections.observableArrayList(
                        "Beginner", "Intermediate", "Advanced"
                )
        );

        difficulty.setValue(g == null ? "Beginner" : g.difficulty);

        Spinner<Integer> priority = spin(1, 5, g == null ? 3 : g.priority);

        TextArea milestones = new TextArea();
        milestones.setPromptText(
                "Understand arrays | 60\n"
                        + "Practice 5 array problems | 90\n"
                        + "Review mistakes | 30"
        );
        milestones.setPrefRowCount(4);

        VBox fields = new VBox(
                10,
                wrapped("What do you want to achieve?"),
                title,
                wrapped("Why does it matter to you?"),
                why,
                wrapped("Deadline"),
                deadline,
                wrapped("Priority (5 = highest)"),
                priority,
                wrapped("Experience level"),
                difficulty
        );

        if (g == null) {
            fields.getChildren().addAll(
                    wrapped("Milestones: one per line, with estimated minutes after |"),
                    milestones,
                    button("Suggest editable milestones", () -> {
                        String name = title.getText().trim();

                        if (name.isBlank()) {
                            info("Enter your goal title first.");
                            return;
                        }

                        String low = name.toLowerCase(java.util.Locale.ROOT);

                        milestones.setText(
                                low.contains("dsa")
                                        ? "Understand arrays and complexity | 60\n"
                                        + "Solve five array problems | 120\n"
                                        + "Practice linked lists | 90\n"
                                        + "Review mistakes | 30"
                                        : low.contains("gate")
                                        ? "Review the syllabus and take a diagnostic | 60\n"
                                        + "Study the first topic | 120\n"
                                        + "Solve previous questions | 90\n"
                                        + "Review weak areas | 60"
                                        : "Define the outcome and gather resources | 30\n"
                                        + "Learn the foundations of " + name + " | 90\n"
                                        + "Practice with a small concrete exercise | 90\n"
                                        + "Review progress and next steps | 30"
                        );
                    }),
                    wrapped(
                            "These are editable Java templates, not an AI-generated syllabus. "
                                    + "Adjust effort to your experience level."
                    )
            );
        }

        form(g == null ? "Create a goal" : "Edit goal", fields, () -> {
            require(!title.getText().isBlank(), "Give your goal a name.");

            require(
                    deadline.getValue() != null
                            && !deadline.getValue().isBefore(LocalDate.now()),
                    "Choose today or a future deadline."
            );

            List<Work> added = new ArrayList<>();

            Goal target = g == null
                    ? new Goal(
                            title.getText().trim(),
                            why.getText().trim(),
                            deadline.getValue(),
                            priority.getValue(),
                            difficulty.getValue()
                    )
                    : g;

            if (g == null) {
                for (String line : milestones.getText().split("\\R")) {
                    if (line.isBlank()) continue;

                    String[] bits = line.split("\\|", -1);

                    require(
                            bits.length == 2 && !bits[0].isBlank(),
                            "Each milestone needs: title | minutes"
                    );

                    int n = Integer.parseInt(bits[1].trim());

                    require(
                            n > 0 && n <= 100000,
                            "Estimate must be 1–100000 minutes."
                    );

                    added.add(new Work(target.id, bits[0].trim(), n));
                }
            }

            target.title = title.getText().trim();
            target.motivation = why.getText().trim();
            target.deadline = deadline.getValue();
            target.priority = priority.getValue();
            target.difficulty = difficulty.getValue();

            if (g == null) {
                state.goals.add(target);
                state.tasks.addAll(added);
            }

            save();
            render();
        });
    }

    private void taskDialog(Goal g, Work t) {
        TextField title = new TextField(t == null ? "" : t.title);
        Spinner<Integer> estimate = spin(1, 100000, t == null ? 60 : t.estimate);

        form(
                "Milestone",
                new VBox(
                        12,
                        wrapped("Name the next concrete outcome"),
                        title,
                        wrapped("Total estimated minutes (including time already logged)"),
                        estimate
                ),
                () -> {
                    require(!title.getText().isBlank(), "Enter a milestone title.");

                    if (t == null) {
                        state.tasks.add(
                                new Work(g.id, title.getText().trim(), estimate.getValue())
                        );
                    } else {
                        t.title = title.getText().trim();
                        t.estimate = estimate.getValue();
                    }

                    save();
                    render();
                }
        );
    }

    private void deleteGoal(Goal g) {
        if (timerTask != null && timerTask.goalId.equals(g.id)) {
            info("End the active session first.");
            return;
        }

        if (confirm("Delete this goal, its milestones, schedule and time history?")) {
            Set<String> ids = new HashSet<>();

            state.tasks.stream()
                    .filter(t -> t.goalId.equals(g.id))
                    .forEach(t -> ids.add(t.id));

            state.tasks.removeIf(t -> ids.contains(t.id));
            state.slots.removeIf(s -> ids.contains(s.taskId));
            state.logs.removeIf(l -> ids.contains(l.taskId));
            state.goals.remove(g);

            save();
            render();
        }
    }

    private void deleteTask(Work t) {
        if (timerTask == t) {
            info("End the active session first.");
            return;
        }

        if (confirm("Delete this milestone and its schedule/time history?")) {
            state.tasks.remove(t);
            state.slots.removeIf(s -> s.taskId.equals(t.id));
            state.logs.removeIf(l -> l.taskId.equals(t.id));
            save();
            render();
        }
    }

    private void rebuild() {
        if (timerTask != null) {
            info("Finish the active session before rebuilding.");
            return;
        }

        if (state.tasks.isEmpty()) {
            info("Add a goal and at least one milestone first.");
            return;
        }

        if (!confirm(
                "Replace today's and future schedules using remaining effort? "
                        + "Past schedules and all logs will be kept."
        )) return;

        try {
            Planner.Result result = planner.build(state, LocalDate.now());
            state.slots = new ArrayList<>(result.slots());

            save();
            render();

            info(
                    result.warnings().isEmpty()
                            ? "Your plan is ready. Open Today & Calendar to see it."
                            : String.join("\n", result.warnings())
            );

        } catch (Exception e) {
            error("Could not build your plan", e);
        }
    }

    private Node agenda(LocalDate date) {
        VBox list = new VBox(10);

        List<Slot> slots = state.slots.stream()
                .filter(s -> s.date.equals(date))
                .sorted(Comparator.comparing(s -> s.start))
                .toList();

        if (slots.isEmpty()) {
            list.getChildren().add(
                    wrapped("No sessions planned for this day. "
                            + "Add milestones and build your plan.")
            );
        }

        for (Slot s : slots) {
            Work task = state.task(s.taskId);
            if (task == null) continue;

            Goal g = state.goal(task.goalId);

            Label text = wrapped(
                    s.start.format(time)
                            + "–"
                            + s.start.plusMinutes(s.minutes).format(time)
                            + "  ·  "
                            + g.title
                            + " / "
                            + task.title
                            + "  ·  "
                            + s.minutes
                            + " min"
                            + (task.done ? "  ✓ Complete" : "")
            );

            HBox.setHgrow(text, Priority.ALWAYS);

            list.getChildren().add(
                    row(text, button("Log", () -> logDialog(task)))
            );
        }

        return list;
    }

    private void calendar() {
        DatePicker day = new DatePicker(LocalDate.now());

        VBox agenda = new VBox(12);

        Runnable update = () -> {
            if (day.getValue() != null) {
                agenda.getChildren().setAll(agenda(day.getValue()));
            }
        };

        update.run();
        day.setOnAction(e -> update.run());

        content.getChildren().addAll(
                row(day, button("Rebuild My Plan", this::rebuild)),
                card(agenda),
                wrapped(
                        "Use the date picker to browse any day. "
                                + "A milestone is marked complete only when you explicitly finish it."
                )
        );
    }

    private void logDialog(Work t) {
        Spinner<Integer> minutes = spin(1, 1440, 25);
        DatePicker day = new DatePicker(LocalDate.now());

        CheckBox complete = new CheckBox("Mark milestone complete");
        complete.setSelected(t.done);

        form(
                "Log effort · " + t.title,
                new VBox(
                        12,
                        wrapped("Minutes actually spent"),
                        minutes,
                        wrapped("Study date"),
                        day,
                        complete
                ),
                () -> {
                    require(
                            day.getValue() != null
                                    && !day.getValue().isAfter(LocalDate.now()),
                            "Choose today or a past date."
                    );

                    log(t, day.getValue(), minutes.getValue());

                    t.done = complete.isSelected();
                    t.completed = t.done ? day.getValue() : null;

                    save();
                    render();
                }
        );
    }

    private void log(Work t, LocalDate date, int minutes) {
        t.spent += minutes;
        state.logs.add(new Log(t.id, date, minutes));
    }

    // ==================== FOCUS ROOM ====================

    private void focus() {
        ComboBox<Work> tasks = new ComboBox<>(
                FXCollections.observableArrayList(
                        state.tasks.stream().filter(t -> !t.done).toList()
                )
        );

        tasks.setPromptText("Choose a milestone");
        tasks.setMaxWidth(Double.MAX_VALUE);

        if (timerTask != null) tasks.setValue(timerTask);

        Label timerLabel = label(timerText(), "timer");

        Timeline display = new Timeline(
                new KeyFrame(
                        Duration.seconds(1),
                        e -> timerLabel.setText(timerText())
                )
        );

        display.setCycleCount(Timeline.INDEFINITE);
        display.play();

        timerLabel.sceneProperty().addListener((o, a, b) -> {
            if (b == null) display.stop();
        });

        content.getChildren().add(
                card(
                        wrapped("ONE THING AT A TIME"),
                        tasks,
                        timerLabel,
                        row(
                                button("Start / Resume", () -> {
                                    if (timerTask == null) {
                                        if (tasks.getValue() == null) {
                                            info("Choose a milestone first.");
                                            return;
                                        }

                                        timerTask = tasks.getValue();
                                        elapsedSeconds = 0;
                                    }

                                    if (!running) {
                                        sessionTargetSeconds =
                                                elapsedSeconds + state.sessionMinutes * 60L;

                                        tickNanos = System.nanoTime();
                                        running = true;
                                    }

                                    tasks.setDisable(true);
                                }),
                                button("Pause", () -> {
                                    updateElapsed();
                                    running = false;
                                }),
                                button("End & log session", () -> {
                                    endTimer();
                                    render();
                                }),
                                button("Discard", () -> {
                                    if (timerTask != null
                                            && confirm("Discard unlogged focus time?")) {
                                        running = false;
                                        timerTask = null;
                                        elapsedSeconds = 0;
                                        render();
                                    }
                                })
                        ),
                        wrapped(
                                "The timer measures time in this focus session. "
                                        + "It does not monitor other applications. "
                                        + "Partial minutes are rounded up when you end a session. "
                                        + "A session reminder appears at your preferred session length."
                        )
                )
        );

        content.getChildren().add(
                card(
                        wrapped(
                                "After the session, take a "
                                        + state.breakMinutes
                                        + "-minute break. Complete the milestone in Goals "
                                        + "when the outcome is finished."
                        )
                )
        );
    }

    private void updateElapsed() {
        if (running) {
            long now = System.nanoTime();
            long n = (now - tickNanos) / 1_000_000_000L;

            if (n > 0) {
                elapsedSeconds += n;
                tickNanos += n * 1_000_000_000L;
            }
        }
    }

    private String timerText() {
        return String.format(
                "%02d:%02d",
                elapsedSeconds / 60,
                elapsedSeconds % 60
        );
    }

    private void endTimer() {
        updateElapsed();
        running = false;

        if (timerTask != null && elapsedSeconds > 0) {
            int minutes = (int) ((elapsedSeconds + 59) / 60);
            log(timerTask, LocalDate.now(), minutes);
            save();
        }

        timerTask = null;
        elapsedSeconds = 0;
        clock.setText("Session saved. Take a breath.");
    }

    // ==================== HEARTBEAT ====================

    private void heartbeat() {
        if (state == null) return;

        updateElapsed();

        if (++saveTicks >= 60) {
            saveTicks = 0;
            if (screenTracker != null) save();
        }

        if (timerTask != null) {
            clock.setText(
                    (running ? "Focusing · " : "Paused · ")
                            + timerTask.title
                            + " · "
                            + timerText()
            );

            if (running && elapsedSeconds >= sessionTargetSeconds) {
                running = false;

                Platform.runLater(() -> info(
                        "Session complete. Take a break, then end and log or resume your session."
                ));
            }
        }

        if (++waterTicks >= state.waterMinutes * 60
                && state.waterMinutes > 0) {
            waterTicks = 0;
            notifyUser("Water break", "Time for a sip of water and a stretch.");
        }

        boolean changed = false;

        for (Reminder r : state.reminders) {
            if (!r.fired && !r.when.isAfter(LocalDateTime.now())) {
                r.fired = true;
                changed = true;
                notifyUser("Your reminder", r.text);
            }
        }

        if (changed) save();

        LocalDateTime now = LocalDateTime.now();

        for (Slot s : state.slots) {
            if (s.date.equals(now.toLocalDate())
                    && s.start.getHour() == now.getHour()
                    && s.start.getMinute() == now.getMinute()
                    && !s.id.equals(lastSlotReminder)) {

                Work t = state.task(s.taskId);

                if (t != null && !t.done) {
                    lastSlotReminder = s.id;
                    notifyUser(
                            "Planned session",
                            t.title + " · " + s.minutes + " min"
                    );
                }

                break;
            }
        }
    }

    // ==================== INSIGHTS ====================

    private void insights() {
        ComboBox<String> period = new ComboBox<>(
                FXCollections.observableArrayList(
                        "Daily (7 days)",
                        "Weekly (4 weeks)",
                        "Monthly (6 months)"
                )
        );

        period.setValue("Daily (7 days)");

        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();

        y.setLabel("Minutes");

        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setTitle("Planned effort / actual effort");
        chart.setAnimated(false);
        chart.setPrefHeight(350);

        Runnable update = () -> {
            XYChart.Series<String, Number> plan = new XYChart.Series<>();
            XYChart.Series<String, Number> actual = new XYChart.Series<>();

            plan.setName("Planned");
            actual.setName("Actual");

            int mode = period.getSelectionModel().getSelectedIndex();
            int count = mode == 0 ? 7 : mode == 1 ? 4 : 6;

            LocalDate today = LocalDate.now();

            for (int i = count - 1; i >= 0; i--) {
                LocalDate start;
                LocalDate end;
                String name;

                if (mode == 0) {
                    start = today.minusDays(i);
                    end = start;
                    name = start.format(
                            DateTimeFormatter.ofPattern("dd MMM")
                    );

                } else if (mode == 1) {
                    start = today.with(
                            java.time.temporal.TemporalAdjusters
                                    .previousOrSame(DayOfWeek.MONDAY)
                    ).minusWeeks(i);

                    end = start.plusDays(6);

                    name = start.format(
                            DateTimeFormatter.ofPattern("dd MMM")
                    );

                } else {
                    start = today.withDayOfMonth(1).minusMonths(i);
                    end = start.withDayOfMonth(start.lengthOfMonth());

                    name = start.format(
                            DateTimeFormatter.ofPattern("MMM yy")
                    );
                }

                // Final copies allow use inside stream lambdas.
                final LocalDate rangeStart = start;
                final LocalDate rangeEnd = end;

                int p = state.slots.stream()
                        .filter(s ->
                                !s.date.isBefore(rangeStart)
                                        && !s.date.isAfter(rangeEnd)
                        )
                        .mapToInt(s -> s.minutes)
                        .sum();

                int a = state.logs.stream()
                        .filter(l ->
                                !l.date.isBefore(rangeStart)
                                        && !l.date.isAfter(rangeEnd)
                        )
                        .mapToInt(l -> l.minutes)
                        .sum();

                plan.getData().add(new XYChart.Data<>(name, p));
                actual.getData().add(new XYChart.Data<>(name, a));
            }

            chart.getData().setAll(List.of(plan, actual));
        };

        update.run();
        period.setOnAction(e -> update.run());

        content.getChildren().addAll(
                period,
                card(chart),
                wrapped(
                        "Weekly/monthly planned totals include upcoming sessions "
                                + "within that period. Actual totals include only logged work."
                )
        );

        Planner.insights(state, LocalDate.now())
                .forEach(s -> content.getChildren().add(card(wrapped(s))));

        content.getChildren().add(
                button("Export time logs to CSV", this::export)
        );
    }

    // ==================== CHECK-IN ====================

    private void reflection() {
        LocalDate today = LocalDate.now();

        Reflection r = state.reflections.stream()
                .filter(a -> a.date.equals(today))
                .findFirst()
                .orElse(new Reflection());

        ComboBox<String> mood = new ComboBox<>(
                FXCollections.observableArrayList(
                        "Great", "Okay", "Tired", "Stressed", "Low"
                )
        );

        mood.setValue(r.mood);

        Spinner<Integer> energy = spin(1, 5, r.energy);
        Spinner<Integer> regret = spin(0, 5, r.regret);
        Spinner<Integer> screen = spin(0, 1440, r.screenMinutes);

        ComboBox<String> reason = new ComboBox<>(
                FXCollections.observableArrayList(
                        "None",
                        "Too much work",
                        "Low energy",
                        "Distractions",
                        "Unexpected commitments",
                        "Task unclear",
                        "Other"
                )
        );

        reason.setValue(r.reason.isEmpty() ? "None" : r.reason);

        TextArea note = new TextArea(r.note);
        note.setPromptText("What helped? What would make tomorrow easier?");
        note.setPrefRowCount(4);

        content.getChildren().add(
                card(
                        field("Mood", mood),
                        field("Energy (1 low – 5 high)", energy),
                        field("Regret / frustration (0–5)", regret),
                        field("Total screen minutes today · manual entry", screen),

                        button("Use captured computer minutes", () ->
                                screen.getValueFactory().setValue(
                                        Math.min(1440, capturedMinutes())
                                )
                        ),

                        field("Reason for missed tasks", reason),
                        note,

                        button("Save today's check-in", () -> {
                            r.mood = mood.getValue();
                            r.energy = energy.getValue();
                            r.regret = regret.getValue();
                            r.screenMinutes = screen.getValue();
                            r.reason = reason.getValue();
                            r.note = note.getText();

                            state.reflections.removeIf(
                                    a -> a.date.equals(today)
                            );

                            state.reflections.add(r);

                            if (save()) {
                                info(
                                        "Check-in saved. Your Insights page now uses this information."
                                );
                            }
                        })
                )
        );

        VBox history = new VBox(
                10,
                label("Recent check-ins", "heading")
        );

        state.reflections.stream()
                .sorted(Comparator.comparing(
                        (Reflection a) -> a.date
                ).reversed())
                .limit(7)
                .forEach(a -> history.getChildren().add(
                        wrapped(
                                a.date + " · " + a.mood
                                        + " · Energy " + a.energy
                                        + " · " + a.reason
                                        + "\n" + a.note
                        )
                ));

        content.getChildren().add(card(history));
    }

    private int capturedMinutes() {
        return state.screenSeconds.entrySet().stream()
                .filter(e -> e.getKey().startsWith(LocalDate.now() + "|"))
                .mapToInt(Map.Entry::getValue)
                .sum() / 60;
    }

    // ==================== SCREEN TIME ====================

    private void screenTime() {
        content.getChildren().add(
                card(
                        label(
                                "Active computer time today: "
                                        + capturedMinutes() + " min",
                                "heading"
                        ),
                        wrapped(captureStatus),
                        wrapped(
                                "Optional Windows capture samples the foreground process "
                                        + "every 5 seconds while this app stays open. "
                                        + "It ignores periods with at least 60 seconds of inactivity. "
                                        + "It records process names and approximate active time, "
                                        + "never window titles, keystrokes, URLs or content. "
                                        + "This cannot reconstruct earlier usage or phone time."
                        ),

                        row(
                                button("Enable Windows capture", () -> {
                                    if (!ScreenTracker.supported()) {
                                        info(
                                                "Automatic capture is available on Windows. "
                                                        + "Use manual screen-time entry in Check-in on this system."
                                        );
                                        return;
                                    }

                                    if (screenTracker != null) return;

                                    if (!confirm(
                                            "Enable foreground process-name and active-time capture "
                                                    + "until sign-out or app exit?"
                                    )) return;

                                    captureStatus =
                                            "Capture enabled. Totals update when this page is refreshed.";

                                    State captureState = state;

                                    screenTracker = new ScreenTracker(
                                            (name, seconds) ->
                                                    Platform.runLater(() -> {
                                                        if (state == captureState
                                                                && screenTracker != null) {
                                                            state.screenSeconds.merge(
                                                                    LocalDate.now() + "|" + name,
                                                                    seconds,
                                                                    Integer::sum
                                                            );
                                                        }
                                                    }),

                                            message -> Platform.runLater(() -> {
                                                if (state != captureState) return;

                                                captureStatus = message;

                                                if (screenTracker != null) {
                                                    screenTracker.close();
                                                    screenTracker = null;
                                                }

                                                status.setText(message);
                                            })
                                    );

                                    render();
                                }),

                                button("Stop capture", () -> {
                                    if (screenTracker != null) {
                                        screenTracker.close();
                                        screenTracker = null;
                                        captureStatus = "Capture stopped.";
                                        save();
                                        render();
                                    }
                                }),

                                button("Refresh totals", this::render)
                        )
                )
        );

        state.screenSeconds.entrySet().stream()
                .filter(e -> e.getKey().startsWith(LocalDate.now() + "|"))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(e -> content.getChildren().add(
                        card(
                                wrapped(
                                        e.getKey().substring(11)
                                                + " · "
                                                + e.getValue() / 60
                                                + " min "
                                                + e.getValue() % 60
                                                + " sec"
                                )
                        )
                ));

        content.getChildren().add(
                button("Clear captured screen history", () -> {
                    if (confirm("Delete all saved screen-capture history?")) {
                        state.screenSeconds.clear();
                        save();
                        render();
                    }
                })
        );
    }

    // ==================== REMINDERS ====================

    private void reminders() {
        content.getChildren().add(
                button("+ Add reminder / alarm", () -> {
                    TextField text = new TextField();

                    TextField at = new TextField(
                            LocalTime.now().plusMinutes(5).format(time)
                    );

                    DatePicker day = new DatePicker(LocalDate.now());

                    form(
                            "New reminder",
                            new VBox(
                                    12,
                                    wrapped("Message"),
                                    text,
                                    day,
                                    wrapped("Time (24-hour HH:mm)"),
                                    at
                            ),
                            () -> {
                                require(
                                        !text.getText().isBlank(),
                                        "Enter a message."
                                );

                                LocalDateTime when = LocalDateTime.of(
                                        day.getValue(),
                                        LocalTime.parse(at.getText().trim())
                                );

                                require(
                                        when.isAfter(LocalDateTime.now()),
                                        "Choose a future time."
                                );

                                state.reminders.add(
                                        new Reminder(text.getText().trim(), when)
                                );

                                save();
                                render();
                            }
                    );
                })
        );

        for (Reminder r : state.reminders) {
            content.getChildren().add(
                    card(
                            row(
                                    wrapped(
                                            r.when.format(
                                                    DateTimeFormatter.ofPattern(
                                                            "dd MMM yyyy HH:mm"
                                                    )
                                            )
                                                    + " · "
                                                    + r.text
                                                    + (r.fired
                                                    ? " · Delivered"
                                                    : " · Pending")
                                    ),

                                    button("Delete", () -> {
                                        state.reminders.remove(r);
                                        save();
                                        render();
                                    })
                            )
                    )
            );
        }

        content.getChildren().add(
                wrapped(
                        "Reminders and water alerts need the app to stay open. "
                                + "Overdue pending reminders appear when you next sign in. "
                                + "Water reminder interval is in Settings."
                )
        );
    }

    // ==================== SETTINGS ====================

    private void settings() {
        Spinner<Integer> daily = spin(15, 720, state.dailyMinutes);
        Spinner<Integer> session = spin(5, 120, state.sessionMinutes);
        Spinner<Integer> rest = spin(0, 60, state.breakMinutes);
        Spinner<Integer> water = spin(0, 240, state.waterMinutes);

        TextField start = new TextField(state.start.format(time));

        HBox days = new HBox(10);

        Map<DayOfWeek, CheckBox> choices = new LinkedHashMap<>();

        for (DayOfWeek d : DayOfWeek.values()) {
            CheckBox c = new CheckBox(d.name().substring(0, 3));
            c.setSelected(state.days.contains(d));

            choices.put(d, c);
            days.getChildren().add(c);
        }

        content.getChildren().add(
                card(
                        field("Daily time window in minutes (includes breaks)", daily),
                        field("Preferred session length in minutes", session),
                        field("Break length in minutes", rest),
                        field("Start time (24-hour HH:mm)", start),
                        wrapped("Available study days"),
                        days,
                        field("Water reminders every N minutes (0 disables)", water),

                        button("Save availability", () -> {
                            try {
                                LocalTime parsed =
                                        LocalTime.parse(start.getText().trim());

                                HashSet<DayOfWeek> chosen = new HashSet<>();

                                choices.forEach((d, c) -> {
                                    if (c.isSelected()) chosen.add(d);
                                });

                                require(
                                        !chosen.isEmpty(),
                                        "Choose at least one day."
                                );

                                require(
                                        parsed.toSecondOfDay() / 60
                                                + daily.getValue() <= 1440,
                                        "The time window must finish before midnight."
                                );

                                state.dailyMinutes = daily.getValue();
                                state.sessionMinutes = session.getValue();
                                state.breakMinutes = rest.getValue();
                                state.start = parsed;
                                state.days = chosen;
                                state.waterMinutes = water.getValue();

                                waterTicks = 0;

                                if (save()) {
                                    info(
                                            "Availability saved. Use Rebuild My Plan "
                                                    + "to apply it to your schedule."
                                    );
                                }

                            } catch (Exception e) {
                                error("Check your settings", e);
                            }
                        }),

                        wrapped(
                                "Planner: Java rule-based implementation. "
                                        + "Experience level is saved for context; "
                                        + "enter effort estimates that reflect your level. "
                                        + "No external AI service is configured. "
                                        + "All planning works offline."
                        )
                )
        );
    }

    // ==================== SAMPLE WORKSPACE ====================

    private void demo() {
        if (!state.goals.isEmpty()) {
            info("Sample data can be loaded only into an empty workspace.");
            return;
        }

        Goal a = new Goal(
                "Learn DSA",
                "Build confidence solving problems",
                LocalDate.now().plusDays(14),
                4,
                "Beginner"
        );

        Goal b = new Goal(
                "Prepare for GATE",
                "A steady start, one topic at a time",
                LocalDate.now().plusDays(21),
                3,
                "Beginner"
        );

        state.goals.addAll(List.of(a, b));

        state.tasks.addAll(
                List.of(
                        new Work(a.id, "Understand arrays and complexity", 60),
                        new Work(a.id, "Solve five array problems", 120),
                        new Work(a.id, "Revise linked lists", 90),
                        new Work(b.id, "Revise propositional logic", 90),
                        new Work(b.id, "Practice ten logic questions", 120)
                )
        );

        state.slots = new ArrayList<>(
                planner.build(state, LocalDate.now()).slots()
        );

        save();
        render();
    }

    // ==================== CSV EXPORT ====================

    private void export() {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName("FocusForge-time-logs.csv");

        java.io.File file = chooser.showSaveDialog(stage);

        if (file == null) return;

        StringBuilder csv = new StringBuilder(
                "Date,Goal,Milestone,Actual minutes\r\n"
        );

        for (Log l : state.logs) {
            Work t = state.task(l.taskId);
            if (t == null) continue;

            Goal goal = state.goal(t.goalId);
            if (goal == null) continue;

            csv.append(l.date)
                    .append(',')
                    .append(csv(goal.title))
                    .append(',')
                    .append(csv(t.title))
                    .append(',')
                    .append(l.minutes)
                    .append("\r\n");
        }

        try {
            Files.writeString(file.toPath(), csv);
            info("Time logs exported.");
        } catch (Exception e) {
            error("Export failed", e);
        }
    }

    private String csv(String s) {
        if (s.matches("^[=+@\\-].*")) s = "'" + s;

        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    // ==================== SHARED HELPERS ====================

    private boolean save() {
        try {
            store.save(user, state);
            status.setText("Saved · " + store.mode());
            return true;

        } catch (Exception e) {
            error(
                    "Changes could not be saved. Keep the app open and retry.",
                    e
            );
            return false;
        }
    }

    private Label label(String text, String style) {
        Label l = new Label(text);
        l.getStyleClass().add(style);
        return l;
    }

    private Label wrapped(String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        return l;
    }

    private VBox metric(String title, String value) {
        VBox b = card(
                label(title, "eyebrow"),
                label(value, "metric")
        );

        HBox.setHgrow(b, Priority.ALWAYS);
        b.setMaxWidth(Double.MAX_VALUE);

        return b;
    }

    private VBox card(Node... nodes) {
        VBox box = new VBox(14, nodes);
        box.getStyleClass().add("card");
        return box;
    }

    private HBox row(Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private VBox field(String text, Node input) {
        return new VBox(7, wrapped(text), input);
    }

    private Button button(String text, Runnable action) {
        Button b = new Button(text);
        b.setOnAction(e -> action.run());
        return b;
    }

    private Spinner<Integer> spin(int min, int max, int value) {
        Spinner<Integer> s = new Spinner<>(min, max, value);
        s.setEditable(false);
        return s;
    }

    private void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private void form(String title, VBox fields, Runnable submit) {
        Dialog<ButtonType> dialog = new Dialog<>();

        dialog.initOwner(stage);
        dialog.setTitle(title);

        dialog.getDialogPane().getButtonTypes().addAll(
                ButtonType.OK,
                ButtonType.CANCEL
        );

        fields.setPadding(new Insets(12));
        fields.setPrefWidth(480);

        ScrollPane scroll = new ScrollPane(fields);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(
                Math.min(600, fields.prefHeight(480))
        );

        dialog.getDialogPane().setContent(scroll);

        dialog.getDialogPane()
                .lookupButton(ButtonType.OK)
                .addEventFilter(
                        javafx.event.ActionEvent.ACTION,
                        e -> {
                            try {
                                submit.run();
                            } catch (Exception ex) {
                                e.consume();
                                error("Check the details", ex);
                            }
                        }
                );

        dialog.showAndWait();
    }

    private boolean confirm(String text) {
        Alert a = new Alert(
                Alert.AlertType.CONFIRMATION,
                text,
                ButtonType.OK,
                ButtonType.CANCEL
        );

        a.initOwner(stage);
        a.setHeaderText(null);

        return a.showAndWait().orElse(ButtonType.CANCEL)
                == ButtonType.OK;
    }

    private void info(String text) {
        Alert a = new Alert(
                Alert.AlertType.INFORMATION,
                text,
                ButtonType.OK
        );

        a.initOwner(stage);
        a.setHeaderText(null);
        a.showAndWait();
    }

    private void error(String text, Exception e) {
        Alert a = new Alert(
                Alert.AlertType.ERROR,
                e.getMessage() == null ? e.toString() : e.getMessage(),
                ButtonType.OK
        );

        a.initOwner(stage);
        a.setHeaderText(text);
        a.showAndWait();
    }

    private void notifyUser(String title, String text) {
        Platform.runLater(() -> {
            Alert a = new Alert(
                    Alert.AlertType.INFORMATION,
                    text,
                    ButtonType.OK
            );

            a.initOwner(stage);
            a.setTitle(title);
            a.setHeaderText(title);
            a.show();
        });
    }

    public static void main(String[] args) {
        launch(args);
    }
}
