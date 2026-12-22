package ru.mcapex.tiertests;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;
public final class ApexTierTests extends JavaPlugin {
    private Object guard,previous;
    private final UUID marker=UUID.randomUUID();
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        try{
            Class<?> type=Class.forName("ru.mcapex.tiertests.TabGuard");
            if(guard==null){Constructor<?> constructor=type.getDeclaredConstructor(ApexTierTests.class);constructor.setAccessible(true);guard=constructor.newInstance(this);}
            Method bind=type.getDeclaredMethod("bind");bind.setAccessible(true);
            if(!Boolean.TRUE.equals(bind.invoke(guard)))throw new AssertionError("binding failed");
            Field manager=type.getDeclaredField("nameTags"),paused=type.getDeclaredField("paused");manager.setAccessible(true);paused.setAccessible(true);
            @SuppressWarnings("unchecked") Set<UUID> set=(Set<UUID>)paused.get(guard);
            Object current=manager.get(guard);
            if(args[0].equals("initial")){previous=current;set.add(marker);}
            else if(args[0].equals("reloaded")){
                if(previous==current)throw new AssertionError("disabled manager reused after TAB reload");
                if(!set.isEmpty())throw new AssertionError("paused state from old manager retained");
                previous=current;set.add(marker);
                bind.invoke(guard);
                if(manager.get(guard)!=current||!set.contains(marker))throw new AssertionError("stable binding reset active state");
            }
            getLogger().info("TABGUARD_PASS "+args[0]);
        }catch(Throwable error){getLogger().severe("TABGUARD_FAIL "+error);}
        return true;
    }
}
