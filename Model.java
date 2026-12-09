package com.focusforge;

import java.io.Serializable;
import java.time.*;
import java.util.*;

/** Small, readable domain objects. Minutes are integers throughout the app. */
public final class Model {
    private Model() {}
    public static String id() { return UUID.randomUUID().toString(); }
    public static class Goal implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id = Model.id(), title, motivation, difficulty;
        public LocalDate deadline;
        public int priority;
        public Goal(String title, String motivation, LocalDate deadline, int priority, String difficulty) {
            this.title=title; this.motivation=motivation; this.deadline=deadline;
            this.priority=priority; this.difficulty=difficulty;
        }
        public String toString() { return title; }
    }
    public static class Work implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id=Model.id(), goalId, title;
        public int estimate, spent;
        public boolean done;
        public LocalDate completed;
        public Work(String goalId, String title, int estimate) {
            this.goalId=goalId; this.title=title; this.estimate=estimate;
        }
        public int remaining() { return done ? 0 : Math.max(0,estimate-spent); }
        public String toString() { return title; }
    }
    public static class Slot implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id=Model.id(), taskId;
        public LocalDate date;
        public LocalTime start;
        public int minutes;
        public Slot(String taskId, LocalDate date, LocalTime start, int minutes) {
            this.taskId=taskId; this.date=date; this.start=start; this.minutes=minutes;
        }
    }
    public static class Log implements Serializable {
        private static final long serialVersionUID = 1L;
        public String taskId;
        public LocalDate date;
        public int minutes;
        public Log(String taskId, LocalDate date, int minutes) {this.taskId=taskId;this.date=date;this.minutes=minutes;}
    }
    public static class Reflection implements Serializable {
        private static final long serialVersionUID = 1L;
        public LocalDate date=LocalDate.now();
        public String mood="Okay", reason="", note="";
        public int energy=3, regret=0, screenMinutes=0;
    }
    public static class Reminder implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id=Model.id(), text;
        public LocalDateTime when;
        public boolean fired;
        public Reminder(String text, LocalDateTime when) {this.text=text;this.when=when;}
    }
    public static class State implements Serializable {
        private static final long serialVersionUID = 1L;
        public ArrayList<Goal> goals=new ArrayList<>();
        public ArrayList<Work> tasks=new ArrayList<>();
        public ArrayList<Slot> slots=new ArrayList<>();
        public ArrayList<Log> logs=new ArrayList<>();
        public ArrayList<Reflection> reflections=new ArrayList<>();
        public ArrayList<Reminder> reminders=new ArrayList<>();
        public HashMap<String,Integer> screenSeconds=new HashMap<>();
        public int dailyMinutes=120, sessionMinutes=25, breakMinutes=5, waterMinutes=60;
        public LocalTime start=LocalTime.of(17,0);
        public HashSet<DayOfWeek> days=new HashSet<>(EnumSet.allOf(DayOfWeek.class));
        public Goal goal(String id) {return goals.stream().filter(g->g.id.equals(id)).findFirst().orElse(null);}
        public Work task(String id) {return tasks.stream().filter(t->t.id.equals(id)).findFirst().orElse(null);}
        public int actual(LocalDate date) {return logs.stream().filter(l->l.date.equals(date)).mapToInt(l->l.minutes).sum();}
        public int planned(LocalDate date) {return slots.stream().filter(s->s.date.equals(date)).mapToInt(s->s.minutes).sum();}
        public int streak(LocalDate today) {
            LocalDate d=actual(today)>0?today:today.minusDays(1); int n=0;
            while(actual(d)>0){n++;d=d.minusDays(1);}return n;
        }
    }
}
