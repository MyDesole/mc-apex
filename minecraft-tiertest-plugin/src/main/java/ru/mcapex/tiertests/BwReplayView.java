package ru.mcapex.tiertests;

import java.nio.file.Path;
import java.util.Arrays;
import net.md_5.bungee.api.chat.*;
import org.bukkit.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scoreboard.Scoreboard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

final class BwReplayView {
    final Player player;
    final World world;
    final Path directory;
    final BwReplayFile replay;
    final Location returnTo;
    private final GameMode oldMode;
    private final boolean oldFlight, oldFlying;
    private final float oldFlySpeed;
    private final ItemStack[] oldContents,oldArmor;
    private final int oldSlot;
    private final Scoreboard oldScoreboard;
    private FbHud.Sidebar sidebar;
    private final BwReplayTimeline timeline;
    private final BwReplayEffects effects;
    private int follow=-1, attached=-1, wallTick;
    private boolean seekPending=true;
    private int speedStep=2, flightStep=1;
    private static final double[] SPEEDS={0.25,0.5,1,1.5,2,4};
    private static final float[] FLIGHT={0.05f,0.1f,0.2f,0.35f,0.55f};
    private final Ghost[] ghosts;
    private final short[][] worn;
    private boolean paused;
    private double tick;
    private int lastShown=-1;

    BwReplayView(Player player,World world,Path directory,BwReplayFile replay) {
        this(player,world,directory,replay,player.getLocation());
    }

