package ru.mcapex.tiertests;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;

final class FbLeaderboards {
    private static final String TAG = "§0§r§0§r";
    private final Map<Integer, List<ArmorStand>> stands = new HashMap<>();

    static boolean owned(ArmorStand stand) {
        return stand.getCustomName() != null && stand.getCustomName().startsWith(TAG);
    }

    void show(int lane, Location start, Location finish, String title, List<String> rows) {
        List<String> labels = new ArrayList<>();
        labels.add("§d§lРЕКОРДЫ");
        labels.add("§f" + title);
        labels.addAll(rows);
        List<Location> positions = finish == null ? Arrays.asList(start) : Arrays.asList(start, finish);
        List<ArmorStand> old = stands.get(lane);
        // Old stands can load from disk after the startup scan but before a board is drawn.
        for (Location anchor : positions) {
            for (org.bukkit.entity.Entity entity : anchor.getChunk().getEntities()) {
                if (!(entity instanceof ArmorStand) || !owned((ArmorStand) entity)
                        || (old != null && old.contains(entity))) continue;
                Location point = entity.getLocation();
                if (Math.abs(point.getX() - anchor.getX()) < 0.1
                        && Math.abs(point.getZ() - anchor.getZ()) < 0.1
                        && point.getY() >= anchor.getY() - 0.1
                        && point.getY() <= anchor.getY() + 4) entity.remove();
            }
        }
        if (old != null && old.size() == labels.size() * positions.size()) {
            boolean reusable = true;
            for (int i = 0; i < old.size(); i++) {
                ArmorStand stand = old.get(i);
                Location expected = row(positions.get(i / labels.size()), i % labels.size(), labels.size());
                if (!stand.isValid() || stand.getWorld() != expected.getWorld()
                        || stand.getLocation().distanceSquared(expected) > 0.01) { reusable = false; break; }
            }
            if (reusable) {
                for (int i = 0; i < old.size(); i++) old.get(i).setCustomName(TAG + labels.get(i % labels.size()));
                return;
            }
        }
        remove(lane);
        List<ArmorStand> created = new ArrayList<>();
        stands.put(lane, created);
        for (Location position : positions) {
            for (int index = 0; index < labels.size(); index++) {
                ArmorStand stand = position.getWorld().spawn(row(position, index, labels.size()), ArmorStand.class);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setMarker(true);
                stand.setBasePlate(false);
                stand.setCustomName(TAG + labels.get(index));
                stand.setCustomNameVisible(true);
                created.add(stand);
            }
        }
    }

    private Location row(Location anchor, int index, int size) {
        return anchor.clone().add(0, (size - index - 1) * 0.27, 0);
    }

    void remove(int lane) {
        List<ArmorStand> existing = stands.remove(lane);
        if (existing != null) for (ArmorStand stand : existing) stand.remove();
    }
}
