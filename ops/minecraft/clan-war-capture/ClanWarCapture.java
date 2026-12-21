import com.sun.tools.attach.VirtualMachine;
import java.lang.instrument.*;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import jdk.jfr.*;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

public final class ClanWarCapture extends BukkitRunnable implements Listener {
    private static final String PACKETS = "ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.";
    private final Path output;
    private final Plugin wars;
    private final Plugin combat;
    private final Field active;
    private final Method scope;
    private final Method tick;
    private final Method stopTrace;
    private final long expires = System.nanoTime() + TimeUnit.DAYS.toNanos(7);
    private Set<String> fighters = Set.of();
    private Recording recording;
    private volatile boolean closed;
    private Object war;
    private long started;
    private long lastTick;
    private int tailTicks;

    public static void main(String[] args) throws Exception {
        var vm = VirtualMachine.attach(args[0]);
        try { vm.loadAgent(args[1], args[2]); }
        finally { vm.detach(); }
    }

    public static void agentmain(String directory, Instrumentation inst) throws Exception {
        Path output = Path.of(directory);
        Plugin grim = required("GrimAC");
        Plugin wars = required("ApexClanWars");
        Plugin combat = required("ApexCombatTrace");
        Class<?> packet = Class.forName(PACKETS + "ProtocolPacketEvent", false, grim.getClass().getClassLoader());
        var lookup = MethodHandles.privateLookupIn(packet, MethodHandles.lookup());
        Class<?> event = lookup.defineClass(Files.readAllBytes(output.resolve("CancelledInteraction.class")));
        FlightRecorder.register(event.asSubclass(Event.class));
        inst.redefineClasses(new ClassDefinition(packet, Files.readAllBytes(output.resolve("ProtocolPacketEvent.class"))));
        // Initialize JFR off the server thread before a series begins.
        try (var warmup = new Recording()) { warmup.start(); }
        var observer = new ClanWarCapture(output, wars, combat, event.getMethod("scope", Set.class));
        Bukkit.getScheduler().runTask(wars, () -> {
            Bukkit.getPluginManager().registerEvents(observer, wars);
            observer.runTaskTimer(wars, 1, 1);
            observer.status("ARMED");
        });
    }

    private ClanWarCapture(Path output, Plugin wars, Plugin combat, Method scope) throws Exception {
        this.output = output.resolve("result");
        this.wars = wars;
        this.combat = combat;
        this.scope = scope;
        active = field(wars, "bwWar");
        tick = method(combat, "onTick");
        stopTrace = method(combat, "stop");
    }

    @Override public void run() {
        try {
            Object current = active.get(wars);
            if (war == null) {
                if (current != null) begin(current);
                else if (System.nanoTime() >= expires) finish("EXPIRED");
                return;
            }
            long now = System.nanoTime();
            var gap = new SlowTick();
            long elapsed = now - lastTick;
            if (lastTick != 0 && elapsed >= TimeUnit.MILLISECONDS.toNanos(75) && gap.isEnabled()) {
                gap.gapMillis = elapsed / 1e6;
                gap.commit();
            }
            lastTick = now;
            if (current == war) tailTicks = 0;
            else if (++tailTicks >= 60) { finish("FINISHED"); return; }
            if (now - started >= TimeUnit.HOURS.toNanos(6)) { finish("TIME_LIMIT"); return; }
            tick.invoke(combat);
        } catch (Exception failure) {
            wars.getLogger().warning("Clan-war diagnostics: " + failure);
            finish("ERROR " + failure);
        }
    }

    private void begin(Object current) throws Exception {
        if (field(combat, "recording").getBoolean(combat)) throw new IllegalStateException("Combat trace already active");
        if (field(combat, "profiles").get(combat) == null || field(combat, "bedWars").get(combat) == null) {
            throw new IllegalStateException("Combat trace integrations were not initialized");
        }
        Set<String> names = new HashSet<>();
        for (String side : List.of("a", "b")) {
            Object team = field(current, side).get(current);
            for (Object value : ((Map<?, ?>) field(team, "roster").get(team)).values()) names.add((String)value);
        }
        if (names.isEmpty()) return;
        war = current;
        int id = field(current, "id").getInt(current);
        started = System.nanoTime();
        fighters = Set.copyOf(names);
        scope.invoke(null, fighters);
        beginRecording(id);
        for (String value : List.of("offered", "currentWindowRows", "dropped", "outgoingDecodeErrors")) {
            ((AtomicLong)field(combat,value).get(combat)).set(0);
        }
        for (String value : List.of("duelTicks", "bedWarsTicks")) field(combat,value).setInt(combat,0);
        for (String value : List.of("tick", "previousTick")) field(combat,value).setLong(combat,0);
        field(combat,"finished").setBoolean(combat,false);
        field(combat,"writeFailed").setBoolean(combat,false);
        field(combat,"start").setLong(combat,System.currentTimeMillis());
        field(combat,"end").setLong(combat,System.currentTimeMillis()+TimeUnit.HOURS.toMillis(6));
        tick.invoke(combat);
        status("RECORDING war="+id+" players="+fighters.size()+" json="+field(combat,"sessionStart").getLong(combat));
    }

