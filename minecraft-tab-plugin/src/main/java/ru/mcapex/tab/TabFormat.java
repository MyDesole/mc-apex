package ru.mcapex.tab;

/** Sanitizes the only new field shown by this plugin: a site clan tag. */
public final class TabFormat {
    private TabFormat() {}

    public static String clean(String value, int limit) {
        if (value == null) return "";
        // Never allow site text to introduce legacy colours, TAB placeholders or MiniMessage tags.
        String plain = value.replaceAll("(?i)[&\u00a7][0-9A-FK-ORX]", "")
                .replaceAll("[\\p{Cntrl}%<>|&\u00a7]", "").trim();
        int end = plain.offsetByCodePoints(0, Math.min(limit, plain.codePointCount(0, plain.length())));
        return plain.substring(0, end);
    }

    public static String colour(String hex) {
        if (hex == null || !hex.matches("#[0-9a-fA-F]{6}")) return "&7";
        int rgb = Integer.parseInt(hex.substring(1), 16);
        int[] palette = {0x000000,0x0000aa,0x00aa00,0x00aaaa,0xaa0000,0xaa00aa,0xffaa00,0xaaaaaa,
            0x555555,0x5555ff,0x55ff55,0x55ffff,0xff5555,0xff55ff,0xffff55,0xffffff};
        int best = 7, distance = Integer.MAX_VALUE;
        for (int n = 0; n < palette.length; n++) {
            int dr = ((rgb >> 16) & 255) - ((palette[n] >> 16) & 255);
            int dg = ((rgb >> 8) & 255) - ((palette[n] >> 8) & 255);
            int db = (rgb & 255) - (palette[n] & 255);
            int score = dr*dr + dg*dg + db*db;
            if (score < distance) { distance = score; best = n; }
        }
        return "&" + "0123456789abcdef".charAt(best);
    }

}
