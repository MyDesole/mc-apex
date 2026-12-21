package local.bedwarsfix;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.events.player.PlayerKillEvent;
import com.andrei1058.bedwars.api.events.player.PlayerReSpawnEvent;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

/** BedWars1058 23.12.1 + supplied WindSpigot 1.8.8 (v1_8_R3). */
public final class SpectatorVisibilityFix extends JavaPlugin implements Listener {
 Map<IArena,Set<UUID>> competitors;
 BedWars api;VisibilityIO io;long corrections;int tick;
 final Map<UUID,VisibilitySnapshot> states=new HashMap<UUID,VisibilitySnapshot>();
 final Map<UUID,Set<UUID>> ownedHides=new HashMap<UUID,Set<UUID>>();
 static final int TOGGLE_SLOT = 4;
 final Set<UUID> hideSpectators = new HashSet<UUID>();
 final Map<UUID,PendingDeath> pending=new HashMap<UUID,PendingDeath>();
 static final class PendingDeath {final IArena arena;final int until;PendingDeath(IArena a,int until){this.arena=a;this.until=until;}}
 @Override public void onEnable(){
  if(!Bukkit.getServer().getClass().getPackage().getName().endsWith("v1_8_R3")){getLogger().severe("Requires v1_8_R3 (1.8.8).");Bukkit.getPluginManager().disablePlugin(this);return;}
  api=Bukkit.getServicesManager().load(BedWars.class);
  if(api==null){getLogger().severe("BedWars1058 API service unavailable.");Bukkit.getPluginManager().disablePlugin(this);return;}
  io=new NativeVisibilityIO(this);Bukkit.getPluginManager().registerEvents(this,this);
  if(Bukkit.getPluginManager().isPluginEnabled("ViaVersion")){
   Bukkit.getPluginManager().registerEvents(new LegacyMerchantClicks(api),this);
  }
  Bukkit.getScheduler().runTaskTimer(this,()->{tick++;repair();},1L,1L);
  repair();getLogger().info("SpectatorVisibilityFix 2.4.1: arena spectators can see each other; fighter visibility and block placement protected.");
 }
 static boolean running(IArena a){return a!=null&&(a.getStatus()==GameState.playing||a.getStatus()==GameState.restarting);}
 static boolean present(IArena arena,Player p){return p!=null&&p.isOnline()&&arena.getWorld()!=null&&p.getWorld()!=null&&arena.getWorld().getUID().equals(p.getWorld().getUID());}
 void markDead(Player player,IArena arena){
  if(!running(arena)||!present(arena,player)||!arena.isPlayer(player))return;
  remember(arena).add(player.getUniqueId());
  pending.put(player.getUniqueId(),new PendingDeath(arena,tick+1200));repair();
 }
 @EventHandler(priority=EventPriority.MONITOR)public void killed(PlayerKillEvent e){markDead(e.getVictim(),e.getArena());}
 @EventHandler(priority=EventPriority.MONITOR)public void died(PlayerDeathEvent e){markDead(e.getEntity(),api.getArenaUtil().getArenaByPlayer(e.getEntity()));}
 @EventHandler(priority=EventPriority.MONITOR)public void respawned(PlayerReSpawnEvent e){pending.remove(e.getPlayer().getUniqueId());repair();}
 @EventHandler(priority=EventPriority.MONITOR)public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(this,()->repair());}
 @EventHandler(priority=EventPriority.MONITOR)public void world(PlayerChangedWorldEvent e){pending.remove(e.getPlayer().getUniqueId());repair();}
 @EventHandler(priority=EventPriority.MONITOR)public void joined(PlayerJoinEvent e){Bukkit.getScheduler().runTask(this,()->repair());}
 @EventHandler(priority=EventPriority.MONITOR)public void quit(PlayerQuitEvent e){
  UUID id=e.getPlayer().getUniqueId();pending.remove(id);states.remove(id);ownedHides.remove(id);hideSpectators.remove(id);if(io!=null)io.release(id);
 }
 @EventHandler(priority=EventPriority.HIGHEST)public void interact(PlayerInteractEvent e){
  // WindSpigot's placement collision test calls viewer.canSee(ghost). Reapply immediately
  // before item use as well as every tick, in case another plugin just called showPlayer.
  Player player=e.getPlayer();
  Action action=e.getAction();
  if ((action==Action.RIGHT_CLICK_AIR || action==Action.RIGHT_CLICK_BLOCK) && isToggle(e.getItem())) {
   IArena arena=api.getArenaUtil().getArenaByPlayer(player);
   if (observing(arena,player)) {
    e.setCancelled(true);
    UUID id=player.getUniqueId();
    if (!hideSpectators.remove(id)) hideSpectators.add(id);
    updateToggle(player);
    repair();
    return;
   }
  }
  VisibilitySnapshot snapshot=states.get(player.getUniqueId());
  if(snapshot!=null)hide(e.getPlayer(),snapshot.hiddenProfiles,false);
 }
 boolean observing(IArena arena,Player player) {
  return running(arena) && present(arena,player) && arena.isSpectator(player)
    && !arena.isReSpawning(player) && !player.isDead() && !pending.containsKey(player.getUniqueId());
 }
 boolean isToggle(ItemStack item) {
  return item!=null && item.getType()==Material.INK_SACK && item.hasItemMeta()
    && item.getItemMeta().hasLore() && item.getItemMeta().getLore().equals(Collections.singletonList("§7ПКМ · Видимость наблюдателей"));
 }
 void updateToggle(Player player) {
  ItemStack existing=player.getInventory().getItem(TOGGLE_SLOT);
  if (existing!=null && existing.getType()!=Material.AIR && !isToggle(existing)) return;
  boolean shown=!hideSpectators.contains(player.getUniqueId());
  short dye=(short)(shown ? 10 : 8);
  if (isToggle(existing) && existing.getDurability()==dye) return;
  ItemStack item=new ItemStack(Material.INK_SACK,1,dye);
  ItemMeta meta=item.getItemMeta();
  meta.setDisplayName(shown ? "§aНаблюдатели видны" : "§7Наблюдатели скрыты");
  meta.setLore(Collections.singletonList("§7ПКМ · Видимость наблюдателей"));
  item.setItemMeta(meta);
  player.getInventory().setItem(TOGGLE_SLOT,item);
 }
 Set<UUID> remember(IArena arena){if(competitors==null)competitors=new IdentityHashMap<IArena,Set<UUID>>();Set<UUID> ids=competitors.get(arena);if(ids==null){ids=new HashSet<UUID>();competitors.put(arena,ids);}return ids;}
 void repair(){
  if(api==null||io==null)return;
  for(Iterator<Map.Entry<UUID,PendingDeath>> it=pending.entrySet().iterator();it.hasNext();){
   Map.Entry<UUID,PendingDeath> e=it.next();Player p=Bukkit.getPlayer(e.getKey());PendingDeath d=e.getValue();
   if(tick>=d.until||!running(d.arena)||!present(d.arena,p))it.remove();
  }
  Set<UUID> fighters=new HashSet<UUID>();
  Map<UUID,IArena> observers=new HashMap<UUID,IArena>();
  Map<UUID,Player> viewers=new HashMap<UUID,Player>(),ghosts=new HashMap<UUID,Player>();
  for(IArena arena:api.getArenaUtil().getArenas()){
   if(!running(arena)){if(competitors!=null)competitors.remove(arena);continue;}
   Set<UUID> roster=remember(arena);for(Player p:arena.getPlayers())if(present(arena,p)&&!arena.isSpectator(p))roster.add(p.getUniqueId());fighters.addAll(roster);
   Map<UUID,Player> members=new HashMap<UUID,Player>();
   for(Player p:arena.getPlayers())if(present(arena,p))members.put(p.getUniqueId(),p);
   for(Player p:arena.getSpectators())if(present(arena,p))members.put(p.getUniqueId(),p);
   // During the countdown BedWars/addons can temporarily remove a dead viewer
   // from both public lists. Keep their filter while the native session is active.
   for(Player p:Bukkit.getOnlinePlayers())if(present(arena,p)&&(arena.isReSpawning(p)||pending.containsKey(p.getUniqueId())))members.put(p.getUniqueId(),p);
   for(Player p:members.values()){
    viewers.put(p.getUniqueId(),p);
    if(observing(arena,p))observers.put(p.getUniqueId(),arena);
    if(arena.isSpectator(p)||arena.isReSpawning(p)||p.isDead()||pending.containsKey(p.getUniqueId()))ghosts.put(p.getUniqueId(),p);
   }
  }
  for(Player viewer:viewers.values()){
   UUID viewerId=viewer.getUniqueId();
   IArena arena=observers.get(viewerId);
   if(arena!=null)updateToggle(viewer);
   Set<UUID> shown=new HashSet<UUID>();
   if(arena!=null&&!hideSpectators.contains(viewerId)){
    for(Map.Entry<UUID,IArena> observer:observers.entrySet())if(observer.getValue()==arena)shown.add(observer.getKey());
   }
   Set<UUID> hidden=new HashSet<UUID>(ghosts.keySet());
   hidden.removeAll(shown);
   Set<Integer> ids=new HashSet<Integer>();
   for(UUID id:hidden)if(!viewerId.equals(id))ids.add(ghosts.get(id).getEntityId());
   Set<UUID> retained=new HashSet<UUID>(hidden);
   retained.retainAll(fighters);
   // Hide eliminated players for this spectator only if they turned off observation.
   if(arena!=null&&hideSpectators.contains(viewerId)){
    for(Map.Entry<UUID,IArena> observer:observers.entrySet())if(observer.getValue()==arena&&!viewerId.equals(observer.getKey()))retained.remove(observer.getKey());
   }
   retained.addAll(shown);
   Set<UUID> tabHidden=new HashSet<UUID>(hidden);
   tabHidden.removeAll(retained);
   tabHidden.remove(viewerId);
   VisibilitySnapshot next=new VisibilitySnapshot(ids,tabHidden,hidden,retained);
   VisibilitySnapshot old=states.put(viewerId,next);
   io.update(viewer,next);
   releaseHides(viewer,next.hiddenProfiles);
   hide(viewer,next.hiddenProfiles,tick%20==0||old==null||!old.hiddenProfiles.equals(next.hiddenProfiles));
   for(UUID id:shown){
    Player target=ghosts.get(id);
    if(!id.equals(viewerId)&&!viewer.canSee(target))viewer.showPlayer(target);
   }
   for(UUID id:next.retained)if(old==null||!old.retained.contains(id)){Player target=Bukkit.getPlayer(id);if(target!=null&&target.isOnline())io.restoreInfo(viewer,target);}
   if(old!=null)for(UUID id:old.retained)if(!next.retained.contains(id)){Player target=Bukkit.getPlayer(id);if(target==null||!target.isOnline()||!viewers.containsKey(id))io.removeInfo(viewer,Collections.singleton(id));}
   Set<UUID> remove=new HashSet<UUID>(next.profiles);if(old!=null&&tick%20!=0)remove.removeAll(old.profiles);io.removeInfo(viewer,remove);
   if(old!=null)for(UUID id:old.profiles)if(!next.profiles.contains(id)){
    Player target=Bukkit.getPlayer(id);if(target!=null&&target.isOnline()&&(target.equals(viewer)||viewer.canSee(target)))io.restoreInfo(viewer,target);
   }
  }
  for(UUID id:observers.keySet()){
   Player target=ghosts.get(id);
   // BedWars adds this potion to every spectator. Packet/entity filters now isolate the audiences.
   if(target.hasPotionEffect(PotionEffectType.INVISIBILITY))target.removePotionEffect(PotionEffectType.INVISIBILITY);
  }
  for(UUID id:new ArrayList<UUID>(states.keySet()))if(!viewers.containsKey(id)){
   Player viewer=Bukkit.getPlayer(id);VisibilitySnapshot old=states.remove(id);io.release(id);
   if(viewer!=null&&viewer.isOnline()){
    releaseHides(viewer,Collections.<UUID>emptySet());
    for(UUID targetId:old.profiles){Player target=Bukkit.getPlayer(targetId);if(target!=null&&target.isOnline()&&(target.equals(viewer)||viewer.canSee(target)))io.restoreInfo(viewer,target);}
   }else ownedHides.remove(id);
  }
 }
 void hide(Player viewer,Set<UUID> ghosts,boolean refresh){
  for(UUID id:ghosts){
   if(id.equals(viewer.getUniqueId()))continue;Player target=Bukkit.getPlayer(id);if(target==null||!target.isOnline())continue;
   boolean visible=viewer.canSee(target);
   if(visible){
    viewer.hidePlayer(target);Set<UUID> mine=ownedHides.get(viewer.getUniqueId());if(mine==null){mine=new HashSet<UUID>();ownedHides.put(viewer.getUniqueId(),mine);}mine.add(id);corrections++;
   }
   if(visible||refresh)io.destroy(viewer,target.getEntityId());
  }
 }
 void releaseHides(Player viewer,Set<UUID> stillGhost){
  Set<UUID> mine=ownedHides.get(viewer.getUniqueId());if(mine==null)return;
  for(Iterator<UUID> it=mine.iterator();it.hasNext();){UUID id=it.next();if(stillGhost.contains(id))continue;
   Player target=Bukkit.getPlayer(id);if(target!=null&&target.isOnline())viewer.showPlayer(target);it.remove();
  }
  if(mine.isEmpty())ownedHides.remove(viewer.getUniqueId());
 }
 @Override public void onDisable(){
  if(io!=null)io.close();
  for(UUID id:new ArrayList<UUID>(ownedHides.keySet())){Player p=Bukkit.getPlayer(id);if(p!=null&&p.isOnline())releaseHides(p,Collections.<UUID>emptySet());}
  states.clear();ownedHides.clear();pending.clear();hideSpectators.clear();if(competitors!=null)competitors.clear();
 }
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!sender.hasPermission("bwvis.admin")){sender.sendMessage("Нет права bwvis.admin.");return true;}
  if(args.length!=2){sender.sendMessage("/bwvis НикНаблюдателя НикСкрытогоИгрока");return true;}
  Player viewer=Bukkit.getPlayerExact(args[0]),target=Bukkit.getPlayerExact(args[1]);
  if(viewer==null||target==null){sender.sendMessage("Оба игрока должны быть онлайн; укажите точные ники.");return true;}
  IArena arena=api.getArenaUtil().getArenaByPlayer(target);VisibilitySnapshot state=states.get(viewer.getUniqueId());VisibilityFilter filter=io.filter(viewer.getUniqueId());
  sender.sendMessage("SpectatorVisibilityFix 2.4.1; viewer="+viewer.getName()+", target="+target.getName());
  sender.sendMessage("spectator="+(arena!=null&&arena.isSpectator(target))+", respawning="+(arena!=null&&arena.isReSpawning(target))+", pendingDeath="+pending.containsKey(target.getUniqueId()));
  sender.sendMessage("canSee="+viewer.canSee(target)+", entityFiltered="+(state!=null&&state.entities.contains(target.getEntityId()))+", tabFiltered="+(state!=null&&state.profiles.contains(target.getUniqueId())));
  sender.sendMessage("tabRetained="+(state!=null&&state.retained.contains(target.getUniqueId())));
  sender.sendMessage("filter="+(io instanceof NativeVisibilityIO?((NativeVisibilityIO)io).installed(viewer.getUniqueId()):filter!=null)+", blockedPackets="+(filter==null?0:filter.blocked.get())+", blockedTabRows="+(filter==null?0:filter.tabRows.get())+", hideCorrections="+corrections);
  return true;
 }
}