    private void beginRecording(int id) {
        Path target = output.resolve("cw-"+id+"-"+System.currentTimeMillis()+".jfr");
        recordAsync(() -> {
            synchronized (this) {
                if (closed) return;
                try {
                    recording = new Recording();
                    recording.setName("apex-cw-"+id);
                    recording.setMaxSize(128L*1024*1024);
                    recording.setToDisk(true);
                    recording.setDestination(target);
                    recording.setDumpOnExit(true);
                    recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(20));
                    recording.enable("jdk.GarbageCollection");
                    recording.enable("jdk.GCPhasePause");
                    recording.enable("jdk.CPULoad").withPeriod(Duration.ofSeconds(1));
                    recording.enable("jdk.JavaMonitorEnter").withThreshold(Duration.ofMillis(10)).withStackTrace();
                    recording.enable("jdk.FileWrite").withThreshold(Duration.ofMillis(10)).withStackTrace();
                    recording.enable("apex.ClanWarPacketCancellation").withStackTrace();
                    recording.enable(Velocity.class).withoutStackTrace();
                    recording.enable(SlowTick.class).withoutStackTrace();
                    recording.start();
                    Files.writeString(output.resolve("jfr-status"), "RUNNING "+target);
                } catch (Exception e) { wars.getLogger().warning("Clan-war JFR: "+e); }
            }
        });
    }

    @EventHandler(priority=EventPriority.LOWEST) public void calculated(PlayerVelocityEvent event) { velocity(event,"calculated"); }
    @EventHandler(priority=EventPriority.MONITOR) public void decided(PlayerVelocityEvent event) { velocity(event,"after_plugins"); }
    private void velocity(PlayerVelocityEvent input, String phase) {
        String name = input.getPlayer().getName();
        if (!fighters.contains(name)) return;
        var event = new Velocity();
        if (!event.isEnabled()) return;
        var vector = input.getVelocity();
        event.player = name;
        event.phase = phase;
        event.id = System.identityHashCode(input);
        event.cancelled = input.isCancelled();
        event.x=vector.getX(); event.y=vector.getY(); event.z=vector.getZ();
        event.commit();
    }

    private void finish(String reason) {
        closed = true;
        cancel();
        HandlerList.unregisterAll(this);
        try {
            scope.invoke(null, Set.of());
            if (war != null) stopTrace.invoke(combat);
        } catch (Exception e) { wars.getLogger().warning("Stopping clan-war trace: " + e); }
        status(reason);
        recordAsync(() -> {
            synchronized (this) {
                if (recording == null) return;
                try {
                    recording.stop();
                    Files.writeString(output.resolve("jfr-status"), "FINISHED "+recording.getDestination());
                } catch (Exception e) { wars.getLogger().warning("Saving clan-war JFR: " + e); }
                finally { recording.close(); }
            }
        });
    }

    private static void recordAsync(Runnable action) {
        var thread = new Thread(action,"APEX clan-war JFR");
        thread.setDaemon(true);
        thread.start();
    }
    private void status(String value) {
        try { Files.writeString(output.resolve("status"), value+"\n"); }
        catch (Exception e) { wars.getLogger().warning("Clan-war capture status: " + e); }
    }
    private static Plugin required(String name) {
        var result=Bukkit.getPluginManager().getPlugin(name);
        if (result==null || !result.isEnabled()) throw new IllegalStateException(name+" unavailable");
        return result;
    }
    private static Field field(Object obj, String name) throws ReflectiveOperationException {
        var field=obj.getClass().getDeclaredField(name);field.setAccessible(true);return field;
    }
    private static Method method(Object obj, String name) throws ReflectiveOperationException {
        var method=obj.getClass().getDeclaredMethod(name);method.setAccessible(true);return method;
    }
    @Name("apex.ClanWarVelocity") public static final class Velocity extends Event {
        public String player, phase;
        public int id;
        public boolean cancelled;
        public double x,y,z;
    }
    @Name("apex.ClanWarSlowTick") public static final class SlowTick extends Event {
        public double gapMillis;
    }
}
