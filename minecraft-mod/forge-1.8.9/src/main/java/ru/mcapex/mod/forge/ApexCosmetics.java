package ru.mcapex.mod.forge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import java.io.*;
import java.util.*;

public final class ApexCosmetics {
    static final Map<String, JsonObject> CATALOG = new LinkedHashMap<String, JsonObject>();
    static final Map<String, Entry> PLAYERS = new HashMap<String, Entry>();
    static final class Entry {
        final boolean client; final List<String> equipped; final long expires;
        Entry(boolean client, List<String> equipped) { this.client = client; this.equipped = equipped; expires = System.currentTimeMillis() + 45000; }
    }
    static {
        try (Reader r = new InputStreamReader(ApexCosmetics.class.getResourceAsStream("/cosmetics.json"), "UTF-8")) {
            for (JsonElement value : new JsonParser().parse(r).getAsJsonArray()) {
                JsonObject item = value.getAsJsonObject(); CATALOG.put(item.get("slug").getAsString(), item);
            }
        } catch (Exception e) { throw new IllegalStateException("Missing cosmetic catalog", e); }
    }
    private Object world;
    private long nextLookup, nextHeartbeat;
    private boolean loading;
    static Entry player(String nick) {
        Entry entry = PLAYERS.get(nick.toLowerCase(Locale.ROOT));
        return entry != null && entry.expires > System.currentTimeMillis() ? entry : null;
    }
    static void registerLayers() {
        for (RenderPlayer renderer : Minecraft.getMinecraft().getRenderManager().getSkinMap().values())
            renderer.addLayer(new ApexCosmeticLayer(renderer));
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (world != mc.theWorld) { world = mc.theWorld; PLAYERS.clear(); nextLookup = nextHeartbeat = 0; loading = false; }
        if (world == null || mc.thePlayer == null || mc.getNetHandler() == null || !LauncherBridge.available()) return;
        long now = System.currentTimeMillis();
        if (now >= nextHeartbeat) {
            nextHeartbeat = now + 30000;
            ApexClientFeatures.instance.request("clientHeartbeat", null, (data, error) -> {});
        }
        if (loading || now < nextLookup) return;
        nextLookup = now + 10000;
        JsonArray nicks = new JsonArray();
        for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
            String name = info.getGameProfile().getName();
            if (name.matches("[a-zA-Z0-9_]{3,16}")) nicks.add(new JsonPrimitive(name));
            if (nicks.size() == 80) break;
        }
        if (nicks.size() == 0) return;
        JsonObject args = new JsonObject(); args.add("nicks", nicks); loading = true; Object requestedWorld = world;
        ApexClientFeatures.instance.request("clientPlayers", args, (data, error) -> {
            if (world != requestedWorld) return;
            loading = false;
            if (error != null || data == null) return;
            Map<String, Entry> fresh = new HashMap<String, Entry>();
            for (JsonElement value : LauncherBridge.array(data, "players")) {
                JsonObject item = value.getAsJsonObject(); List<String> equipped = new ArrayList<String>();
                for (JsonElement slug : LauncherBridge.array(item, "cosmetics")) if ((CATALOG.containsKey(slug.getAsString()) || slug.getAsString().matches("ws_[a-f0-9]{32}"))) equipped.add(slug.getAsString());
                if (equipped.size() > 4) equipped = equipped.subList(0, 4);
                fresh.put(LauncherBridge.value(item, "nick", "").toLowerCase(Locale.ROOT), new Entry(item.has("client") && item.get("client").getAsBoolean(), equipped));
            }
            PLAYERS.clear(); PLAYERS.putAll(fresh);
            Set<String> models=new HashSet<String>();for(Entry entry:fresh.values())models.addAll(entry.equipped);ApexWorkshopModels.fetch(models);
        });
    }
    public static String tabName(String name, NetworkPlayerInfo info) {
        Entry entry = player(info.getGameProfile().getName());
        return ApexHud.instance != null && ApexHud.instance.preferences.enabled("clientBadges") && entry != null && entry.client ? "\uE001 " + name : name;
    }
    public static float drawLogo(float x, float y, boolean shadow) { if(!shadow)ApexBrand.draw(x,y,8,true);return 9; }
}
