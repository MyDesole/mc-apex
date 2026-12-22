package ru.mcapex.tab;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class TabOrder {
    // Fields retained for compatibility with the running class during live redefinition.
    private static final List<String> STAFF = Arrays.asList("ᴄᴜʀᴀᴛᴏʀ", "ᴀᴅᴍɪɴ", "ᴍᴏᴅᴇʀ", "ʜᴇʟᴘᴇʀ", "ᴍᴇᴅɪᴀ", "ᴛᴇꜱᴛᴇʀ");
    private static final List<String> TIERS = Arrays.asList("S+", "S", "A", "B", "C", "D", "E");
    private static final String KEYS = "0123456789abcd";

    private TabOrder() {}

    public static String key(String rank, String tier) {
        String name = TabFormat.clean(rank, 16).toLowerCase(Locale.ROOT);
        int role;
        switch (name) {
            case "ᴏᴡɴᴇʀ": case "owner": role = 0; break;
            case "ᴀᴅᴍɪɴ": case "admin": role = 1; break;
            case "ᴄᴜʀᴀᴛᴏʀ": case "curator": role = 2; break;
            case "ʙ.ᴄᴜʀᴀᴛᴏʀ": case "b.curator": role = 3; break;
            case "ᴍᴏᴅᴇʀ": case "moder": role = 4; break;
            case "ʜᴇʟᴘᴇʀ": case "helper": role = 5; break;
            case "ᴍᴇᴅɪᴀ": case "media": role = 6; break;
            case "ᴛᴇꜱᴛᴇʀ": case "tester": role = 7; break;
            case "ʙᴜɪʟᴅᴇʀ": case "builder": role = 8; break;
            default: role = 9;
        }
        int position = TIERS.indexOf(TabFormat.clean(tier, 2).toUpperCase(Locale.ROOT));
        int tierPosition = position >= 0 ? position : TIERS.size();
        int privilege;
        switch (name) {
            case "ʟᴇɢᴇɴᴅ": case "legend": privilege = 0; break;
            case "ᴀᴘᴇx": case "apex": privilege = 1; break;
            case "ᴍᴠᴘ+": case "mvp+": privilege = 2; break;
            case "ᴍᴠᴘ": case "mvp": privilege = 3; break;
            case "ᴠɪᴘ": case "vip": privilege = 4; break;
            default: privilege = 9;
        }
        return Integer.toString(1000 + role * 100 + tierPosition * 10 + privilege);
    }
}
