import ac.grim.grimac.shaded.com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import ac.grim.grimac.shaded.com.github.retrooper.packetevents.protocol.packettype.PacketType;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;

@Name("apex.EntityInteractionCancellation")
@Label("Entity interaction packet first cancellation")
public final class AttackCancellation extends Event {
    public String player;

    public static void record(ProtocolPacketEvent packet, boolean cancelled) {
        if (!cancelled || packet.isCancelled() || packet.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        var event = new AttackCancellation();
        if (!event.isEnabled()) return;
        event.player = packet.getUser() == null ? null : packet.getUser().getName();
        event.commit();
    }
}
