package ru.mcapex.combatwindow;

import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.event.events.FlagEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.PacketEvents;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketListenerAbstract;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketListenerPriority;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketReceiveEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.PacketSendEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.packettype.PacketType;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.util.Vector3d;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerExplosion;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.google.gson.Gson;
import dev.revere.alley.AlleyPlugin;
import dev.revere.alley.core.profile.Profile;
import dev.revere.alley.core.profile.ProfileService;
import dev.revere.alley.feature.match.Match;
import dev.revere.alley.feature.match.MatchState;
import dev.revere.alley.feature.match.model.internal.MatchGamePlayer;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.v1_8_R3.AxisAlignedBB;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** One scheduled session. Observers capture combat metadata without changing events or packets. */
public final class CombatWindow extends JavaPlugin implements Listener {
    private static final long MAX_ROWS_PER_WINDOW = 100_000;
    private static final long ROW_WINDOW_MS = TimeUnit.MINUTES.toMillis(10);
    private static final long MAX_DURATION_MS = TimeUnit.HOURS.toMillis(4);
    private final ArrayBlockingQueue<Map<String, Object>> rows = new ArrayBlockingQueue<>(4096);
    private final AtomicLong offered = new AtomicLong();
    private final AtomicLong currentWindowRows = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong outgoingDecodeErrors = new AtomicLong();
    private final long monotonicOrigin = System.nanoTime();
    private volatile Players observed = new Players();
    private volatile boolean recording;
    private volatile boolean finished;
    private volatile boolean writeFailed;
    private long start;
    private long end;
    private long sessionStart;
    private long rowWindow;
    private long tick;
    private long previousTick;
    private int duelTicks;
    private int bedWarsTicks;
    private BukkitTask pulse;
    private PacketListenerAbstract packets;
    private ProfileService profiles;
    private BedWars bedWars;

    @Override public void onEnable() {
        reloadConfig();
        start = Instant.parse(getConfig().getString("start-utc", "1970-01-01T00:00:00Z")).toEpochMilli();
        end = Instant.parse(getConfig().getString("end-utc", "1970-01-01T00:00:00Z")).toEpochMilli();
        if (end <= start || end - start > MAX_DURATION_MS || end <= System.currentTimeMillis()) {
            getLogger().info("No pending combat recording window.");
            return;
        }
        profiles = AlleyPlugin.getInstance().getService(ProfileService.class);
        bedWars = Bukkit.getServicesManager().load(BedWars.class);
        if (profiles == null || bedWars == null) throw new IllegalStateException("Alley or BedWars API unavailable");
        pulse = Bukkit.getScheduler().runTaskTimer(this, this::onTick, 1L, 1L);
        getLogger().info("Combat recording scheduled " + Instant.ofEpochMilli(start) + " to " + Instant.ofEpochMilli(end)
                + " for unranked one-on-one duels and BedWars.");
    }

