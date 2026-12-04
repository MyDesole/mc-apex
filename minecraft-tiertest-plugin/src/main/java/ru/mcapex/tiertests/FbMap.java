package ru.mcapex.tiertests;

import java.util.Locale;
import org.bukkit.Material;

enum FbMap {
    B16("16", 16, 0, 0, "Extra short", 10),
    B21("21", 21, 0, 0, "Short", 11),
    B38("38", 38, 0, 0, "Standard", 12),
    B51("51", 51, 0, 0, "Normal", 13),
    B64("64", 64, 0, 0, "Long", 14),
    B83("83", 83, 0, 0, "Extra long", 15),

    UP16("16x1", 16, 1, 0, "Extra short ↑", 19),
    UP21("21x2", 21, 2, 0, "Short ↑", 20),
    UP38("38x3", 38, 3, 0, "Standard ↑", 21),
    UP51("51x5", 51, 5, 0, "Normal ↑", 22),
    UP64("64x6", 64, 6, 0, "Long ↑", 23),
    UP83("83x7", 83, 7, 0, "Extra long ↑", 24),

    DIAG_SHORT("inclined-short", 13, 0, 13, "Inclined short", 28),
    DIAG_NORMAL("inclined-normal", 24, 0, 24, "Inclined normal", 29),
    DIAG_UP_SHORT("inclined-short-up", 13, 1, 13, "Inclined short ↑", 30),
    DIAG_UP_NORMAL("inclined-normal-up", 24, 3, 24, "Inclined normal ↑", 31),
    INF("inf", -1, 0, 0, "Бесконечно", 37),

    // Existing replays and archive lookups retain their original geometry and IDs.
    B24("24", 24, 0, 0, "24 блока", -1),
    B32("32", 32, 0, 0, "32 блока", -1);

    static final FbMap DEFAULT = B38;
    static final int INF_LIMIT = 1500;

    final String id;
    final int gap;
    final int rise;
    final int side;
    final String title;
    final int menuSlot;
    final Material icon;
    final int iconData;

    FbMap(String id, int gap, int rise, int side, String title, int menuSlot) {
        this.id = id;
        this.gap = gap;
        this.rise = rise;
        this.side = side;
        this.title = title;
        this.menuSlot = menuSlot;
        this.icon = gap < 0 ? Material.EMERALD_BLOCK : Material.WOOL;
        this.iconData = side > 0 ? 9 : rise > 0 ? 4 : 0;
    }

    boolean endless() {
        return gap < 0;
    }

    boolean playable() {
        return menuSlot >= 0;
    }

    boolean containsZ(double z, int margin) {
        return z >= -margin && z <= side + margin;
    }

    String dimensions() {
        if (endless()) return "До падения или предела трассы";
        return gap + " бл." + (rise > 0 ? " · подъём " + rise : "")
                + (side > 0 ? " · диагональ" : "");
    }

    static FbMap of(String id) {
        if (id == null) return null;
        String normalized = id.toLowerCase(Locale.ROOT).replace('_', '-');
        if ("infinite".equals(normalized) || "∞".equals(normalized)) return INF;
        for (FbMap m : values()) {
            if (m.id.equals(normalized) || m.title.toLowerCase(Locale.ROOT).replace(' ', '-').equals(normalized)) return m;
        }
        return null;
    }

    static FbMap trainingMap(FbMap map) {
        return map != null && map.playable() ? map : DEFAULT;
    }

    boolean better(long candidate, long current) {
        return endless() ? candidate > current : candidate < current;
    }
}
