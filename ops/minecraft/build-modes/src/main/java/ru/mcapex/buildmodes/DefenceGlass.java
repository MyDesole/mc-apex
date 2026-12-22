package ru.mcapex.buildmodes;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.util.BlockIterator;
import org.bukkit.util.Vector;

/** Glass survives blasts and stops a blast ray before it reaches the defence behind it. */
final class DefenceGlass {
    static boolean isGlass(Material material) {
        return material==Material.GLASS || material==Material.STAINED_GLASS
                || material==Material.THIN_GLASS || material==Material.STAINED_GLASS_PANE;
    }
    static boolean shields(Location explosion, Block target) {
        Vector direction=target.getLocation().add(.5,.5,.5).toVector().subtract(explosion.toVector());
        double distance=direction.length();
        if (distance<.000001) return false;
        BlockIterator ray=new BlockIterator(explosion.getWorld(),explosion.toVector(),direction.normalize(),0,(int)Math.ceil(distance)+1);
        while (ray.hasNext()) {
            Block block=ray.next();
            if (block.equals(target)) return false;
            if (isGlass(block.getType())) return true;
        }
        return false;
    }
}
