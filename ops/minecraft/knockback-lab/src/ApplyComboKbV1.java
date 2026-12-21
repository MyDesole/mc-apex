import java.io.*;import java.nio.file.*;import java.lang.instrument.Instrumentation;import org.bukkit.*;import org.bukkit.plugin.*;import com.google.gson.Gson;import com.windpvp.windspigot.knockback.KnockbackConfig;import dev.cobblesword.nachospigot.knockback.KnockbackProfile;import ru.mcapex.kblab.ComboProfile;
public final class ApplyComboKbV1 {
 public static void agentmain(String directory,Instrumentation instrumentation){Plugin owner=Bukkit.getPluginManager().getPlugin("ApexPvpAudit");Bukkit.getScheduler().runTask(owner,()->{
  KnockbackProfile previous=KnockbackConfig.getCurrentKb();File root=new File(directory);boolean installing=false;
  try{
   if(!new File(root,"APPROVED_SYNC_PROFILE").isFile())throw new IllegalStateException("No explicit approval marker");
   String expected=new String(Files.readAllBytes(new File(root,"expected-profile.json").toPath()),"UTF-8").trim();
   if(!new Gson().toJson(previous).equals(expected))throw new IllegalStateException("Current profile changed since the test baseline; refusing to overwrite");
   File source=new File("/opt/minecraft/server/knockback.yml"),backup=new File(root,"knockback-before.yml");if(backup.exists())throw new IllegalStateException("Backup already exists; refusing repeated activation");
   Files.copy(source.toPath(),backup.toPath());Files.write(new File(root,"runtime-before.json").toPath(),new Gson().toJson(previous).getBytes("UTF-8"));
   installing=true;ComboProfile.install();
   org.bukkit.configuration.file.YamlConfiguration saved=org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(source);
   if(!ComboProfile.NAME.equals(saved.getString("knockback.current")))throw new IllegalStateException("Profile did not persist");
   try(PrintWriter out=new PrintWriter(new File(root,"applied.txt"))){out.println("SYNC_COMBO_PROFILE_APPLIED_NO_RESTART");out.println("previous="+previous.getName());out.println("current="+KnockbackConfig.getCurrentKb().getName());out.println("async="+com.windpvp.windspigot.config.WindSpigotConfig.asyncKnockback);out.println("profile="+new Gson().toJson(KnockbackConfig.getCurrentKb()));}
  }catch(Exception e){if(installing){KnockbackConfig.setCurrentKb(previous);KnockbackConfig.set("knockback.current",previous.getName());KnockbackConfig.set("knockback.profiles."+ComboProfile.NAME,null);KnockbackConfig.getKbProfiles().removeIf(p->p.getName().equals(ComboProfile.NAME));try{Files.copy(new File(root,"knockback-before.yml").toPath(),new File("/opt/minecraft/server/knockback.yml").toPath(),StandardCopyOption.REPLACE_EXISTING);}catch(Exception failed){e.addSuppressed(failed);}}
   try(PrintWriter out=new PrintWriter(new File(root,"apply-error.txt"))){e.printStackTrace(out);}catch(Exception ignored){}
  }
 });}
}
