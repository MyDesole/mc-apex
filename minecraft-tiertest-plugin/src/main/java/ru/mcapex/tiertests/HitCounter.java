package ru.mcapex.tiertests;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.EnumWrappers;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Считает каждый удар по игроку по пакету «ударить сущность», а не по событию урона: так попадания внутри окна
 * неуязвимости (когда урон не прошёл) тоже попадают в точность. Нужен ProtocolLib; без него класс не загружается.
 */
final class HitCounter {
    private HitCounter() {
    }

    static void install(final JavaPlugin plugin, final MatchStats stats) {
        ProtocolLibrary.getProtocolManager().addPacketListener(
                new PacketAdapter(plugin, ListenerPriority.MONITOR, PacketType.Play.Client.USE_ENTITY) {
                    @Override
                    public void onPacketReceiving(PacketEvent e) {
                        try {
                            EnumWrappers.EntityUseAction a = e.getPacket().getEntityUseActions().read(0);
                            if (a != EnumWrappers.EntityUseAction.ATTACK) return;
                            stats.attackPacket(e.getPlayer().getUniqueId(), e.getPacket().getIntegers().read(0));
                        } catch (Throwable ignored) {
                        }
                    }
                });
    }
}
