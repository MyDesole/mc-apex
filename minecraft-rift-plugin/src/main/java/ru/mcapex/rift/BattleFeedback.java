package ru.mcapex.rift;
import org.bukkit.*;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import net.minecraft.server.v1_8_R3.*;
import java.util.*;
import ru.mcapex.rift.ApexRift.Fighter;
import ru.mcapex.rift.ApexRift.Match;

/** Per-viewer labels never enter the world and cannot reveal hidden opponents. */
final class BattleFeedback {
    private final ApexRift r;
    private final Map<Match,Map<String,Label>> labels=new HashMap<Match,Map<String,Label>>();
    private final Map<UUID,Integer> noticeUntil=new HashMap<UUID,Integer>();
    private final Map<UUID,Double> healing=new HashMap<UUID,Double>();
    static final class Label {
        final Player viewer;final EntityArmorStand model;String text;
        Label(Player viewer,Location at,String text){
            this.viewer=viewer;this.text=text;
            model=new EntityArmorStand(((CraftWorld)at.getWorld()).getHandle(),at.getX(),at.getY(),at.getZ());
            ArmorStand stand=(ArmorStand)model.getBukkitEntity();
            stand.setVisible(false);stand.setSmall(true);stand.setMarker(true);stand.setGravity(false);stand.setBasePlate(false);
            stand.setCustomName(text);stand.setCustomNameVisible(true);
            connection(viewer).sendPacket(new PacketPlayOutSpawnEntityLiving(model));
        }
        void update(Location at,String next){
            if(!next.equals(text)){text=next;model.setCustomName(next);connection(viewer).sendPacket(new PacketPlayOutEntityMetadata(model.getId(),model.getDataWatcher(),true));}
            model.setPosition(at.getX(),at.getY(),at.getZ());
            connection(viewer).sendPacket(new PacketPlayOutEntityTeleport(model));
        }
        void remove(){if(viewer.isOnline())connection(viewer).sendPacket(new PacketPlayOutEntityDestroy(model.getId()));}
    }
    BattleFeedback(ApexRift r){this.r=r;}
    private static PlayerConnection connection(Player p){return ((CraftPlayer)p).getHandle().playerConnection;}
    static String hearts(double health){
        double value=Math.round(health*5)/10.0;
        return value==(long)value?Long.toString((long)value):String.format(Locale.ROOT,"%.1f",value);
    }
    static String healthText(double health,double maximum){
        return "§f"+hearts(health)+"§7/"+hearts(maximum)+" §c❤";
    }
    private String text(Fighter viewer,Fighter target){
        String crystals=target.gems>0?"§d§l◆ "+target.gems:"";
        return healthText(target.p.getHealth(),target.hero.health)+(crystals.isEmpty()?"":" §8· "+crystals);
    }
    void tick(Match match){
        if(r.now()%2!=0||match.ended)return;
        refresh(match);cooldowns(match);
        for(Fighter f:match.players){
            Double amount=healing.get(f.p.getUniqueId());
            if(amount==null)continue;
            if(!r.ready(f)){healing.remove(f.p.getUniqueId());continue;}
            if(r.now()<noticeUntil.getOrDefault(f.p.getUniqueId(),0))continue;
            healing.remove(f.p.getUniqueId());noticeUntil.put(f.p.getUniqueId(),r.now()+4);
            marker(f.p,"§a✚ §f+"+hearts(amount)+" §c❤");
            f.p.playSound(f.p.getLocation(),Sound.NOTE_PLING,0.3f,1.5f);
        }
    }
    static String cooldown(int ticks){return "§7ЛКМ §f"+String.format(Locale.ROOT,"%.1f",Math.max(0,ticks)/20.0)+"с";}
    void cooldowns(Match match){
        for(Fighter f:match.players)if(r.ready(f)&&f.hero.attackCd>0&&f.attackAt>r.now()&&r.now()>=noticeUntil.getOrDefault(f.p.getUniqueId(),0)){
            PlayerConnection c=connection(f.p);
            c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TIMES,(IChatBaseComponent)null,0,3,0));
            c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TITLE,new ChatComponentText("")));
            c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.SUBTITLE,new ChatComponentText(cooldown(f.attackAt-r.now()))));
        }
    }
    void refresh(Match match){
        if(match.ended)return;
        Map<String,Label> own=labels.get(match);
        if(own==null){own=new HashMap<String,Label>();labels.put(match,own);}
        Set<String> visible=new HashSet<String>();
        for(Fighter viewer:match.players)for(Fighter target:match.players){
            if(viewer==target||!viewer.p.isOnline()||!target.p.isOnline()||!target.alive())continue;
            if(viewer.p.getWorld()!=target.p.getWorld()||!viewer.p.canSee(target.p)||r.bushes.hiddenFrom(viewer,target))continue;
            if(viewer.p.getLocation().distanceSquared(target.p.getLocation())>(target.gems>0?48*48:28*28)||!r.line(viewer.p.getEyeLocation(),target.p.getEyeLocation()))continue;
            String key=viewer.p.getUniqueId()+"/"+target.p.getUniqueId(),next=text(viewer,target);
            visible.add(key);Location at=target.p.getLocation().add(0,2.15,0);
            Label label=own.get(key);
            if(label==null){label=new Label(viewer.p,at,next);own.put(key,label);}
            else label.update(at,next);
        }
        Iterator<Map.Entry<String,Label>> iterator=own.entrySet().iterator();
        while(iterator.hasNext()){Map.Entry<String,Label> e=iterator.next();if(!visible.contains(e.getKey())){e.getValue().remove();iterator.remove();}}
    }
    void hit(Fighter from,Fighter to,double damage,boolean lethal){
        if(!lethal&&r.now()<noticeUntil.getOrDefault(from.p.getUniqueId(),0))return;
        noticeUntil.put(from.p.getUniqueId(),r.now()+(lethal?10:4));
        marker(from.p,lethal?"§d✦ §f"+to.p.getName()+" §7побеждён":"§f✕ §7−"+hearts(damage)+" §c❤");
        from.p.playSound(from.p.getLocation(),lethal?Sound.LEVEL_UP:Sound.SUCCESSFUL_HIT,lethal?0.45f:0.35f,lethal?1.5f:1.6f);
    }
    void healed(Fighter caster,double amount){healing.put(caster.p.getUniqueId(),healing.getOrDefault(caster.p.getUniqueId(),0.0)+amount);}
    private static void marker(Player p,String text){
        PlayerConnection c=connection(p);
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TIMES,(IChatBaseComponent)null,0,5,3));
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TITLE,new ChatComponentText("")));
        c.sendPacket(new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.SUBTITLE,new ChatComponentText(text)));
    }
    void holding(Match match,int team){
        for(Fighter f:match.players)if(f.p.isOnline())f.p.playSound(f.p.getLocation(),Sound.NOTE_PLING,0.6f,f.team==team?1.5f:0.75f);
    }
    void countdown(Match match){
        if(match.rules.holding<0||match.rules.remaining>5||match.rules.remaining<1)return;
        for(Fighter f:match.players)if(f.p.isOnline()){
            f.p.playSound(f.p.getLocation(),f.team==match.rules.holding?Sound.NOTE_PLING:Sound.NOTE_BASS,0.65f,1.1f+(5-match.rules.remaining)*0.12f);
            connection(f.p).sendPacket(new PacketPlayOutChat(new ChatComponentText(r.hud(f)),(byte)2));
        }
    }
    void clear(Match match){
        Map<String,Label> own=labels.remove(match);if(own!=null)for(Label label:own.values())label.remove();
        for(Fighter f:match.players){noticeUntil.remove(f.p.getUniqueId());healing.remove(f.p.getUniqueId());}
    }
}
