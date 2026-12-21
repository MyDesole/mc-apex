package ru.mcapex.tab;
public final class TabFormatTest {
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
    public static void main(String[] args) {
        check(TabFormat.clean(null, 10).isEmpty(), "missing clan");
        check(TabFormat.clean(" FG ", 10).equals("FG"), "plain clan");
        check(TabFormat.clean("&cEVIL%player%<red>\n", 10).equals("EVILplayer"), "untrusted clan plain text");
        check(TabFormat.clean("1234567890long", 10).equals("1234567890"), "length limit");
        check(TabFormat.colour("#ff5555").equals("&c"), "red clan");
        check(TabFormat.colour("#55ffff").equals("&b"), "cyan clan");
        check(TabFormat.colour("invalid").equals("&7"), "invalid colour");
        check(TabOrder.key("&c&lᴏᴡɴᴇʀ &r", "C").compareTo(TabOrder.key("&c&lᴀᴅᴍɪɴ &r", "A")) < 0, "owner first");
        check(TabOrder.key("ᴀᴅᴍɪɴ", "E").compareTo(TabOrder.key("ʙ.ᴄᴜʀᴀᴛᴏʀ", "A")) < 0, "admin before bridge curator");
        check(TabOrder.key("", "E").compareTo(TabOrder.key("owner", "C")) > 0, "ordinary player below owner");
        check(TabOrder.key("custom", "A").compareTo(TabOrder.key("legend", "B")) < 0, "tier before ordinary privilege");
        check(TabOrder.key("", "").compareTo(TabOrder.key("", "E")) > 0, "unknown tier last");
        check(TabOrder.key("curator", "E").compareTo(TabOrder.key("builder", "S+")) < 0, "staff hierarchy");
        System.out.println("TAB_FORMAT_PASS 13 checks");
    }
}