    private void begin() {
        sessionStart = System.currentTimeMillis();
        rowWindow = sessionStart;
        Path directory = getDataFolder().toPath();
        try {
            Files.createDirectories(directory);
            Path output = directory.resolve("combat-" + sessionStart + ".jsonl");
            BufferedWriter writer = Files.newBufferedWriter(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            Thread worker = new Thread(() -> write(writer), "APEX combat trace writer");
            worker.setDaemon(true);
            worker.start();
        } catch (IOException error) {
            throw new IllegalStateException("Unable to create combat trace", error);
        }
        recording = true;
        emit("begin", "start_ms", start, "end_ms", end);
        Bukkit.getPluginManager().registerEvents(this, this);
        packets = new PacketListenerAbstract(PacketListenerPriority.MONITOR) {
            @Override public void onPacketReceive(PacketReceiveEvent event) {
                if (!recording || event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
                UUID id = event.getUser().getUUID();
                Players snapshot = observed;
                State attacker = snapshot.byUuid.get(id);
                if (attacker == null) return;
                WrapperPlayClientInteractEntity hit = new WrapperPlayClientInteractEntity(event);
                if (hit.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
                State target = snapshot.byEntity.get(hit.getEntityId());
                if (opponents(attacker, target)) {
                    attack("packet", attacker, target, snapshot,
                            "cancelled_packet", event.isCancelled());
                } else if (target == null) {
                    // A client can still send the previous target's ID after a death or respawn.
                    // Record that ID without treating it as a valid hit or naming another entity.
                    emit("unknown_target", "tick", snapshot.tick, "mode", attacker.mode.label,
                            "attacker", attacker.name, "target_id", hit.getEntityId(),
                            "cancelled_packet", event.isCancelled());
                }
            }
            @Override public void onPacketSend(PacketSendEvent event) {
                if (!recording) return;
                var type = event.getPacketType();
                if (type != PacketType.Play.Server.PLAYER_POSITION_AND_LOOK
                        && type != PacketType.Play.Server.ENTITY_VELOCITY
                        && type != PacketType.Play.Server.EXPLOSION) return;
                Players snapshot = observed;
                State player = snapshot.byUuid.get(event.getUser().getUUID());
                if (player == null || !"bedwars".equals(player.mode.label)) return;
                try {
                    recordOutgoing(event, snapshot, player);
                } catch (RuntimeException error) {
                    outgoingDecodeErrors.incrementAndGet();
                }
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(packets);
        GrimAPIProvider.get().getEventBus().get(FlagEvent.class).onFlagSupplier(
                GrimAPIProvider.get().getGrimPlugin(this), (user, check, verbose, cancelled) -> {
                    String name = check.getCheckName();
                    if (recording && ("Reach".equals(name) || "Hitboxes".equals(name))) {
                        Players snapshot = observed;
                        State attacker = snapshot.byUuid.get(user.getUniqueId());
                        if (attacker != null) emit("grim", "tick", snapshot.tick, "mode", attacker.mode.label,
                                "attacker", attacker.name, "check", name, "flag_cancelled", cancelled);
                    }
                    return cancelled;
                }, 1000, false);
        getLogger().info("Combat recording started.");
    }

    private void recordOutgoing(PacketSendEvent event, Players snapshot, State player) {
        var type = event.getPacketType();
        if (type == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) {
            var position = new WrapperPlayServerPlayerPositionAndLook(event);
            Map<String, Object> output = outgoing("position_correction", event, snapshot, player);
            put(output, "x", position.getX(), "y", position.getY(), "z", position.getZ(),
                    "yaw", position.getYaw(), "pitch", position.getPitch(),
                    "relative_mask", Byte.toUnsignedInt(position.getRelativeMask()));
            offer(output);
            return;
        }

        Vector3d velocity;
        Map<String, Object> output;
        if (type == PacketType.Play.Server.ENTITY_VELOCITY) {
            var packet = new WrapperPlayServerEntityVelocity(event);
            if (packet.getEntityId() != player.entity) return;
            velocity = packet.getVelocity();
            output = outgoing("player_velocity", event, snapshot, player);
        } else {
            var explosion = new WrapperPlayServerExplosion(event);
            velocity = explosion.getKnockback();
            if (velocity == null || (velocity.getX() == 0 && velocity.getY() == 0 && velocity.getZ() == 0)) return;
            output = outgoing("explosion_velocity", event, snapshot, player);
        }
        put(output, "vx", velocity.getX(), "vy", velocity.getY(), "vz", velocity.getZ());
        offer(output);
    }

    private Map<String, Object> outgoing(String type, PacketSendEvent event, Players snapshot, State player) {
        return row(type, "tick", snapshot.tick, "mode", player.mode.label,
                "player", player.name, "entity_id", player.entity, "ping_ms", player.ping,
                "observed_x", player.x, "observed_y", player.y, "observed_z", player.z,
                "health", player.health, "no_damage_ticks", player.noDamage,
                "sample_age_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - snapshot.sampleNanos),
                "cancelled_packet", event.isCancelled());
    }

    private Mode mode(Player player) {
        IArena arena = bedWars.getArenaUtil().getArenaByPlayer(player);
        if (arena != null && arena.getStatus() == GameState.playing && !arena.isSpectator(player)) {
            Object team = arena.getTeam(player);
            if (team != null) return new Mode("bedwars", arena, team);
        }
        Profile profile = profiles.getProfiles().get(player.getUniqueId());
        Match match = profile == null ? null : profile.getMatch();
        if (match == null || match.isRanked() || match.getState() != MatchState.RUNNING
                || match.getParticipants().size() != 2
                || match.getParticipants().stream().anyMatch(team -> team.getPlayers().size() != 1)) return null;
        MatchGamePlayer participant = match.getGamePlayer(player);
        return participant == null || participant.isDead() || participant.isEliminated()
                ? null : new Mode("duel", match, match.getParticipant(player));
    }

    private void onTick() {
        long wall = System.currentTimeMillis();
        if (wall >= end || writeFailed) {
            stop();
            return;
        }
        if (wall < start) return;
        try {
            if (!recording) begin();
            if (wall - rowWindow >= ROW_WINDOW_MS) {
                rowWindow = wall;
                currentWindowRows.set(0);
            }
            Players snapshot = new Players();
            snapshot.tick = ++tick;
            int duelCount = 0;
            int bedWarsCount = 0;
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.hasMetadata("NPC")) continue;
                Mode mode = mode(player);
                if (mode == null) continue;
                State state = new State(player, mode);
                snapshot.byUuid.put(player.getUniqueId(), state);
                snapshot.byEntity.put(player.getEntityId(), state);
                if ("duel".equals(mode.label)) duelCount++;
                if ("bedwars".equals(mode.label)) bedWarsCount++;
            }
            if (duelCount > 0) duelTicks++;
            if (bedWarsCount > 0) bedWarsTicks++;
            long now = System.nanoTime();
            long gap = previousTick == 0 ? 0 : TimeUnit.NANOSECONDS.toMillis(now - previousTick);
            snapshot.sampleNanos = now;
            observed = snapshot;
            previousTick = now;
            if (gap > 75 && (duelCount > 0 || bedWarsCount > 0)) {
                emit("slow_tick", "tick", tick, "gap_ms", gap, "duel_players", duelCount, "bedwars_players", bedWarsCount);
            }
        } catch (RuntimeException | LinkageError error) {
            getLogger().log(java.util.logging.Level.SEVERE, "Combat recording stopped after a diagnostic error", error);
            stop();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void firstDamage(EntityDamageByEntityEvent event) {
        damage("damage_first", event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void lastDamage(EntityDamageByEntityEvent event) {
        damage("damage_monitor", event);
    }

    private void damage(String type, EntityDamageByEntityEvent event) {
        if (!recording || event.getCause() != DamageCause.ENTITY_ATTACK
                || !(event.getDamager() instanceof Player) || !(event.getEntity() instanceof Player)) return;
        Players snapshot = observed;
        State attacker = snapshot.byEntity.get(event.getDamager().getEntityId());
        State target = snapshot.byEntity.get(event.getEntity().getEntityId());
        if (!opponents(attacker, target)) return;
        attack(type, new State((Player) event.getDamager(), attacker.mode),
                new State((Player) event.getEntity(), target.mode), snapshot,
                "cancelled_damage", event.isCancelled(), "base_damage", event.getDamage(),
                "final_damage", event.getFinalDamage(), "event", System.identityHashCode(event));
    }

    private static boolean opponents(State a, State b) {
        return a != null && b != null && a != b && a.world.equals(b.world)
                && a.mode.match == b.mode.match && a.mode.team != null && b.mode.team != null
                && !a.mode.team.equals(b.mode.team);
    }

    private void attack(String type, State a, State b, Players snapshot, Object... extra) {
        Map<String, Object> row = row(type, "tick", snapshot.tick, "mode", a.mode.label,
                "attacker", a.name, "victim", b.name, "target_id", b.entity, "attacker_ping", a.ping,
                "victim_ping", b.ping, "dx", b.x-a.x, "dy", b.y-a.y, "dz", b.z-a.z,
                "attacker_yaw", a.yaw, "attacker_pitch", a.pitch, "victim_yaw", b.yaw,
                "victim_vx", b.vx, "victim_vy", b.vy, "victim_vz", b.vz,
                "eye_to_box", distance(a, b.box), "victim_health", b.health,
                "victim_no_damage_ticks", b.noDamage, "victim_spawn_protection", b.spawnProtection,
                "sample_age_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - snapshot.sampleNanos));
        put(row, extra);
        offer(row);
    }

    private static double distance(State a, AxisAlignedBB box) {
        double x = Math.max(0, Math.max(box.a - a.x, a.x - box.d));
        double y = Math.max(0, Math.max(box.b - a.eyeY, a.eyeY - box.e));
        double z = Math.max(0, Math.max(box.c - a.z, a.z - box.f));
        return Math.sqrt(x*x+y*y+z*z);
    }

    private Map<String, Object> row(String type, Object... fields) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("type", type);
        output.put("epoch_ms", System.currentTimeMillis());
        output.put("elapsed_us", TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - monotonicOrigin));
        put(output, fields);
        return output;
    }

    private static void put(Map<String, Object> output, Object... fields) {
        for (int i = 0; i < fields.length; i += 2) output.put((String) fields[i], fields[i + 1]);
    }

    private void emit(String type, Object... fields) {
        offer(row(type, fields));
    }

    private void offer(Map<String, Object> row) {
        offered.incrementAndGet();
        if (currentWindowRows.incrementAndGet() > MAX_ROWS_PER_WINDOW || !rows.offer(row)) dropped.incrementAndGet();
    }

    private void write(BufferedWriter writer) {
        Gson gson = new Gson();
        List<Map<String, Object>> batch = new ArrayList<>(256);
        try (BufferedWriter output = writer) {
            long lastFlush = System.nanoTime();
            while (!finished || !rows.isEmpty()) {
                Map<String, Object> first = rows.poll(1, TimeUnit.SECONDS);
                if (first != null) {
                    batch.add(first);
                    rows.drainTo(batch, 255);
                    for (Map<String, Object> entry : batch) {
                        output.write(gson.toJson(entry));
                        output.newLine();
                    }
                    batch.clear();
                }
                if (System.nanoTime() - lastFlush >= TimeUnit.SECONDS.toNanos(3)) {
                    output.flush();
                    lastFlush = System.nanoTime();
                }
            }
            output.write(gson.toJson(row("end", "duel_ticks", duelTicks, "bedwars_ticks", bedWarsTicks,
                    "offered", offered.get(), "dropped", dropped.get(),
                    "outgoing_decode_errors", outgoingDecodeErrors.get(), "started_ms", sessionStart)));
            output.newLine();
        } catch (IOException | InterruptedException | RuntimeException error) {
            writeFailed = true;
            getLogger().log(java.util.logging.Level.SEVERE, "Could not write combat trace", error);
        }
    }

    private void stop() {
        if (pulse != null) pulse.cancel();
        if (!recording) return;
        recording = false;
        observed = new Players();
        HandlerList.unregisterAll((Listener) this);
        if (packets != null) PacketEvents.getAPI().getEventManager().unregisterListener(packets);
        GrimAPIProvider.get().getEventBus().unregisterAllListeners(GrimAPIProvider.get().getGrimPlugin(this));
        finished = true;
        getLogger().info("Combat recording ended. Rows submitted=" + offered.get() + ", dropped=" + dropped.get());
    }

    @Override public void onDisable() {
        stop();
    }

    private static final class Players {
        final Map<UUID, State> byUuid = new HashMap<>();
        final Map<Integer, State> byEntity = new HashMap<>();
        long tick;
        long sampleNanos;
    }

    private static final class Mode {
        final String label;
        final Object match, team;

        Mode(String label, Object match, Object team) {
            this.label = label;
            this.match = match;
            this.team = team;
        }
    }

    private static final class State {
        final String name;
        final int entity, ping, noDamage, spawnProtection;
        final UUID world;
        final Mode mode;
        final double x, y, z, eyeY, vx, vy, vz, health;
        final float yaw, pitch;
        final AxisAlignedBB box;

        State(Player player, Mode mode) {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            name = player.getName();
            entity = handle.getId();
            world = player.getWorld().getUID();
            this.mode = mode;
            ping = handle.ping;
            noDamage = player.getNoDamageTicks();
            spawnProtection = handle.invulnerableTicks;
            x = handle.locX;
            y = handle.locY;
            z = handle.locZ;
            eyeY = y + handle.getHeadHeight();
            vx = handle.motX;
            vy = handle.motY;
            vz = handle.motZ;
            health = player.getHealth();
            yaw = handle.yaw;
            pitch = handle.pitch;
            box = handle.getBoundingBox();
        }
    }
}
