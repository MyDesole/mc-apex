package ru.mcapex.tiertests;

import org.bukkit.ChatColor;

/** Shared legacy-safe visual chrome; no game state or scoreboard ownership changes. */
final class UiStyle {
    static final String RULE = "§8────────────────";
    static final String FOOTER = "§dmc-apex.ru";
    static String title(String mode) { return "§f§lAPEX §8┃ §d§l" + mode; }
    static String value(String text, int length) {
        String clean = ChatColor.stripColor(text == null ? "" : text);
        return clean.length() <= length ? clean : clean.substring(0, Math.max(0, length - 1)) + "…";
    }
    private UiStyle() { }
}
