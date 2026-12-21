package ru.mcapex.tiertests;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Optional statistics observer; never changes the run, its outcome or player permissions. */
final class StatsBridge {
    private static final java.util.Map<Object,String> attempts=new java.util.WeakHashMap<>();
    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    static void outcome(Object bridge, Object session, String outcome, long value) {
        try {
            Plugin sink = Bukkit.getPluginManager().getPlugin("ApexStatsSync");
            if (sink == null || !sink.isEnabled()) return;
            Method ranked = bridge.getClass().getDeclaredMethod("ranked", session.getClass());
            ranked.setAccessible(true);
            if (!Boolean.TRUE.equals(ranked.invoke(bridge, session))) return;
            org.bukkit.entity.Player player = (org.bukkit.entity.Player) field(session, "p");
            String map = (String) field(field(session, "map"), "id");
            Method accept = sink.getClass().getMethod("speedbridgeFinish", String.class, String.class, String.class, boolean.class, long.class);
            Object run=field(session,"run");
            String id=attempts.computeIfAbsent(run,k->java.util.UUID.randomUUID().toString());
            accept.invoke(sink, player.getName(), map, id, "финиш".equals(outcome), Math.max(0L, value));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Bukkit.getLogger().warning("ApexStatsSync: bridge result observer failed: " + error.getClass().getSimpleName());
        }
    }
    static void duel(com.google.gson.JsonObject body) {
        try {
            Plugin sink=Bukkit.getPluginManager().getPlugin("ApexStatsSync");
            if(sink!=null&&sink.isEnabled())
                sink.getClass().getMethod("duelResult",String.class,String.class,String.class)
                    .invoke(sink,body.get("match_key").getAsString(),body.get("winner").getAsString(),body.get("loser").getAsString());
        } catch(ReflectiveOperationException|RuntimeException error) {
            Bukkit.getLogger().warning("ApexStatsSync: duel observer failed: "+error.getClass().getSimpleName());
        }
    }

    static void start(Object bridge,Object session) {
        try {
            Plugin sink=Bukkit.getPluginManager().getPlugin("ApexStatsSync");
            if(sink==null||!sink.isEnabled())return;
            Method ranked=bridge.getClass().getDeclaredMethod("ranked",session.getClass());ranked.setAccessible(true);
            if(!Boolean.TRUE.equals(ranked.invoke(bridge,session)))return;
            org.bukkit.entity.Player player=(org.bukkit.entity.Player)field(session,"p");
            String map=(String)field(field(session,"map"),"id");
            String id=attempts.computeIfAbsent(field(session,"run"),k->java.util.UUID.randomUUID().toString());
            sink.getClass().getMethod("speedbridgeStart",String.class,String.class,String.class).invoke(sink,player.getName(),map,id);
        } catch(ReflectiveOperationException|RuntimeException error) {
            Bukkit.getLogger().warning("ApexStatsSync: bridge start observer failed: "+error.getClass().getSimpleName());
        }
    }

}
