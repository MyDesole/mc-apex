package ac.grim.grimac.shaded.com.github.retrooper.packetevents.event;

import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.packettype.PacketType;
import java.util.Set;
import jdk.jfr.Event;
import jdk.jfr.Name;

@Name("apex.ClanWarPacketCancellation")
public final class CancelledInteraction extends Event {
    private static volatile Set<String> fighters = Set.of();
    public String player;

    public static void scope(Set<String> names) { fighters = Set.copyOf(names); }

    public static void observe(ProtocolPacketEvent packet, boolean cancelled) {
        if (fighters.isEmpty() || !cancelled || packet.isCancelled() || packet.getUser() == null
                || packet.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        String name = packet.getUser().getName();
        if (name == null || !fighters.contains(name)) return;
        var event = new CancelledInteraction();
        if (event.isEnabled()) { event.player = name; event.commit(); }
    }
}
