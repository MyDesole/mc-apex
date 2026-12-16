package ru.mcapex.tiertests;

import java.nio.file.Path;
import java.util.Arrays;
import net.md_5.bungee.api.chat.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

final class BwReplayView {
    final Player player;
    final World world;
    final Path directory;
    private final BwReplayFile replay;
    private final Location returnTo;
    private final GameMode oldMode;
    private final boolean oldFlight, oldFlying;
    private final Ghost[] ghosts;
    private final short[][] worn;
    private final int[] previousBlocks;
    private boolean paused;
    private int tick, editCursor, lastShown=-1;

    BwReplayView(Player player,World world,Path directory,BwReplayFile replay) {
        this.player=player; this.world=world; this.directory=directory; this.replay=replay;
        returnTo=player.getLocation(); oldMode=player.getGameMode();
        oldFlight=player.getAllowFlight(); oldFlying=player.isFlying();
        ghosts=new Ghost[replay.actors.size()]; worn=new short[ghosts.length][5];
        previousBlocks=new int[replay.edits.size()];
    }

    boolean enter() {
        world.setAutoSave(false); world.setPVP(false); world.setSpawnFlags(false,false);
        world.setGameRuleValue("doMobSpawning","false");
        world.setGameRuleValue("doDaylightCycle","false");
        world.setGameRuleValue("doFireTick","false");
        world.setGameRuleValue("randomTickSpeed","0");
        for (Entity entity:world.getEntities()) if (!(entity instanceof Player)) entity.remove();
        Location spawn=world.getSpawnLocation();
        outer: for (BwReplayFile.Pose[] frame:replay.frames) for (BwReplayFile.Pose pose:frame) {
            if (pose!=null) {
                spawn=new Location(world,pose.x,pose.y+3,pose.z,pose.yaw,20);
                break outer;
            }
        }
        player.setGameMode(GameMode.SPECTATOR);
        if (!player.teleport(spawn)) return false;
        controls();
        return true;
    }

    void controls() {
        TextComponent controls=new TextComponent("§dBedWars §8· ");
        button(controls,"§eПауза  ","pause");
        button(controls,"§b−10 сек  ","back");
        button(controls,"§b+10 сек  ","forward");
        button(controls,"§cВыйти","exit");
        player.spigot().sendMessage(controls);
    }

    private void button(TextComponent row,String title,String action) {
        TextComponent text=new TextComponent(title);
        text.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/bwreplay "+action));
        row.addExtra(text);
    }

    void toggle() {
        if (tick>=end()) tick=0;
        paused=!paused;
    }

    void seek(int seconds) {
        tick=Math.min(end(),Math.max(0,tick+seconds*20));
        lastShown=-1;
    }

    private int end() { return (replay.frames.size()-1)*BwReplayFile.STEP; }

    void tick() {
        int frame=tick/BwReplayFile.STEP;
        if (!syncBlocks(frame)) return;
        render(frame,tick%BwReplayFile.STEP/(float)BwReplayFile.STEP);
        if (lastShown!=frame && (frame%5==0 || frame==replay.frames.size()-1)) {
            FbHud.actionBar(player,"§dРеплей §f"+seconds(tick/20)+" §7/ "+seconds(replay.duration())
                    +(paused?" §eПауза":""));
        }
        lastShown=frame;
        if (tick==end()) paused=true;
        if (!paused) tick++;
    }

    private String seconds(int seconds) { return String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60); }

    private boolean syncBlocks(int frame) {
        int limit=192;
        while (editCursor>0 && replay.edits.get(editCursor-1).frame>frame) {
            if (limit--==0) return false;
            BwReplayFile.Edit edit=replay.edits.get(--editCursor);
            Block block=world.getBlockAt(edit.x,edit.y,edit.z);
            set(block,previousBlocks[editCursor]);
        }
        while (editCursor<replay.edits.size() && replay.edits.get(editCursor).frame<=frame) {
            if (limit--==0) return false;
            BwReplayFile.Edit edit=replay.edits.get(editCursor);
            Block block=world.getBlockAt(edit.x,edit.y,edit.z);
            previousBlocks[editCursor++]=block.getTypeId()*16+(block.getData()&15);
            set(block,edit.state);
        }
        return true;
    }

    private void set(Block block,int state) {
        block.setTypeIdAndData(state>>>4,(byte)(state&15),false);
    }

    private void render(int frame,float fraction) {
        BwReplayFile.Pose[] now=replay.frames.get(frame);
        BwReplayFile.Pose[] next=replay.frames.get(Math.min(frame+1,replay.frames.size()-1));
        for (int i=0;i<ghosts.length;i++) {
            BwReplayFile.Pose pose=i<now.length?now[i]:null;
            Ghost ghost=ghosts[i];
            if (pose==null) {
                if (ghost!=null) ghost.remove();
                continue;
            }
            if (ghost==null) {
                BwReplayFile.Actor actor=replay.actors.get(i);
                ghost=new Ghost(player,world,actor.name,actor.textures);
                ghosts[i]=ghost;
            }
            if (!ghost.alive()) {
                ghost.spawn(pose.x,pose.y,pose.z,pose.yaw,item(pose.gear[0]));
                Arrays.fill(worn[i],(short)-1);
            }
            BwReplayFile.Pose after=i<next.length?next[i]:null;
            float x=pose.x,y=pose.y,z=pose.z,yaw=pose.yaw,pitch=pose.pitch;
            if (after!=null && Math.abs(after.x-x)<5 && Math.abs(after.y-y)<5 && Math.abs(after.z-z)<5) {
                x+=(after.x-x)*fraction; y+=(after.y-y)*fraction; z+=(after.z-z)*fraction;
                yaw+=((after.yaw-yaw+540)%360-180)*fraction;
                pitch+=(after.pitch-pitch)*fraction;
            }
            ghost.move(x,y,z,yaw,pitch,(pose.flags&1)!=0,(pose.flags&2)!=0);
            for (int slot=0;slot<5;slot++) if (pose.gear[slot]!=worn[i][slot]) {
                worn[i][slot]=pose.gear[slot];
                ghost.equip(slot,item(pose.gear[slot]));
            }
            if (lastShown!=frame && !paused) {
                if ((pose.flags&4)!=0) ghost.swing();
                if ((pose.flags&8)!=0) ghost.status(2);
            }
        }
    }

    private ItemStack item(short encoded) {
        int id=(encoded&65535)>>>4;
        Material material=Material.getMaterial(id);
        return material==null || material==Material.AIR ? null : new ItemStack(material,1,(short)(encoded&15));
    }

    void close(boolean teleport) {
        for (Ghost ghost:ghosts) if (ghost!=null) ghost.remove();
        if (!player.isOnline() || !teleport && player.getGameMode()!=GameMode.SPECTATOR) return;
        if (teleport && player.getWorld()==world && !player.teleport(returnTo)) {
            World hub=Bukkit.getWorld("world");
            if (hub!=null) player.teleport(hub.getSpawnLocation());
        }
        player.setGameMode(oldMode); player.setAllowFlight(oldFlight); player.setFlying(oldFlight&&oldFlying);
    }
}
