package ru.mcapex.reporttests;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
public final class ApexTierTests extends JavaPlugin implements Listener {
    private final TestApi client=new TestApi();
    private Object api() { return client; }
    @Override public void onEnable() { Bukkit.getPluginManager().registerEvents(this,this); }
    @EventHandler public void join(PlayerJoinEvent e) {
        if(e.getPlayer().getName().equals("ReportStaff"))e.getPlayer().addAttachment(this,"apexreports.notify",true);
    }
    public static final class TestApi {
        public final List<JsonObject> requests=new ArrayList<JsonObject>();
        public boolean duplicate,fail;
        private synchronized JsonObject post(String path,JsonObject body) {
            if(!path.equals("/reports"))throw new AssertionError(path);
            if(fail)throw new IllegalStateException("Test unavailable");
            requests.add(body);
            JsonObject report=new JsonObject();report.addProperty("id",42);report.addProperty("status","open");
            JsonObject response=new JsonObject();response.add("report",report);response.addProperty("created",!duplicate);return response;
        }
    }
    @Override public boolean onCommand(CommandSender s,Command c,String label,String[] args) {
        try {
            if(args.length>0&&args[0].equals("reset")) {
                Object reports=Bukkit.getPluginManager().getPlugin("ApexReports");
                for(String name:new String[]{"cooldown","attempts"}) {
                    java.lang.reflect.Field f=reports.getClass().getDeclaredField(name);f.setAccessible(true);((Map)f.get(reports)).clear();
                }
                client.duplicate=args.length>1&&args[1].equals("duplicate");client.fail=args.length>1&&args[1].equals("fail");
                getLogger().info("REPORT_RESET_OK");return true;
            }
            int expected=Integer.parseInt(args[0]);
            if(client.requests.size()!=expected)throw new AssertionError("requests="+client.requests.size()+" expected="+expected);
            for(JsonObject row:client.requests) {
                if(!row.has("world")||!row.has("x")||!row.get("reporter").getAsString().equals("ReportReader")||!row.get("target").getAsString().equals("ReportTarget"))throw new AssertionError("bad context");
            }
            getLogger().info("REPORT_CHECK_PASS "+expected);
        }catch(Throwable e){getLogger().severe("REPORT_CHECK_FAIL "+e);}
        return true;
    }
}
