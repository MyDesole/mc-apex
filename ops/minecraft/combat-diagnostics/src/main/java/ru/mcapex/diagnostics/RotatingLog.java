package ru.mcapex.diagnostics;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** A full queue drops telemetry, never blocks the gameplay thread. At most eight 8 MiB files. */
final class RotatingLog implements AutoCloseable {
    private final Path directory;
    private final ArrayBlockingQueue<Map<String,Object>> queue=new ArrayBlockingQueue<>(4096);
    final AtomicLong dropped=new AtomicLong(),written=new AtomicLong(),errors=new AtomicLong();
    private final Thread worker;
    private volatile boolean running=true;
    private BufferedWriter output;
    private long bytes;
    private int sequence;
    static final long FILE_BYTES=8L*1024*1024;
    RotatingLog(Path directory)throws IOException {
        this.directory=directory;Files.createDirectories(directory);prune();
        worker=new Thread(this::run,"ApexCombatDiagnostics-writer");worker.setDaemon(true);worker.start();
    }
    void offer(Map<String,Object> row){if(!queue.offer(row))dropped.incrementAndGet();}
    int queued(){return queue.size();}
    private void run(){
        Gson gson=new Gson();
        while(running||!queue.isEmpty()){
            try{
                Map<String,Object> row=queue.poll(250,TimeUnit.MILLISECONDS);
                if(row==null){if(output!=null)output.flush();continue;}
                String line=gson.toJson(row)+"\n";
                byte[] encoded=line.getBytes(StandardCharsets.UTF_8);
                if(output==null||bytes+encoded.length>FILE_BYTES)rotate();
                output.write(line);bytes+=encoded.length;written.incrementAndGet();
            }catch(InterruptedException ignored){}catch(Exception error){errors.incrementAndGet();closeOutput();}
        }
        closeOutput();
    }
    private void rotate()throws IOException {
        closeOutput();
        Path file=directory.resolve("flight-"+System.currentTimeMillis()+"-"+(sequence++)+".jsonl");
        output=Files.newBufferedWriter(file,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
        bytes=0;prune();
    }
    private void prune()throws IOException {
        List<Path> files=new ArrayList<>();
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(directory,"flight-*.jsonl")){for(Path p:entries)files.add(p);}
        files.sort(Comparator.comparing(p->p.getFileName().toString()));
        long old=System.currentTimeMillis()-7L*86400000;
        for(int i=0;i<files.size();i++)if(i<files.size()-8||Files.getLastModifiedTime(files.get(i)).toMillis()<old)Files.deleteIfExists(files.get(i));
    }
    private void closeOutput(){if(output!=null)try{output.close();}catch(IOException ignored){}output=null;}
    public void close(){
        running=false;worker.interrupt();
        try{worker.join(5000);}catch(InterruptedException error){Thread.currentThread().interrupt();}
    }
}
