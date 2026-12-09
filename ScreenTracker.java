package com.focusforge;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Opt-in Windows foreground sampling. Never reads titles, keystrokes or page contents. */
public final class ScreenTracker implements AutoCloseable {
    private volatile Process process;
    private volatile boolean closed;
    public static boolean supported(){return System.getProperty("os.name").toLowerCase().contains("win");}
    public ScreenTracker(BiConsumer<String,Integer> sample,Consumer<String> failure) {
        Thread worker=new Thread(()->{
            try {
                String script=new String(ScreenTracker.class.getResourceAsStream("/screen-tracker.ps1").readAllBytes(),StandardCharsets.UTF_8);
                process=new ProcessBuilder("powershell.exe","-NoProfile","-NonInteractive","-Command",script).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                if(closed){process.destroyForcibly();return;}
                try(BufferedReader lines=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                    String line;while(!closed && (line=lines.readLine())!=null){
                        String[] parts=line.split("\\|",-1);if(parts.length==2 && parts[1].equals("active"))sample.accept(parts[0],5);
                    }
                }
                if(!closed)failure.accept("Screen capture stopped. Windows may have blocked PowerShell. Manual entry is still available.");
            }catch(Exception e){if(!closed)failure.accept("Screen capture unavailable: "+e.getMessage());}
        },"focusforge-screen-tracker");worker.setDaemon(true);worker.start();
    }
    public void close(){closed=true;Process p=process;if(p!=null)p.destroyForcibly();}
}
