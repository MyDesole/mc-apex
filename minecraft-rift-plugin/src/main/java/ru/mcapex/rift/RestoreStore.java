package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class RestoreStore {
    private final JavaPlugin plugin;private final File file;
    private final YamlConfiguration data;
    private final Map<UUID,Scoreboard> boards=new HashMap<UUID,Scoreboard>();
    RestoreStore(JavaPlugin plugin){
        this.plugin=plugin;file=new File(plugin.getDataFolder(),"restore.yml");
        data=YamlConfiguration.loadConfiguration(file);
    }
    boolean pending(UUID id){return data.isConfigurationSection(id.toString());}
    void capture(Player p)throws IOException{
        if(pending(p.getUniqueId()))throw new IOException("Previous inventory restore is still pending");
        String k=p.getUniqueId()+".";
        data.set(k+"location",p.getLocation());data.set(k+"mode",p.getGameMode().name());
        data.set(k+"inventory",Arrays.asList(p.getInventory().getContents()));
        data.set(k+"armor",Arrays.asList(p.getInventory().getArmorContents()));
        data.set(k+"held",p.getInventory().getHeldItemSlot());
        data.set(k+"max-health",p.getMaxHealth());data.set(k+"health",p.getHealth());
        data.set(k+"food",p.getFoodLevel());data.set(k+"saturation",p.getSaturation());
        data.set(k+"level",p.getLevel());data.set(k+"exp",p.getExp());
        data.set(k+"walk",p.getWalkSpeed());data.set(k+"flight",p.getAllowFlight());data.set(k+"flying",p.isFlying());
        List<String> effects=new ArrayList<String>();
        for(PotionEffect effect:p.getActivePotionEffects())effects.add(effect.getType().getName()+":"+effect.getDuration()+":"+effect.getAmplifier()+":"+effect.isAmbient());
        data.set(k+"effects",effects);boards.put(p.getUniqueId(),p.getScoreboard());
        try{save();}catch(IOException e){data.set(p.getUniqueId().toString(),null);boards.remove(p.getUniqueId());throw e;}
    }
    boolean restore(Player p){
        if(!p.isOnline()||!pending(p.getUniqueId()))return false;
        String k=p.getUniqueId()+".";
        try{
            Location location=(Location)data.get(k+"location");
            if(location==null||location.getWorld()==null)location=Bukkit.getWorlds().get(0).getSpawnLocation();
            int previousLevel=p.getLevel();float previousExp=p.getExp();
            p.setLevel(data.getInt(k+"level",0));p.setExp((float)data.getDouble(k+"exp",0));
            if(!p.teleport(location)){p.setLevel(previousLevel);p.setExp(previousExp);return false;}
            p.closeInventory();p.setGameMode(GameMode.valueOf(data.getString(k+"mode","SURVIVAL")));
            p.setMaxHealth(Math.max(1,data.getDouble(k+"max-health",20)));
            p.setHealth(Math.max(1,Math.min(p.getMaxHealth(),data.getDouble(k+"health",20))));
            p.setFoodLevel(data.getInt(k+"food",20));p.setSaturation((float)data.getDouble(k+"saturation",5));
            p.setLevel(data.getInt(k+"level",0));p.setExp((float)data.getDouble(k+"exp",0));
            p.setWalkSpeed((float)data.getDouble(k+"walk",0.2));
            p.setAllowFlight(data.getBoolean(k+"flight"));p.setFlying(data.getBoolean(k+"flying")&&p.getAllowFlight());
            for(PotionEffect effect:p.getActivePotionEffects())p.removePotionEffect(effect.getType());
            for(String value:data.getStringList(k+"effects")){
                String[] v=value.split(":");PotionEffectType type=PotionEffectType.getByName(v[0]);
                if(type!=null)p.addPotionEffect(new PotionEffect(type,Integer.parseInt(v[1]),Integer.parseInt(v[2]),Boolean.parseBoolean(v[3])));
            }
            p.getInventory().setContents(items(k+"inventory",36));p.getInventory().setArmorContents(items(k+"armor",4));
            p.getInventory().setHeldItemSlot(data.getInt(k+"held",0));
            p.setVelocity(new Vector());p.setFireTicks(0);p.setFallDistance(0);
            Scoreboard old=boards.remove(p.getUniqueId());p.setScoreboard(old==null?Bukkit.getScoreboardManager().getMainScoreboard():old);
            data.set(p.getUniqueId().toString(),null);save();p.updateInventory();return true;
        }catch(Exception e){plugin.getLogger().warning("Rift restore "+p.getUniqueId()+": "+e.getClass().getSimpleName());return false;}
    }
    private ItemStack[] items(String key,int size){
        ItemStack[] out=new ItemStack[size];List<?> list=data.getList(key,Collections.emptyList());
        for(int i=0;i<Math.min(size,list.size());i++)if(list.get(i) instanceof ItemStack)out[i]=(ItemStack)list.get(i);
        return out;
    }
    private void save()throws IOException{
        File tmp=new File(file.getParentFile(),"restore.yml.tmp");data.save(tmp);
        try{Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException e){Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);}
    }
}
