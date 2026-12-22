package ru.mcapex.tiertests;

import net.minecraft.server.v1_8_R3.EntityTNTPrimed;
import net.minecraft.server.v1_8_R3.Packet;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityDestroy;
import net.minecraft.server.v1_8_R3.PacketPlayOutEntityTeleport;
import net.minecraft.server.v1_8_R3.PacketPlayOutSpawnEntity;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Replay-only packets. The playback world never contains live explosives. */
final class BwReplayEffects {
    private final Map<Integer,List<BwReplayFile.Tnt>> frames=new HashMap<>();
    private final Map<Integer,Visual> visible=new HashMap<>();

    private static final class Visual {
        final EntityTNTPrimed entity;
        int age;
        int lastTick;

        Visual(World world) { entity=new EntityTNTPrimed(((CraftWorld)world).getHandle()); }
    }

    BwReplayEffects(List<BwReplayFile.Tnt> samples) {
        for (BwReplayFile.Tnt sample:samples) frames.computeIfAbsent(sample.frame,ignored->new ArrayList<>()).add(sample);
    }

    void show(Player player,World world,int frame,int wallTick) {
        for (BwReplayFile.Tnt sample:frames.getOrDefault(frame,Collections.emptyList())) {
            if (sample.id==BwReplayFile.BLAST) continue;
            Visual visual=visible.get(sample.id);
            boolean spawn=visual==null || visual.age>=60;
            if (spawn) {
                if (visual!=null) send(player,new PacketPlayOutEntityDestroy(visual.entity.getId()));
                visual=new Visual(world);
                visible.put(sample.id,visual);
            }
            visual.age++;
            visual.lastTick=wallTick;
            visual.entity.setLocation(sample.x,sample.y,sample.z,0,0);
            send(player,spawn ? new PacketPlayOutSpawnEntity(visual.entity,50) : new PacketPlayOutEntityTeleport(visual.entity));
        }
        visible.values().removeIf(visual->{
            if (visual.lastTick==wallTick) return false;
            send(player,new PacketPlayOutEntityDestroy(visual.entity.getId()));
            return true;
        });
    }

    void playBlasts(Player player,World world,int first,int last) {
        for (int frame=first;frame<=last;frame++) for (BwReplayFile.Tnt sample:frames.getOrDefault(frame,Collections.emptyList())) {
            if (sample.id!=BwReplayFile.BLAST) continue;
            Location at=new Location(world,sample.x,sample.y,sample.z);
            if (player.getLocation().distanceSquared(at)>128*128) continue;
            player.playEffect(at,Effect.EXPLOSION_LARGE,0);
            player.playSound(at,Sound.EXPLODE,3,1);
        }
    }

    void clear(Player player) {
        if (player.isOnline()) for (Visual visual:visible.values()) send(player,new PacketPlayOutEntityDestroy(visual.entity.getId()));
        visible.clear();
    }

    private static void send(Player viewer,Packet<?> packet) {
        ((CraftPlayer)viewer).getHandle().playerConnection.sendPacket(packet);
    }
}
