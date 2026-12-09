package com.focusforge;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static com.focusforge.Model.*;

/** Run with java -ea. No test framework or network is needed. */
public class CoreTest {
    private static int checks;
    static void check(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
    static State sample(LocalDate day){
        State s=new State();s.dailyMinutes=60;s.sessionMinutes=25;s.breakMinutes=5;
        Goal g=new Goal("DSA","Practice",day.plusDays(3),5,"Beginner");s.goals.add(g);s.tasks.add(new Work(g.id,"Arrays",100));return s;
    }
    public static void main(String[] args)throws Exception {
        if(System.getenv("FF_DB_URL")!=null && !System.getenv("FF_DB_URL").isBlank())throw new IllegalArgumentException("Unset FF_DB_URL before running local-only tests.");
        LocalDate today=LocalDate.of(2026,10,25);Planner planner=new Planner.RuleBased(Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC));State s=sample(today);
        Planner.Result result=planner.build(s,today);
        check(result.warnings().isEmpty(),"work fits");
        check(result.slots().stream().mapToInt(x->x.minutes).sum()==100,"all effort allocated");
        for(LocalDate d=today;!d.isAfter(today.plusDays(3));d=d.plusDays(1)){
            LocalDate date=d;List<Slot> slots=result.slots().stream().filter(x->x.date.equals(date)).toList();
            for(int i=0;i<slots.size();i++){
                Slot x=slots.get(i);check(x.minutes<=25,"session cap");
                check(!x.start.plusMinutes(x.minutes).isAfter(s.start.plusMinutes(60)),"daily window");
                if(i>0){Slot prev=slots.get(i-1);check(!x.start.isBefore(prev.start.plusMinutes(prev.minutes+5)),"break respected");}
            }
        }
        s.days.clear();s.days.add(DayOfWeek.MONDAY);result=planner.build(s,today);
        check(result.slots().stream().allMatch(x->x.date.getDayOfWeek()==DayOfWeek.MONDAY),"available days only");
        check(!result.warnings().isEmpty(),"capacity warning");
        s=sample(today);s.tasks.get(0).spent=70;s.logs.add(new Log(s.tasks.get(0).id,today,70));result=planner.build(s,today);
        check(result.slots().stream().noneMatch(x->x.date.equals(today)),"logged work consumes today's capacity");
        check(result.slots().stream().mapToInt(x->x.minutes).sum()==30,"only remaining work allocated");
        Slot past=new Slot(s.tasks.get(0).id,today.minusDays(1),LocalTime.NOON,25);s.slots.add(past);result=planner.build(s,today);
        check(result.slots().contains(past),"historic plan preserved");
        s.tasks.get(0).done=true;check(planner.build(s,today).slots().size()==1,"completed tasks excluded");
        s=sample(today);s.goals.get(0).deadline=today.minusDays(1);result=planner.build(s,today);
        check(result.slots().isEmpty() && !result.warnings().isEmpty(),"expired deadlines flagged");
        s=sample(today);s.start=LocalTime.of(23,50);result=planner.build(s,today);
        check(result.slots().stream().allMatch(x->x.start.toSecondOfDay()/60+x.minutes<=1440),"no crossing midnight");
        s=sample(today);
        Planner evening=new Planner.RuleBased(Clock.fixed(today.atTime(22,0).toInstant(ZoneOffset.UTC),ZoneOffset.UTC));
        check(evening.build(s,today).slots().stream().noneMatch(x->x.date.equals(today)),"do not schedule in the past");
        s=sample(today);s.tasks.get(0).spent=100;check(!planner.build(s,today).warnings().isEmpty(),"estimate exhausted without completion");
        s=sample(today);s.logs.add(new Log(s.tasks.get(0).id,today.minusDays(1),10));s.logs.add(new Log(s.tasks.get(0).id,today.minusDays(2),10));check(s.streak(today)==2,"yesterday streak still alive");
        s.logs.add(new Log(s.tasks.get(0).id,today,10));check(s.streak(today)==3,"today extends streak");
        s.reflections.add(new Reflection());check(Store.decode(Store.encode(s)).goals.get(0).title.equals("DSA"),"snapshot round trip");
        Path dir=Files.createTempDirectory("focusforge-test-");
        try(Store store=new Store(dir)){
            store.register("student","goodPassword".toCharArray());
            check(store.login("student","goodPassword".toCharArray()),"valid login");check(!store.login("student","badPassword".toCharArray()),"reject bad password");
            try{store.register("student","goodPassword".toCharArray());throw new AssertionError("duplicate account accepted");}catch(java.nio.file.FileAlreadyExistsException|IllegalArgumentException expected){checks++;}
            try{store.register("../bad","goodPassword".toCharArray());throw new AssertionError("path traversal accepted");}catch(IllegalArgumentException expected){checks++;}
            store.save("student",s);State loaded=store.load("student");check(loaded.logs.size()==3 && loaded.reflections.size()==1,"saved state round trip");
            store.save("student",s);check(Files.exists(dir.resolve("student.backup")),"backup retained");
            Files.writeString(dir.resolve("student.data"),"broken");try{store.load("student");throw new AssertionError("corrupt data silently reset");}catch(java.io.IOException expected){checks++;}
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("PASS: "+checks+" core checks");
    }
}
