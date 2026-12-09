package com.focusforge;

import java.time.*;
import java.util.*;
import static com.focusforge.Model.*;

/** A planner is replaceable; the shipped implementation works without an AI service. */
public interface Planner {
    record Result(List<Slot> slots, List<String> warnings) {}
    Result build(State state, LocalDate today);

    class RuleBased implements Planner {
        private final Clock clock;
        public RuleBased(){this(Clock.systemDefaultZone());}
        public RuleBased(Clock clock){this.clock=clock;}
        public Result build(State s, LocalDate today) {
            if(s.dailyMinutes<1 || s.sessionMinutes<1 || s.breakMinutes<0 || s.days.isEmpty())
                throw new IllegalArgumentException("Set positive availability and select at least one study day.");
            List<Work> pending=s.tasks.stream().filter(t->!t.done && t.remaining()>0)
                .sorted(Comparator.comparing((Work t)->s.goal(t.goalId).deadline)
                .thenComparing(t->-s.goal(t.goalId).priority)).toList();
            Map<String,Integer> remaining=new HashMap<>();
            pending.forEach(t->remaining.put(t.id,t.remaining()));
            List<Slot> out=new ArrayList<>(); List<String> warnings=new ArrayList<>();
            // Historic slots stay available for an honest planned-versus-actual comparison.
            out.addAll(s.slots.stream().filter(x->x.date.isBefore(today)).toList());
            LocalDate end=s.goals.stream().map(g->g.deadline).max(LocalDate::compareTo).orElse(today);
            end=end.isAfter(today.plusDays(730))?today.plusDays(730):end;
            for(LocalDate day=today;!day.isAfter(end);day=day.plusDays(1)) {
                if(!s.days.contains(day.getDayOfWeek())) continue;
                int elapsed=0;
                // Already logged work uses today's availability when rebuilding.
                int used=day.equals(today)?s.actual(today):0;
                if(day.equals(LocalDate.now(clock))) {
                    LocalTime now=LocalTime.now(clock);
                    int passed=(now.toSecondOfDay()+59)/60-s.start.toSecondOfDay()/60;
                    used=Math.max(used,Math.max(0,passed));
                }
                int budget=s.dailyMinutes-used;
                if(budget<=0) continue;
                for(Work task:pending) {
                    Goal g=s.goal(task.goalId);
                    if(day.isAfter(g.deadline)) continue;
                    while(remaining.get(task.id)>0 && elapsed<budget) {
                        int minutes=Math.min(s.sessionMinutes,Math.min(remaining.get(task.id),budget-elapsed));
                        int offset=used+elapsed;
                        if(s.start.toSecondOfDay()/60+offset+minutes>24*60) break;
                        out.add(new Slot(task.id,day,s.start.plusMinutes(offset),minutes));
                        remaining.put(task.id,remaining.get(task.id)-minutes);
                        elapsed+=minutes;
                        if(elapsed<budget) elapsed=Math.min(budget,elapsed+s.breakMinutes);
                    }
                }
            }
            for(Work task:pending) if(remaining.get(task.id)>0)
                warnings.add(s.goal(task.goalId).title+" / "+task.title+": "+remaining.get(task.id)+" min cannot fit before the deadline.");
            for(Work task:s.tasks) if(!task.done && task.remaining()==0)
                warnings.add(task.title+": estimate reached; complete it or increase its estimate.");
            if(s.goals.stream().anyMatch(g->g.deadline.isAfter(today.plusDays(730))))
                warnings.add("Planning preview is limited to the next two years.");
            return new Result(out,warnings);
        }
    }
    static List<String> insights(State s, LocalDate today) {
        List<String> out=new ArrayList<>();
        int planned=0,actual=0,active=0;
        for(int i=1;i<=7;i++){LocalDate d=today.minusDays(i);planned+=s.planned(d);actual+=s.actual(d);if(s.actual(d)>0)active++;}
        out.add("You studied on "+active+" of the previous 7 completed days, logging "+actual+" minutes against "+planned+" planned minutes.");
        if(planned>0 && actual<planned*0.6)out.add("Your recent workload may be too high. Reduce daily availability or split large milestones, then rebuild your plan.");
        if(s.tasks.stream().anyMatch(t->!t.done && s.goal(t.goalId).deadline.isBefore(today)))
            out.add("An unfinished goal is past its deadline. Extend its deadline before rebuilding.");
        s.reflections.stream().filter(r->!r.date.isBefore(today.minusDays(6))).reduce((a,b)->b).ifPresent(r->{
            if(r.energy<=2)out.add("Your latest energy check was low. Try shorter sessions and leave room for breaks.");
            if(r.screenMinutes>180)out.add("You reported more than three hours of screen time. Consider a device-free break before the next session.");
        });
        if(s.logs.isEmpty())out.add("Start with one 25-minute session. Recommendations become more useful as you log real work.");
        out.add("Current consistency streak: "+s.streak(today)+" day(s). Logged minutes are effort, not proof of task completion.");
        return out;
    }
}
