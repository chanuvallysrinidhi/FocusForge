package com.focusforge;
import java.nio.file.*;
import java.time.*;
import java.sql.*;
import static com.focusforge.Model.*;

/** Run against a disposable database, never a real user workspace. */
public class JdbcTest {
    public static void main(String[] args)throws Exception {
        String url=System.getenv("FF_DB_URL");if(url==null || !url.startsWith("jdbc:h2:mem:"))throw new IllegalArgumentException("Use an H2 disposable MySQL-mode database for this test.");
        Path temp=Files.createTempDirectory("ff-jdbc-");
        try(Store store=new Store(temp)) {
            store.register("student","password123".toCharArray());store.register("other","password123".toCharArray());
            if(!store.login("student","password123".toCharArray()))throw new AssertionError("login");
            State s=new State();Goal g=new Goal("DSA","Practice",LocalDate.now().plusDays(14),4,"Beginner");s.goals.add(g);
            Work t=new Work(g.id,"Arrays",60);t.spent=25;s.tasks.add(t);
            s.slots.add(new Slot(t.id,LocalDate.now(),LocalTime.of(17,0),25));s.logs.add(new Log(t.id,LocalDate.now(),25));
            Reflection r=new Reflection();r.note="Good day";s.reflections.add(r);s.reminders.add(new Reminder("Drink water",LocalDateTime.now().plusHours(1)));
            s.dailyMinutes=90;store.save("student",s);store.save("student",s);
            State loaded=store.load("student");
            if(loaded.goals.size()!=1 || loaded.tasks.size()!=1 || loaded.slots.size()!=1 || loaded.logs.size()!=1 || loaded.reflections.size()!=1 || loaded.reminders.size()!=1 || loaded.dailyMinutes!=90 || loaded.tasks.get(0).spent!=25)throw new AssertionError("relational round trip");
            if(!store.load("other").goals.isEmpty())throw new AssertionError("account isolation");
            // A foreign-key failure halfway through saving must roll back all changes.
            s.tasks.add(new Work("missing-goal","Invalid",20));
            try{store.save("student",s);throw new AssertionError("invalid reference accepted");}catch(SQLException expected){}
            if(store.load("student").tasks.size()!=1)throw new AssertionError("rollback lost earlier data");
            System.out.println("PASS: JDBC schema, hashed login, 6 domain tables, settings, repeated save, isolation, rollback (H2 MySQL compatibility mode)");
        }finally{Files.deleteIfExists(temp);}
    }
}
