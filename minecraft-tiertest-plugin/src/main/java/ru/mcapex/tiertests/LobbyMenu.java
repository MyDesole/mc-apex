package ru.mcapex.tiertests;

import java.util.Arrays;
import java.util.EnumSet;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

final class LobbyMenu implements InventoryHolder {
    static final int CLOSE = 26;

    enum Destination {
        HUB(4, Material.NETHER_STAR, "Главное лобби", "Спавн APEX"),
        DUELS(11, Material.IRON_SWORD, "Дуэли", "PvP и тренировки"),
        FASTBRIDGE(13, Material.SANDSTONE, "FastBridge", "Тренировка моста и паркур"),
        BEDWARS(15, Material.BED, "BedWars", "Командные арены"),
        GEMRUSH(22, Material.EMERALD, "GemRush", "Кристаллы и классы");

        final int slot;
        final Material icon;
        final String title;
        final String description;

        Destination(int slot, Material icon, String title, String description) {
            this.slot = slot;
            this.icon = icon;
            this.title = title;
            this.description = description;
        }
    }

    final Destination current;
    private final Inventory inventory;
    private final EnumSet<Destination> available = EnumSet.of(Destination.HUB);

    LobbyMenu(Destination current, boolean duels, boolean bedwars, boolean fastbridge, boolean gemrush) {
        this.current = current;
        inventory = Bukkit.createInventory(this, 27, "§8Выбор лобби");
        if (duels) available.add(Destination.DUELS);
        if (bedwars) available.add(Destination.BEDWARS);
        if (fastbridge) available.add(Destination.FASTBRIDGE);
        if (gemrush) available.add(Destination.GEMRUSH);
        ItemStack frame = item(Material.STAINED_GLASS_PANE, " ");
        frame.setDurability((short) 15);
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (slot < 9 || slot >= 18 || slot == 9 || slot == 17) inventory.setItem(slot, frame);
        }
        ItemStack accent = frame.clone();
        accent.setDurability((short) 10);
        for (int slot : new int[]{0, 8, 18}) inventory.setItem(slot, accent);
        inventory.setItem(CLOSE, item(Material.BARRIER, "§fЗакрыть"));
        for (Destination destination : available) {
            boolean here = destination == current;
            inventory.setItem(destination.slot, item(destination.icon, (here ? "§f§l" : "§d§l") + destination.title,
                    "§7" + destination.description, "",
                    here ? "§aВы здесь" : "§fНажми, чтобы перейти"));
        }
    }

    Destination getDestination(int slot) {
        for (Destination destination : available) if (destination.slot == slot) return destination;
        return null;
    }

    private static ItemStack item(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(Arrays.asList(lore));
        item.setItemMeta(meta);
        return item;
    }

    @Override public Inventory getInventory() {
        return inventory;
    }
}
