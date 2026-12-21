package ru.mcapex.tiertests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

final class FbShop {
    enum Block {
        SANDSTONE("sandstone", "Песчаник", Material.SANDSTONE, 0),
        WOOL("wool", "Белая шерсть", Material.WOOL, 0),
        CLAY("clay", "Белая глина", Material.STAINED_CLAY, 0),
        PLANKS("planks", "Дубовые доски", Material.WOOD, 0),
        RED_WOOL("red-wool", "Красная шерсть", Material.WOOL, 14),
        BLUE_WOOL("blue-wool", "Синяя шерсть", Material.WOOL, 11),
        PURPLE_WOOL("purple-wool", "Фиолетовая шерсть", Material.WOOL, 10),
        CYAN_CLAY("cyan-clay", "Бирюзовая глина", Material.STAINED_CLAY, 9),
        BLACK_CLAY("black-clay", "Чёрная глина", Material.STAINED_CLAY, 15),
        ORANGE_CLAY("orange-clay", "Оранжевая глина", Material.STAINED_CLAY, 1),
        BIRCH("birch", "Берёзовые доски", Material.WOOD, 2),
        DARK_OAK("dark-oak", "Доски тёмного дуба", Material.WOOD, 5),
        STONE_BRICK("stone-brick", "Каменный кирпич", Material.SMOOTH_BRICK, 0),
        BRICKS("bricks", "Кирпичи", Material.BRICK, 0),
        END_STONE("end-stone", "Эндерняк", Material.ENDER_STONE, 0),
        PRISMARINE("prismarine", "Призмарин", Material.PRISMARINE, 0),
        GLASS("glass", "Голубое стекло", Material.STAINED_GLASS, 3),
        SANDSTONE_SLAB("sandstone-slab", "Песчаниковый полублок", Material.STEP, 1),
        BRICK_SLAB("brick-slab", "Кирпичный полублок", Material.STEP, 4),
        OAK_SLAB("oak-slab", "Дубовый полублок", Material.WOOD_STEP, 0),
        QUARTZ_SLAB("quartz-slab", "Кварцевый полублок", Material.STEP, 7),
        SANDSTONE_STAIRS("sandstone-stairs", "Песчаниковые ступеньки", Material.SANDSTONE_STAIRS, 0),
        BRICK_STAIRS("brick-stairs", "Кирпичные ступеньки", Material.BRICK_STAIRS, 0),
        OAK_STAIRS("oak-stairs", "Дубовые ступеньки", Material.WOOD_STAIRS, 0),
        QUARTZ_STAIRS("quartz-stairs", "Кварцевые ступеньки", Material.QUARTZ_STAIRS, 0);

        final String id;
        final String title;
        final Material material;
        final int data;

        Block(String id, String title, Material material, int data) {
            this.id = id;
            this.title = title;
            this.material = material;
            this.data = data;
        }

        boolean free() { return ordinal() < 4; }
        boolean slab() { return material == Material.STEP || material == Material.WOOD_STEP; }
        boolean shaped() { return slab() || id.endsWith("-stairs"); }
        Material doubleSlab() { return material == Material.WOOD_STEP ? Material.WOOD_DOUBLE_STEP : Material.DOUBLE_STEP; }
        ItemStack stack() { return new ItemStack(material, 64, (short) data); }


        static Block find(String id) {
            for (Block block : values()) if (block.id.equals(id)) return block;
            return null;
        }
    }

    static final class Catalog {
        final int balance;
        final Map<String, Integer> prices = new HashMap<>();
        final Set<String> owned = new HashSet<>();

        Catalog(JsonObject result) {
            balance = result.get("balance").getAsInt();
            for (Map.Entry<String, JsonElement> price : result.getAsJsonObject("prices").entrySet()) {
                prices.put(price.getKey(), price.getValue().getAsInt());
            }
            for (JsonElement item : result.getAsJsonArray("owned")) owned.add(item.getAsString());
        }
    }

    private final JavaPlugin plugin;
    private final Map<Player, Catalog> catalogs = new HashMap<>();
    private final Set<Player> pending = new HashSet<>();

    FbShop(JavaPlugin plugin) { this.plugin = plugin; }
    Catalog catalog(Player player) { return catalogs.get(player); }
    boolean owns(Player player, String id) {
        Catalog catalog = catalog(player);
        return catalog != null && catalog.owned.contains(id);
    }
    void forget(Player player) { catalogs.remove(player); }

    void request(Player player, String item, int price, boolean quiet, Consumer<Catalog> then) {
        String account = account(player);
        if (account == null) {
            if (!quiet) player.sendMessage("§cДля магазина войди в привязанный аккаунт APEX.");
            return;
        }
        if (!pending.add(player)) return;
        Api api = ((ApexTierTests) plugin).api();
        JsonObject request = new JsonObject();
        request.addProperty("nickname", player.getName());
        request.addProperty("account", account);
        if (item != null) {
            request.addProperty("item", item);
            request.addProperty("price", price);
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Catalog catalog = null;
            String failure = "Магазин временно недоступен.";
            try {
                catalog = new Catalog(api.post(item == null ? "/fastbridge/shop" : "/fastbridge/shop/purchase", request));
            } catch (IllegalStateException refused) {
                if (refused.getMessage() != null && !refused.getMessage().startsWith("HTTP ")) failure = refused.getMessage();
            } catch (Exception unavailable) {
                plugin.getLogger().fine("FastBridge shop: " + unavailable.getClass().getSimpleName());
            }
            Catalog result = catalog;
            String message = failure;
            Bukkit.getScheduler().runTask(plugin, () -> {
                pending.remove(player);
                if (!player.isOnline() || !account.equals(account(player))) return;
                if (result != null) catalogs.put(player, result);
                else if (!quiet) player.sendMessage("§c" + message);
                then.accept(result);
            });
        });
    }

    private String account(Player player) {
        Plugin auth = Bukkit.getPluginManager().getPlugin("ApexAuth");
        if (auth == null || !auth.isEnabled()) return null;
        try {
            Field field = auth.getClass().getDeclaredField("manager");
            field.setAccessible(true);
            Object manager = field.get(auth);
            if (!(Boolean) manager.getClass().getMethod("isAuthenticated", Player.class).invoke(manager, player)) return null;
            Object session = manager.getClass().getMethod("session", Player.class).invoke(manager, player);
            return (String) session.getClass().getMethod("siteUsername").invoke(session);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }
}
