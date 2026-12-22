package ru.mcapex.buildmodes;

import dev.revere.alley.feature.kit.Kit;
import dev.revere.alley.feature.match.internal.types.DefaultMatch;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** These fixed kits must not be replaced by old saved Alley layouts. */
final class ModeLoadout {
    static void give(DefaultMatch match, Player player, Kit kit) {
        player.getInventory().setContents(copy(kit.getItems()));
        player.getInventory().setArmorContents(copy(kit.getArmor()));
        match.applyColorKit(player);
        kit.applyPotionEffects(player);
        player.updateInventory();
    }
    private static ItemStack[] copy(ItemStack[] source) {
        ItemStack[] result = new ItemStack[source.length];
        for (int i=0;i<source.length;i++) if (source[i] != null) result[i] = source[i].clone();
        return result;
    }
}
