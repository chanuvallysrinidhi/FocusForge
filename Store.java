package com.focusforge;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.sql.*;
import java.util.*;
import static com.focusforge.Model.*;

/** Local files by default. Set FF_DB_URL, FF_DB_USER, FF_DB_PASSWORD for JDBC/MySQL. */
public final class Store implements AutoCloseable {
    private final Path root;
    private Connection db;
    public Store(Path root) throws Exception {
        this.root=root;Files.createDirectories(root);
        String url=System.getenv("FF_DB_URL");
        if(url!=null && !url.isBlank()) {
            db=DriverManager.getConnection(url,System.getenv("FF_DB_USER"),System.getenv("FF_DB_PASSWORD"));
            try(Statement s=db.createStatement()) {
                s.executeUpdate("CREATE TABLE IF NOT EXISTS ff_users (username VARCHAR(40) PRIMARY KEY, salt VARCHAR(100) NOT NULL, password_hash VARCHAR(100) NOT NULL)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS ff_state (username VARCHAR(40) PRIMARY KEY, payload LONGBLOB NOT NULL, FOREIGN KEY(username) REFERENCES ff_users(username))");
                for(String ddl:SCHEMA)s.executeUpdate(ddl);
            }
        }
    }
    public String mode(){return db==null?"Offline · local files":"MySQL · JDBC";}
    private void valid(String user) {
        if(!user.matches("[a-zA-Z0-9_]{3,40}"))throw new IllegalArgumentException("Username: 3–40 letters, numbers or underscores.");
    }
    private static String hash(char[] password,byte[] salt)throws Exception {
        PBEKeySpec spec=new PBEKeySpec(password,salt,210000,256);
        try{return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());}
        finally{spec.clearPassword();}
    }
    public void register(String user,char[] password)throws Exception {
        valid(user);if(password.length<8)throw new IllegalArgumentException("Use a password with at least 8 characters.");
        byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);
        String encoded=Base64.getEncoder().encodeToString(salt),h=hash(password,salt);
        if(db!=null) {
            try(PreparedStatement p=db.prepareStatement("INSERT INTO ff_users(username,salt,password_hash) VALUES(?,?,?)")){
                p.setString(1,user);p.setString(2,encoded);p.setString(3,h);p.executeUpdate();
            }
        } else {
            Path p=root.resolve(user+".account");
            if(Files.exists(p))throw new IllegalArgumentException("That username already exists.");
            Files.writeString(p,encoded+"\n"+h,StandardOpenOption.CREATE_NEW); restrict(p);
        }
    }
    public boolean login(String user,char[] password)throws Exception {
        valid(user);String salt=null,h=null;
        if(db!=null) {
            try(PreparedStatement p=db.prepareStatement("SELECT salt,password_hash FROM ff_users WHERE username=?")){
                p.setString(1,user);try(ResultSet r=p.executeQuery()){if(r.next()){salt=r.getString(1);h=r.getString(2);}}
            }
        }else {
            Path p=root.resolve(user+".account");if(Files.exists(p)){List<String> lines=Files.readAllLines(p);salt=lines.get(0);h=lines.get(1);}
        }
        return h!=null && MessageDigest.isEqual(h.getBytes(java.nio.charset.StandardCharsets.UTF_8),hash(password,Base64.getDecoder().decode(salt)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    static byte[] encode(State state)throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ObjectOutputStream o=new ObjectOutputStream(bytes)){o.writeObject(state);}return bytes.toByteArray();
    }
    static State decode(byte[] bytes)throws Exception {
        try(ObjectInputStream in=new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            in.setObjectInputFilter(info->{
                if(info.depth()>40 || info.references()>200000 || info.streamBytes()>20000000 || info.arrayLength()>200000)return ObjectInputFilter.Status.REJECTED;
                Class<?> c=info.serialClass();if(c==null)return ObjectInputFilter.Status.UNDECIDED;
                while(c.isArray())c=c.getComponentType();
                String n=c.getName();return c.isPrimitive() || n.startsWith("com.focusforge.Model$") || n.startsWith("java.time.") || n.startsWith("java.util.") || n.startsWith("java.lang.")?ObjectInputFilter.Status.ALLOWED:ObjectInputFilter.Status.REJECTED;
            });
            return (State)in.readObject();
        }
    }
    public State load(String user)throws Exception {
        valid(user);byte[] bytes=null;
        if(db!=null){try(PreparedStatement p=db.prepareStatement("SELECT payload FROM ff_state WHERE username=?")){p.setString(1,user);try(ResultSet r=p.executeQuery()){if(r.next())bytes=r.getBytes(1);}}}
        else {Path p=root.resolve(user+".data");if(Files.exists(p))bytes=Files.readAllBytes(p);}
        State state=bytes==null?new State():decode(bytes);
        if(db!=null && bytes!=null)loadTables(user,state);
        return state;
    }
    public void save(String user,State state)throws Exception {
        valid(user);byte[] bytes=encode(state);
        if(db!=null){
            db.setAutoCommit(false);
            try {
                // The metadata snapshot contains settings only. Domain records live in tables.
                State settings=new State();settings.dailyMinutes=state.dailyMinutes;settings.sessionMinutes=state.sessionMinutes;
                settings.breakMinutes=state.breakMinutes;settings.waterMinutes=state.waterMinutes;settings.start=state.start;settings.days=state.days;settings.screenSeconds=state.screenSeconds;
                byte[] config=encode(settings);
                try(PreparedStatement p=db.prepareStatement("INSERT INTO ff_state(username,payload) VALUES(?,?) ON DUPLICATE KEY UPDATE payload=?")){
                    p.setString(1,user);p.setBytes(2,config);p.setBytes(3,config);p.executeUpdate();
                }
                saveTables(user,state);db.commit();
            }catch(Exception e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
        }
        else {
            Path target=root.resolve(user+".data"),temp=Files.createTempFile(root,user,".tmp");
            try{Files.write(temp,bytes);restrict(temp);if(Files.exists(target))Files.copy(target,root.resolve(user+".backup"),StandardCopyOption.REPLACE_EXISTING);
                try{Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
                catch(AtomicMoveNotSupportedException e){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
            }finally{Files.deleteIfExists(temp);}
        }
    }
    static final String[] SCHEMA={
        "CREATE TABLE IF NOT EXISTS ff_goals (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, title TEXT NOT NULL, motivation TEXT, deadline DATE NOT NULL, priority INT NOT NULL, difficulty VARCHAR(30), FOREIGN KEY(username) REFERENCES ff_users(username))",
        "CREATE TABLE IF NOT EXISTS ff_tasks (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, goal_id VARCHAR(36) NOT NULL, title TEXT NOT NULL, estimate INT, spent INT, done BOOLEAN, completed DATE, FOREIGN KEY(goal_id) REFERENCES ff_goals(id), FOREIGN KEY(username) REFERENCES ff_users(username))",
        "CREATE TABLE IF NOT EXISTS ff_schedules (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, task_id VARCHAR(36) NOT NULL, study_date DATE, start_time TIME, minutes INT, FOREIGN KEY(task_id) REFERENCES ff_tasks(id), FOREIGN KEY(username) REFERENCES ff_users(username))",
        "CREATE TABLE IF NOT EXISTS ff_time_logs (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(40) NOT NULL, task_id VARCHAR(36) NOT NULL, study_date DATE, minutes INT, FOREIGN KEY(task_id) REFERENCES ff_tasks(id), FOREIGN KEY(username) REFERENCES ff_users(username))",
        "CREATE TABLE IF NOT EXISTS ff_reflections (username VARCHAR(40) NOT NULL, study_date DATE NOT NULL, mood VARCHAR(30), energy INT, regret INT, screen_minutes INT, reason TEXT, note TEXT, PRIMARY KEY(username,study_date), FOREIGN KEY(username) REFERENCES ff_users(username))",
        "CREATE TABLE IF NOT EXISTS ff_reminders (id VARCHAR(36) PRIMARY KEY, username VARCHAR(40) NOT NULL, message TEXT, due_at DATETIME, fired BOOLEAN, FOREIGN KEY(username) REFERENCES ff_users(username))"
    };
    private void exec(String sql,Object...values)throws SQLException {
        try(PreparedStatement p=db.prepareStatement(sql)){for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);p.executeUpdate();}
    }
    private void saveTables(String user,State s)throws SQLException {
        for(String table:List.of("ff_time_logs","ff_schedules","ff_tasks","ff_goals","ff_reflections","ff_reminders"))exec("DELETE FROM "+table+" WHERE username=?",user);
        for(Goal g:s.goals)exec("INSERT INTO ff_goals VALUES(?,?,?,?,?,?,?)",g.id,user,g.title,g.motivation,java.sql.Date.valueOf(g.deadline),g.priority,g.difficulty);
        for(Work t:s.tasks)exec("INSERT INTO ff_tasks VALUES(?,?,?,?,?,?,?,?)",t.id,user,t.goalId,t.title,t.estimate,t.spent,t.done,t.completed==null?null:java.sql.Date.valueOf(t.completed));
        for(Slot slot:s.slots)exec("INSERT INTO ff_schedules VALUES(?,?,?,?,?,?)",slot.id,user,slot.taskId,java.sql.Date.valueOf(slot.date),java.sql.Time.valueOf(slot.start),slot.minutes);
        for(Log l:s.logs)exec("INSERT INTO ff_time_logs(username,task_id,study_date,minutes) VALUES(?,?,?,?)",user,l.taskId,java.sql.Date.valueOf(l.date),l.minutes);
        for(Reflection r:s.reflections)exec("INSERT INTO ff_reflections VALUES(?,?,?,?,?,?,?,?)",user,java.sql.Date.valueOf(r.date),r.mood,r.energy,r.regret,r.screenMinutes,r.reason,r.note);
        for(Reminder r:s.reminders)exec("INSERT INTO ff_reminders VALUES(?,?,?,?,?)",r.id,user,r.text,java.sql.Timestamp.valueOf(r.when),r.fired);
    }
    @FunctionalInterface private interface RowReader {void read(ResultSet r)throws Exception;}
    private void rows(String table,String user,RowReader reader)throws Exception {
        try(PreparedStatement p=db.prepareStatement("SELECT * FROM "+table+" WHERE username=?")){
            p.setString(1,user);try(ResultSet r=p.executeQuery()){while(r.next())reader.read(r);}
        }
    }
    private void loadTables(String user,State s)throws Exception {
        rows("ff_goals",user,r->{Goal g=new Goal(r.getString("title"),r.getString("motivation"),r.getDate("deadline").toLocalDate(),r.getInt("priority"),r.getString("difficulty"));g.id=r.getString("id");s.goals.add(g);});
        rows("ff_tasks",user,r->{Work t=new Work(r.getString("goal_id"),r.getString("title"),r.getInt("estimate"));t.id=r.getString("id");t.spent=r.getInt("spent");t.done=r.getBoolean("done");java.sql.Date d=r.getDate("completed");t.completed=d==null?null:d.toLocalDate();s.tasks.add(t);});
        rows("ff_schedules",user,r->{Slot slot=new Slot(r.getString("task_id"),r.getDate("study_date").toLocalDate(),r.getTime("start_time").toLocalTime(),r.getInt("minutes"));slot.id=r.getString("id");s.slots.add(slot);});
        rows("ff_time_logs",user,r->s.logs.add(new Log(r.getString("task_id"),r.getDate("study_date").toLocalDate(),r.getInt("minutes"))));
        rows("ff_reflections",user,r->{Reflection f=new Reflection();f.date=r.getDate("study_date").toLocalDate();f.mood=r.getString("mood");f.energy=r.getInt("energy");f.regret=r.getInt("regret");f.screenMinutes=r.getInt("screen_minutes");f.reason=r.getString("reason");f.note=r.getString("note");s.reflections.add(f);});
        rows("ff_reminders",user,r->{Reminder f=new Reminder(r.getString("message"),r.getTimestamp("due_at").toLocalDateTime());f.id=r.getString("id");f.fired=r.getBoolean("fired");s.reminders.add(f);});
    }
    private void restrict(Path p)throws IOException {try{Files.setPosixFilePermissions(p,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException ignored){}}
    public void close()throws SQLException{if(db!=null)db.close();}
}
