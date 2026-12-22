package ru.mcapex.diagnostics;
import java.nio.file.*;
import java.util.*;

public final class BoundsCheck {
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    public static void main(String[] args)throws Exception {
        Path dir=Files.createTempDirectory("apex-diag-bounds-");
        try {
            for(int i=0;i<9;i++){
                Path p=dir.resolve("flight-10000000000"+i+"-0.jsonl");
                try(java.io.RandomAccessFile f=new java.io.RandomAccessFile(p.toFile(),"rw")){f.setLength(RotatingLog.FILE_BYTES);}
            }
            RotatingLog log=new RotatingLog(dir);
            char[] chars=new char[256*1024];Arrays.fill(chars,'x');
            for(int i=0;i<40;i++)log.offer(CombatDiagnostics.row("type","bounds","body",new String(chars),"n",i));
            log.close();
            List<Path> files=new ArrayList<>();try(var stream=Files.list(dir)){stream.forEach(files::add);}
            check(files.size()<=8,"file limit");
            long total=0;for(Path p:files){long n=Files.size(p);check(n<=RotatingLog.FILE_BYTES,"per-file limit");total+=n;}
            check(total<=64L*1024*1024,"64 MiB disk budget");
            check(log.errors.get()==0&&log.dropped.get()==0&&log.written.get()==40,"writer flushed without loss");
            check(CombatDiagnostics.outcome(true,true,true,20,20,null,1).equals("bukkit_damage_cancelled"),"cancel classification");
            check(CombatDiagnostics.outcome(true,false,false,20,20,"EntityLiving:no_damage_window",1).equals("EntityLiving:no_damage_window"),"confirmed gate");
            check(CombatDiagnostics.outcome(true,false,true,20,19,null,1).equals("health_decreased"),"health classification");
            check(CombatDiagnostics.outcome(false,false,false,20,20,null,Double.POSITIVE_INFINITY).equals("core_reach_or_visibility_gate"),"reach gate");
            check(CombatDiagnostics.outcome(true,false,false,20,20,null,1).endsWith("_unresolved"),"unresolved not called a lost valid hit");
            System.out.println("BOUNDS_PASS rotation, 64 MiB budget, async drain, outcome classifications");
        } finally {try(var stream=Files.list(dir)){for(Path p:(Iterable<Path>)stream::iterator)Files.deleteIfExists(p);}Files.delete(dir);}
    }
}
