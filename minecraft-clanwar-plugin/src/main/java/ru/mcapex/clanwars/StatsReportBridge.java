package ru.mcapex.clanwars;

import com.google.gson.JsonObject;
import java.lang.reflect.Field;

/** Duels use the same persistent result outbox as BedWars. Duplicate reports are acknowledged by receipt. */
final class StatsReportBridge {
    static void enqueue(ApexClanWars plugin, Object war, JsonObject body) {
        try {
            org.bukkit.plugin.Plugin sink=org.bukkit.Bukkit.getPluginManager().getPlugin("ApexStatsSync");
            if(sink!=null&&sink.isEnabled())
                sink.getClass().getMethod("clanReport",Object.class,JsonObject.class).invoke(sink,war,body);
        } catch(ReflectiveOperationException error) { throw new IllegalStateException("Could not enrich clan report",error); }
        if ("bedwars".equals(body.get("mode").getAsString())) return;
        try {
            Field id = war.getClass().getDeclaredField("id"); id.setAccessible(true);
            Field queue = ApexClanWars.class.getDeclaredField("outbox"); queue.setAccessible(true);
            ((ReportOutbox) queue.get(plugin)).enqueue(id.getInt(war), body);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not queue clan war result", error);
        }
    }
    static void duelRound(ApexClanWars plugin,Object war,java.util.UUID winner) {
        round(war,winner,null);
    }
    static void bedwarsRound(ApexClanWars plugin,String team) {
        try {
            Field f=ApexClanWars.class.getDeclaredField("bwWar");f.setAccessible(true);
            Object war=f.get(plugin); if(war!=null) round(war,null,team==null?"NONE":team);
        } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static void round(Object war,java.util.UUID winner,String team) {
        try {
            org.bukkit.plugin.Plugin sink=org.bukkit.Bukkit.getPluginManager().getPlugin("ApexStatsSync");
            if(sink!=null&&sink.isEnabled())
                sink.getClass().getMethod("clanRound",Object.class,java.util.UUID.class,String.class).invoke(sink,war,winner,team);
        } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

}