    BwReplayView(Player player,World world,Path directory,BwReplayFile replay,Location returnTo) {
        this.player=player; this.world=world; this.directory=directory; this.replay=replay;
        this.returnTo=returnTo; oldMode=player.getGameMode();
        oldFlight=player.getAllowFlight(); oldFlying=player.isFlying();
        oldFlySpeed=player.getFlySpeed();
        oldContents=player.getInventory().getContents(); oldArmor=player.getInventory().getArmorContents();
        oldSlot=player.getInventory().getHeldItemSlot();
        oldScoreboard=player.getScoreboard();
        ghosts=new Ghost[replay.actors.size()]; worn=new short[ghosts.length][5];
        timeline=new BwReplayTimeline(replay.edits);
        effects=new BwReplayEffects(replay.tnt);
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
        if (!player.teleport(spawn)) return false;
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(true); player.setFlying(true);
        player.setFlySpeed(FLIGHT[flightStep]);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        hotbar();
        player.getInventory().setHeldItemSlot(0);
        sidebar=new FbHud.Sidebar(player);
        if (replay.war!=null) player.sendMessage("§dКВ #"+replay.war.id+" · раунд "+replay.war.round+" · "+replay.arena);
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

    void hotbar() {
        player.getInventory().setItem(0,control(paused?Material.EMERALD:Material.REDSTONE_TORCH_ON,paused?"Продолжить":"Пауза"));
        player.getInventory().setItem(1,control(Material.ARROW,"Назад на 10 секунд"));
        player.getInventory().setItem(2,control(Material.WATCH,"Перейти ко времени"));
        player.getInventory().setItem(3,control(Material.ARROW,"Вперёд на 10 секунд"));
        player.getInventory().setItem(4,control(Material.COMPASS,"Игроки и камера"));
        player.getInventory().setItem(5,control(Material.SUGAR,"Скорость записи · "+SPEEDS[speedStep]+"×"));
        player.getInventory().setItem(6,control(Material.FEATHER,"Скорость полёта · "+(flightStep+1)+" / "+FLIGHT.length));
        if (replay.war!=null) player.getInventory().setItem(7,control(Material.BOOK,"Следующий раунд КВ"));
        player.getInventory().setItem(8,control(Material.BARRIER,"Выйти из реплея"));
    }

    private ItemStack control(Material type,String title) {
        ItemStack item=new ItemStack(type);
        ItemMeta meta=item.getItemMeta(); meta.setDisplayName("§d"+title);
        meta.setLore(java.util.Collections.singletonList("§7ПКМ · использовать"));
        item.setItemMeta(meta);
        return item;
    }

    void toggle() {
        if (tick>=end()) { seekTo(0); paused=false; }
        else paused=!paused;
        hotbar();
    }

    void seek(int seconds) { seekTo((int)(tick/20)+seconds); }
    void seekTo(int seconds) { seekTick(Math.max(0,Math.min(end(),(long)seconds*20))); }
    void seekPercent(int percent) { seekTick(end()*percent/100.0); }
    float progress() { return end()==0?0:(float)(tick/end()); }
    int duration() { return end()/20; }
    int time() { return (int)(tick/20); }
    private void seekTick(double to) {
        tick=to;
        seekPending=true;
    }

    void speed(boolean slower) { speedStep=Math.floorMod(speedStep+(slower?-1:1),SPEEDS.length); hotbar(); }
    void flight(boolean slower) {
        flightStep=Math.floorMod(flightStep+(slower?-1:1),FLIGHT.length);
        player.setFlySpeed(FLIGHT[flightStep]); hotbar();
    }

    private int end() { return (replay.frames.size()-1)*BwReplayFile.STEP; }
    private int frame() { return (int)(tick/BwReplayFile.STEP); }
    private BwReplayFile.Pose pose(int actor) {
        BwReplayFile.Pose[] poses=replay.frames.get(frame());
        return actor>=0 && actor<poses.length?poses[actor]:null;
    }

    boolean active(int actor) { return pose(actor)!=null; }
    boolean following() { return follow>=0; }
    void freeCamera() {
        follow=-1;
        detachCamera();
    }
    private void detachCamera() {
        if (attached>=0 && player.isOnline()) FbCamera.reset(player);
        attached=-1;
    }

    void target(int actor,boolean spectate) {
        BwReplayFile.Pose at=pose(actor);
        if (at==null) { player.sendMessage("§7Игрока сейчас нет в кадре."); return; }
        freeCamera();
        Location to=new Location(world,at.x,at.y+(spectate?1:3),at.z,at.yaw,at.pitch);
        if (!player.teleport(to)) return;
        if (spectate) follow=actor;
    }

    private void camera() {
        if (follow<0) return;
        BwReplayFile.Pose at=pose(follow);
        Ghost ghost=ghosts[follow];
        if (at==null || ghost==null || !ghost.alive()) { detachCamera(); return; }
        Location position=new Location(world,at.x,at.y+1,at.z,at.yaw,at.pitch);
        if (player.getLocation().distanceSquared(position)>24*24) {
            if (!player.teleport(position)) { freeCamera(); return; }
            attached=-1;
        }
        if (attached!=ghost.id()) { FbCamera.attach(player,ghost.id()); attached=ghost.id(); }
    }

    void tick() {
        wallTick++;
        int frame=frame();
        if (!timeline.show(world,frame)) {
            if (wallTick%10==0) FbHud.actionBar(player,"§7Перемотка · §f"+seconds(time()));
            return;
        }
        if (follow>=0 && pose(follow)==null) detachCamera();
        render(frame,(float)(tick%BwReplayFile.STEP/BwReplayFile.STEP));
        camera();
        effects.show(player,world,frame,wallTick);
        if (!seekPending && frame>lastShown && !paused) effects.playBlasts(player,world,lastShown+1,frame);
        if (seekPending || wallTick%10==0 || (frame!=lastShown && frame==replay.frames.size()-1)) {
            FbHud.actionBar(player,"§dРеплей §f"+seconds(time())+" §7/ "+seconds(duration())
                    +(paused?" §eПауза":" §d"+SPEEDS[speedStep]+"×"));
            updateSidebar(frame);
        }
        seekPending=false;
        lastShown=frame;
        if (tick>=end()) {
            if (!paused) { paused=true; hotbar(); }
        } else if (!paused) tick=Math.min(end(),tick+SPEEDS[speedStep]);
    }

    private void updateSidebar(int frame) {
        if (sidebar==null) return;
        List<String> rows=new ArrayList<>();
        rows.add("§7"+replay.arena);
        rows.add("§f"+seconds(time())+" §7/ "+seconds(duration()));
        if (replay.war!=null) {
            rows.add("§dКВ #"+replay.war.id+" · раунд "+replay.war.round);
            if (replay.seriesScore!=null) rows.add(replay.seriesScore);
        }
        Map.Entry<Integer,List<String>> state=replay.scoreboards.floorEntry(frame);
        if (state!=null) rows.addAll(state.getValue());
        else if (!replay.winner.isEmpty()) rows.add("§7Итог: §f"+replay.winner);
        sidebar.show("§d§lBED WARS §8· §fРЕПЛЕЙ",rows);
    }

    static String seconds(int seconds) { return String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60); }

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
                ghost.spawn(pose.x,pose.y,pose.z,pose.yaw,item(pose.gear[0]),60);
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
            if (lastShown!=frame && !paused && !seekPending) {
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
        freeCamera();
        effects.clear(player);
        for (Ghost ghost:ghosts) if (ghost!=null) ghost.remove();
        player.getInventory().setContents(oldContents);
        player.getInventory().setArmorContents(oldArmor);
        player.getInventory().setHeldItemSlot(oldSlot);
        if (player.isOnline() && sidebar!=null) player.setScoreboard(oldScoreboard);
        player.setFlySpeed(oldFlySpeed);
        if (!player.isOnline()) return;
        if (teleport && player.getWorld()==world && !player.teleport(returnTo)) {
            World hub=Bukkit.getWorld("world");
            if (hub!=null) player.teleport(hub.getSpawnLocation());
        }
        player.setGameMode(oldMode); player.setAllowFlight(oldFlight); player.setFlying(oldFlight&&oldFlying);
    }
}
