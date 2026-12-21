package ru.mcapex.auth.tests;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import ru.mcapex.auth.*;
public final class LoginProbe extends JavaPlugin {
 int browserLeaves;
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!(sender instanceof Player p))return true;
  try {
   Object plugin=getServer().getPluginManager().getPlugin("ApexAuth");
   java.lang.reflect.Field field=ApexAuthPlugin.class.getDeclaredField("manager");field.setAccessible(true);
   AuthManager manager=(AuthManager)field.get(plugin);
   if(!manager.isAuthenticated(p))throw new AssertionError("Unauthenticated leave reached command handler");
   if(p.getName().equals("AuthBrowser")&&++browserLeaves==2)sessionChecks((ApexAuthPlugin)plugin,p);
   p.sendMessage("AUTH_LEAVE_OK");getLogger().info("AUTH_LEAVE_OK "+p.getName());
  }catch(Exception e){throw new RuntimeException(e);}
  return true;
 }
 private void sessionChecks(ApexAuthPlugin plugin,Player player)throws Exception{
  SessionStore store=new SessionStore(plugin);long now=System.currentTimeMillis();
  store.remember(player,7200,false,player.getName(),"revision-one");
  if(!store.valid(player,player.getName(),"revision-one"))throw new AssertionError("remembered login missing");
  if(store.valid(player,"OtherAccount","revision-one")||store.valid(player,player.getName(),"new-password")||store.valid(player,player.getName(),null))throw new AssertionError("account/revision binding bypass");
  SessionStore reloaded=new SessionStore(plugin);if(!reloaded.valid(player,player.getName(),"revision-one"))throw new AssertionError("session lost across reload");
  java.io.File file=new java.io.File(plugin.getDataFolder(),"sessions.yml");org.bukkit.configuration.file.YamlConfiguration yaml=org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
  String originalIp=yaml.getString(player.getUniqueId()+".ip");
  yaml.set(player.getUniqueId()+".ip","203.0.113.99");yaml.save(file);
  if(new SessionStore(plugin).valid(player,player.getName(),"revision-one"))throw new AssertionError("different IP accepted");
  yaml.set(player.getUniqueId()+".ip",null);yaml.save(file);
  if(new SessionStore(plugin).valid(player,player.getName(),"revision-one"))throw new AssertionError("unbound IP accepted");
  yaml.set(player.getUniqueId()+".ip",originalIp);yaml.save(file);
  long expires=yaml.getLong(player.getUniqueId()+".expires");if(Math.abs(expires-now-432000000L)>5000)throw new AssertionError("lifetime not five days");
  yaml.set(player.getUniqueId()+".expires",now-1);yaml.save(file);
  if(new SessionStore(plugin).valid(player,player.getName(),"revision-one"))throw new AssertionError("expired session accepted");
  store.forget(player);if(store.valid(player,player.getName(),"revision-one"))throw new AssertionError("forgotten session accepted");
  getLogger().info("AUTH_SESSION_STORE_PASS five days, persistent reload, account/revision/IP binding, expiration and revocation");
 }
}
