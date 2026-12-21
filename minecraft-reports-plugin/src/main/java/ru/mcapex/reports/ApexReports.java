package ru.mcapex.reports;

import com.google.gson.JsonObject;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.*;
import java.util.*;

public final class ApexReports extends JavaPlugin implements Listener, TabCompleter {
    private static final String[] KEYS = {"cheating","killaura","reach","autoclicker","fly","antikb","insult","other"};
    private static final String[] LABELS = {"Подозрение на читы","KillAura / AimAssist","Reach","AutoClicker","Fly / Speed","AntiKnockback","Оскорбления","Другое"};
    private static final int[] SLOTS = {10,11,12,13,14,15,16,22};
    private Object auth, api;
    private Method authenticated, bypasses, post;
    private final Set<UUID> pending = new HashSet<UUID>();
    private final Map<UUID,Long> cooldown = new HashMap<UUID,Long>();
    private final Map<UUID,Long> attempts = new HashMap<UUID,Long>();
    private static final class ReportMenu implements InventoryHolder {
        final UUID target;
        Inventory inventory;
        ReportMenu(UUID target) { this.target = target; }
        public Inventory getInventory() { return inventory; }
    }
    @Override public void onEnable() {
        try {
            Plugin owner = Bukkit.getPluginManager().getPlugin("ApexAuth");
            Field field = owner.getClass().getDeclaredField("manager");field.setAccessible(true);auth = field.get(owner);
            authenticated = auth.getClass().getMethod("isAuthenticated", Player.class);
            bypasses = auth.getClass().getMethod("bypasses", Player.class);
            Plugin tiers = Bukkit.getPluginManager().getPlugin("ApexTierTests");
            Method method = tiers.getClass().getDeclaredMethod("api");method.setAccessible(true);api = method.invoke(tiers);
            post = api.getClass().getDeclaredMethod("post",String.class,JsonObject.class);post.setAccessible(true);
            Bukkit.getPluginManager().registerEvents(this,this);
            getCommand("report").setTabCompleter(this);
            getLogger().info("ApexReports ready: /report, staff alerts and moderation queue on the website.");
        } catch (Exception error) {
            getLogger().severe("Cannot bind reports integration: " + error.getClass().getSimpleName());
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }
    private boolean loggedIn(Player p) {
        try { return (Boolean)authenticated.invoke(auth,p) || (Boolean)bypasses.invoke(auth,p); }
        catch (Exception error) { return false; }
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if (!(sender instanceof Player)) { sender.sendMessage("Команда доступна игроку: /report <ник> [причина]");return true; }
        Player reporter=(Player)sender;
        if (!loggedIn(reporter)) { reporter.sendMessage("§cСначала войди на сервер.");return true; }
        if (args.length==0) { reporter.sendMessage("§e/report <ник> §7— выбрать причину\n§e/report <ник> <причина> §7— отправить жалобу");return true; }
        Player target=Bukkit.getPlayerExact(args[0]);
        if (!validTarget(reporter,target)) return true;
        if (args.length==1) { open(reporter,target);return true; }
        String detail=String.join(" ",Arrays.copyOfRange(args,1,args.length)).trim();
        if (detail.length()>500) { reporter.sendMessage("§cОписание: максимум 500 символов.");return true; }
        String key=reason(args[1]);
        submit(reporter,target,key==null?"other":key,detail);
        return true;
    }
    static String reason(String text) {
        switch(text.toLowerCase(Locale.ROOT)) {
            case "cheating":case "cheats":case "читы":return "cheating";
            case "killaura":case "aimassist":case "киллаура":return "killaura";
            case "reach":case "рич":return "reach";
            case "autoclicker":case "автокликер":return "autoclicker";
            case "fly":case "speed":case "флай":case "спид":return "fly";
            case "antikb":case "velocity":case "антикб":return "antikb";
            case "insult":case "оскорбления":return "insult";
            case "other":case "другое":return "other";
            default:return null;
        }
    }
    private boolean validTarget(Player reporter,Player target) {
        if (target==null || !reporter.canSee(target) || !loggedIn(target)) { reporter.sendMessage("§cЭтот игрок сейчас недоступен. Укажи точный ник игрока онлайн.");return false; }
        if (target.getUniqueId().equals(reporter.getUniqueId())) { reporter.sendMessage("§cНельзя пожаловаться на себя.");return false; }
        return true;
    }
    private void open(Player reporter,Player target) {
        ReportMenu holder=new ReportMenu(target.getUniqueId());
        holder.inventory=Bukkit.createInventory(holder,27,"§8Жалоба: "+target.getName());
        for(int i=0;i<KEYS.length;i++) {
            ItemStack item=new ItemStack(i==6?Material.PAPER:Material.IRON_SWORD);
            ItemMeta meta=item.getItemMeta();meta.setDisplayName("§e"+LABELS[i]);
            meta.setLore(Arrays.asList("§7Игрок: §f"+target.getName(),"§7Жалобу проверит модератор.","§eНажми, чтобы отправить"));item.setItemMeta(meta);
            holder.inventory.setItem(SLOTS[i],item);
        }
        reporter.openInventory(holder.inventory);
    }
    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ReportMenu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player reporter=(Player)event.getWhoClicked();
        ReportMenu menu=(ReportMenu)event.getView().getTopInventory().getHolder();
        for(int i=0;i<SLOTS.length;i++) if(event.getRawSlot()==SLOTS[i]) {
            reporter.closeInventory();Player target=Bukkit.getPlayer(menu.target);
            if(loggedIn(reporter) && validTarget(reporter,target)) submit(reporter,target,KEYS[i],"");return;
        }
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof ReportMenu) event.setCancelled(true);
    }
    private void submit(Player reporter,Player target,String reason,String detail) {
        UUID id=reporter.getUniqueId();long now=System.currentTimeMillis();
        if(pending.contains(id)) { reporter.sendMessage("§7Предыдущая жалоба ещё отправляется.");return; }
        long remaining=cooldown.getOrDefault(id,0L)-now;
        if(remaining>0) { reporter.sendMessage("§cСледующая жалоба через "+((remaining+999)/1000)+" сек.");return; }
        if(now-attempts.getOrDefault(id,0L)<5000) { reporter.sendMessage("§7Подожди несколько секунд перед повтором.");return; }
        attempts.put(id,now);pending.add(id);
        String reporterName=reporter.getName(),targetName=target.getName();Location at=target.getLocation();
        JsonObject body=new JsonObject();body.addProperty("reporter",reporterName);body.addProperty("target",targetName);
        body.addProperty("reason",reason);body.addProperty("comment",detail);body.addProperty("world",at.getWorld().getName());
        body.addProperty("x",at.getX());body.addProperty("y",at.getY());body.addProperty("z",at.getZ());
        reporter.sendMessage("§7Отправляем жалобу…");
        Bukkit.getScheduler().runTaskAsynchronously(this,()->{
            JsonObject result=null;
            try { result=(JsonObject)post.invoke(api,"/reports",body); }
            catch(Exception error) { getLogger().warning("Report submission failed for "+reporterName+"; retry available. No punishment applied."); }
            final JsonObject saved=result;
            if(!isEnabled()) return;
            Bukkit.getScheduler().runTask(this,()->{
                pending.remove(id);Player current=Bukkit.getPlayer(id);
                if(saved==null || !saved.has("report")) {
                    if(current!=null) current.sendMessage("§cНе удалось отправить жалобу. Попробуй позже; повтор уже открытой жалобы не создаст копию.");return;
                }
                int number=saved.getAsJsonObject("report").get("id").getAsInt();
                boolean created=saved.has("created") && saved.get("created").getAsBoolean();
                cooldown.put(id,System.currentTimeMillis()+60000);
                if(current!=null)current.sendMessage(created?"§aЖалоба #"+number+" отправлена. Спасибо! Её проверят модераторы.":"§eЖалоба #"+number+" на этого игрока уже ожидает рассмотрения.");
                if(created) notifyStaff(number,reporterName,targetName,reason,detail,at.getWorld().getName());
            });
        });
    }
    private void notifyStaff(int number,String reporter,String target,String reason,String detail,String world) {
        String label=reason;
        for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(reason))label=LABELS[i];
        String message="§8[§cREPORT #"+number+"§8] §f"+reporter+" §7→ §f"+target+" §8| §e"+label+" §8| §7"+world;
        for(Player staff:Bukkit.getOnlinePlayers()) if(loggedIn(staff) && staff(staff)) {
            staff.sendMessage(message);
            if(!detail.isEmpty())staff.sendMessage("§7Описание: §f"+ChatColor.stripColor(detail.replace('&',' ')));
            staff.sendMessage("§7Разбор жалобы: §fmc-apex.ru/admin?tab=reports");
        }
        getLogger().info("Report #"+number+" saved: "+reporter+" -> "+target+" ("+reason+")");
    }
    private boolean staff(Player player) {
        if(player.hasPermission("apexreports.notify")) return true;
        User user=LuckPermsProvider.get().getUserManager().getUser(player.getUniqueId());
        if(user==null)return false;
        for(Group group:user.getInheritedGroups(user.getQueryOptions()))
            if(Arrays.asList("owner","curator","admin","moderator","moder","helper").contains(group.getName()))return true;
        return false;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(!(sender instanceof Player) || !loggedIn((Player)sender))return Collections.emptyList();
        List<String> values=new ArrayList<String>();
        if(args.length==1)for(Player p:Bukkit.getOnlinePlayers())
            if(!p.getUniqueId().equals(((Player)sender).getUniqueId()) && ((Player)sender).canSee(p) && loggedIn(p) && p.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT)))values.add(p.getName());
        if(args.length==2)for(String key:KEYS)if(key.startsWith(args[1].toLowerCase(Locale.ROOT)))values.add(key);
        return values;
    }
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {
        cooldown.remove(event.getPlayer().getUniqueId()); attempts.remove(event.getPlayer().getUniqueId());
        // In-flight submissions retain their guard until the HTTP callback finishes.
    }
    @Override public void onDisable() {
        for(Player p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof ReportMenu)p.closeInventory();
        pending.clear();cooldown.clear();attempts.clear();
    }
}
