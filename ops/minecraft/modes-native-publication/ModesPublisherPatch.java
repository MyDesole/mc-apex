import java.lang.instrument.*;
import java.nio.file.*;
import java.lang.reflect.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
public final class ModesPublisherPatch {
 public static void agentmain(String directory,Instrumentation inst)throws Exception {
  Path root=Paths.get(directory);
  Plugin social=Bukkit.getPluginManager().getPlugin("ApexSocial");
  if(social==null||!social.isEnabled())throw new IllegalStateException("ApexSocial is not active");
  Class<?> publisher=Class.forName("ru.mcapex.social.ModePublisher",false,social.getClass().getClassLoader());
  if(!inst.isModifiableClass(publisher))throw new IllegalStateException("Publisher cannot be redefined");
  byte[] replacement=Files.readAllBytes(root.resolve("ModePublisher.class"));
  Bukkit.getScheduler().runTask(social,()->{
   try {
    Plugin tier=Bukkit.getPluginManager().getPlugin("ApexTierTests");
    Method getter=tier.getClass().getDeclaredMethod("fastBridge");getter.setAccessible(true);
    Object bridge=getter.invoke(tier);
    for(String field:new String[]{"stats","previousWorldStats","akinaPlateStats","islandStats","legacyStats"})
     bridge.getClass().getDeclaredField(field);
    Plugin rift=Bukkit.getPluginManager().getPlugin("ApexRift");
    Field displays=rift.getClass().getDeclaredField("lobbyDisplays");displays.setAccessible(true);
    Object view=displays.get(rift);if(view==null)throw new IllegalStateException("GemRush lobby not ready");
    view.getClass().getDeclaredField("stats");
    inst.redefineClasses(new ClassDefinition(publisher,replacement));
    Constructor<?> ctor=publisher.getDeclaredConstructors()[0];ctor.setAccessible(true);
    Object sender=ctor.newInstance(social);
    Method publish=publisher.getDeclaredMethod("publish");publish.setAccessible(true);publish.invoke(sender);
    Files.write(root.resolve("APPLIED"),"PUBLISHER_UPDATED_NO_RESTART\n".getBytes("UTF-8"));
   }catch(Throwable failure){
    failure.printStackTrace();
    try {Files.write(root.resolve("FAILED"),failure.toString().getBytes("UTF-8"));}catch(Exception ignored){}
   }
  });
 }
}
