package ru.mcapex.rift;

import java.util.*;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import net.minecraft.server.v1_8_R3.*;
import ru.mcapex.rift.ApexRift.Fighter;
import ru.mcapex.rift.ApexRift.Match;

/** A private, invisible packet-only wither supplies the legacy 1.8 boss bar. */
final class MatchBar {
    private final ApexRift r;
    private final Map<Match,Map<UUID,EntityWither>> bars=new HashMap<Match,Map<UUID,EntityWither>>();
    MatchBar(ApexRift r){this.r=r;}
    static String title(int seconds){
        int left=Math.max(0,Round.LIMIT-seconds);
        return "§d§lGemRush §8· §fДо конца: "+(left<=60?"§c":"§d")+String.format(Locale.ROOT,"%02d:%02d",left/60,left%60);
    }
    void tick(Match match){
        if(match.ended||!match.started||r.now()%2!=0)return;
        Map<UUID,EntityWither> own=bars.get(match);
        if(own==null){own=new HashMap<UUID,EntityWither>();bars.put(match,own);}
        String text=title(match.rules.seconds);
        for(Fighter f:match.players){
            Player p=f.p;if(!p.isOnline())continue;
            EntityWither bar=own.get(p.getUniqueId());boolean fresh=bar==null;
            if(fresh){
                bar=new EntityWither(((CraftWorld)p.getWorld()).getHandle());bar.setInvisible(true);bar.setCustomNameVisible(false);
                own.put(p.getUniqueId(),bar);
            }
            Location at=p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(24));
            bar.setPosition(at.getX(),at.getY(),at.getZ());
            PlayerConnection connection=((CraftPlayer)p).getHandle().playerConnection;
            if(fresh||!text.equals(bar.getCustomName())){
                bar.setCustomName(text);bar.setHealth(Math.max(1,300f*(Round.LIMIT-match.rules.seconds)/Round.LIMIT));
                if(fresh)connection.sendPacket(new PacketPlayOutSpawnEntityLiving(bar));
                else connection.sendPacket(new PacketPlayOutEntityMetadata(bar.getId(),bar.getDataWatcher(),true));
            }
            if(!fresh)connection.sendPacket(new PacketPlayOutEntityTeleport(bar));
        }
    }
    boolean active(Match m,Player p){Map<UUID,EntityWither> own=bars.get(m);return own!=null&&own.containsKey(p.getUniqueId());}
    void clear(Match match){
        Map<UUID,EntityWither> own=bars.remove(match);if(own==null)return;
        for(Fighter f:match.players){EntityWither bar=own.get(f.p.getUniqueId());if(bar!=null&&f.p.isOnline())((CraftPlayer)f.p).getHandle().playerConnection.sendPacket(new PacketPlayOutEntityDestroy(bar.getId()));}
    }
}
