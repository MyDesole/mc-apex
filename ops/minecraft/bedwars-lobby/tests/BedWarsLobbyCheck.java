package local.bwmenu;

import com.andrei1058.bedwars.api.BedWars;
import com.andrei1058.bedwars.api.arena.GameState;
import com.andrei1058.bedwars.api.arena.IArena;
import com.andrei1058.bedwars.configuration.Permissions;
import net.citizensnpcs.api.CitizensAPI;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class BedWarsLobbyCheck extends JavaPlugin {
    private void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    private IArena arena(Player player) { return Bukkit.getServicesManager().load(BedWars.class).getArenaUtil().getArenaByPlayer(player); }

    private org.bukkit.inventory.ItemStack clock(Player player) {
        for (int slot = 0; slot < 9; slot++) {
            org.bukkit.inventory.ItemStack item = player.getInventory().getItem(slot);
            if (item != null && item.getType() == Material.WATCH) return item;
        }
        return null;
    }

    private void click(Player player, int slot) {
        Bukkit.getPluginManager().callEvent(new InventoryClickEvent(player.getOpenInventory(),
                InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL));
    }

    private int liveMatchSlot(Player viewer) {
        org.bukkit.inventory.Inventory menu = viewer.getOpenInventory().getTopInventory();
        for (int slot = 0; slot < menu.getSize(); slot++) {
            org.bukkit.inventory.ItemStack item = menu.getItem(slot);
            if (item != null && item.getType() == Material.EYE_OF_ENDER
                    && item.getItemMeta().getLore().contains("§bНажми, чтобы смотреть матч")) return slot;
        }
        return -1;
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String alias, String[] args) {
        Player first = Bukkit.getPlayerExact("BwDonor");
        Player second = Bukkit.getPlayerExact("BwGuest");
        Player third = Bukkit.getPlayerExact("BwReconnect");
        switch (args[0]) {
            case "teleport":
                first.teleport(new org.bukkit.Location(Bukkit.getWorld("bw_lobby"), 26214.5, 67, 144.5));
                second.teleport(first.getLocation());
                third.teleport(first.getLocation());
                Bukkit.getServicesManager().load(BedWars.class).getArenaUtil().sendLobbyCommandItems(first);
                break;
            case "lobby":
                check(first.getInventory().getItem(0).getType() == Material.BOOK
                        && first.getInventory().getItem(4).getType() == Material.NETHER_STAR
                        && first.getInventory().getItem(8).getType() == Material.INK_SACK,
                        "native hotbar has book, arena star and red dye");
                check(first.getInventory().getItem(8).getDurability() == 1, "exit dye is red");
                int count = 0;
                net.citizensnpcs.api.npc.NPC twoTeams = null;
                for (net.citizensnpcs.api.npc.NPC npc : CitizensAPI.getNPCRegistry()) {
                    String name = org.bukkit.ChatColor.stripColor(npc.getFullName());
                    if (npc.isSpawned() && name.matches("[0-9]×[0-9]")) {
                        count++;
                        org.bukkit.Location position = npc.getStoredLocation();
                        check(position.clone().subtract(0, 1, 0).getBlock().getType() == Material.SMOOTH_BRICK,
                                "NPC stands on stone brick: " + name);
                        check(position.clone().add(1, -1, 1).getBlock().getType() == Material.STEP,
                                "pedestal has slab corners: " + name);
                        eu.decentsoftware.holograms.api.holograms.Hologram label =
                                eu.decentsoftware.holograms.api.DHAPI.getHologram("apex_bw_format_" + name.replace('×', 'x'));
                        check(label != null && label.getLocation().distance(position.clone().add(0, 2.85, 0)) < .01,
                                "label positioned above " + name);
                        check(label.getPages().get(0).getLines().size() == 2, "two hologram lines");
                        if (name.equals("2×4")) twoTeams = npc;
                    }
                }
                check(count == 6 && twoTeams != null, "all six formats spawn: " + count);
                check(Bukkit.getWorld("bw_lobby").getBlockAt(26220, 67, 144).isEmpty(), "old pedestal removed");
                check(eu.decentsoftware.holograms.api.DHAPI.getHologram("bw_doubles") == null
                        || !eu.decentsoftware.holograms.api.DHAPI.getHologram("bw_doubles").isDefaultVisibleState(),
                        "legacy group label hidden");

                check(first.performCommand("bwmenu 2x4"), "two-team format command");
                check(first.getOpenInventory().getTopInventory().getItem(0).getItemMeta().getLore().get(0).contains("2×4"),
                        "two teams of four listed");
                check(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bwmenunpc skin 2x4 MyDesole"), "skin command");
                check(Bukkit.getPluginManager().getPlugin("BedWarsLobbyMenu") instanceof BedWarsLobbyMenu,
                        "lobby plugin remains loaded");
                check(((BedWarsLobbyMenu) Bukkit.getPluginManager().getPlugin("BedWarsLobbyMenu")).getConfig()
                        .getString("format-skins.2x4").equals("MyDesole"), "skin saved by format");
                first.addAttachment(this, "bwmenu.admin", true);
                check(first.performCommand("bwmenunpc move 2x4"), "admin moves NPC");
                org.bukkit.Location moved = eu.decentsoftware.holograms.api.DHAPI
                        .getHologram("apex_bw_format_2x4").getLocation();
                check(moved.distance(first.getLocation().clone().add(0, 2.85, 0)) < .01, "label follows movement");
                check(Bukkit.getPluginManager().getPlugin("BedWarsLobbyMenu") instanceof BedWarsLobbyMenu
                        && ((BedWarsLobbyMenu) Bukkit.getPluginManager().getPlugin("BedWarsLobbyMenu")).getConfig()
                        .getDouble("format-positions.2x4.x") == first.getLocation().getX(), "moved position saved");
                check(Permissions.PERMISSION_REJOIN.equals("bw.rejoin") && third.hasPermission("bw.rejoin") && !third.isOp(),
                        "non-op has native rejoin permission");
                check(first.performCommand("bwmenu 4x8"), "format menu command");
                check(first.getOpenInventory().getTopInventory().getItem(0).getItemMeta().getLore().get(0).contains("4×8"),
                        "4x8 arena loaded and available");
                first.performCommand("bwmenu");
                check(first.getOpenInventory().getTopInventory().getItem(0).getItemMeta().getLore().get(2).endsWith("2"),
                        "minimum ascending");
                click(first, 42);
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    check(first.getOpenInventory().getTopInventory().getItem(0).getItemMeta().getLore().get(2).endsWith("8"),
                            "minimum descending");
                    click(first, 38);
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        check(first.getOpenInventory().getTopInventory().getItem(0) == null
                                && first.getOpenInventory().getTopInventory().getItem(42).getItemMeta().getLore().get(0).contains("Больше"),
                                "active filter preserves sorting");
                        first.closeInventory();
                        getLogger().info("BW_LOBBY_PASS");
                    }, 2L);
                }, 2L);
                break;
            case "join":
                first.addAttachment(this, "apex.donor.vip", true);
                check(first.performCommand("bw join bw_picnic"), "donor joins");
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    check(arena(first) != null && clock(first) != null, "donor receives clock, arena=" + arena(first));
                    Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(first, Action.RIGHT_CLICK_AIR,
                            clock(first), null, BlockFace.SELF));
                    check(arena(first).getStatus() == GameState.waiting, "clock cannot bypass minimum");
                    second.performCommand("bw join bw_picnic");
                    third.performCommand("bw join bw_picnic");
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        check(arena(first).getStatus() == GameState.starting && clock(second) == null,
                                "native countdown and no clock for guest");
                        Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(first, Action.RIGHT_CLICK_AIR,
                                clock(first), null, BlockFace.SELF));
                        check(arena(first).getStartingTask().getCountdown() == 5, "donor shortens live countdown");
                        getLogger().info("BW_SHORTEN_PASS");
                    }, 2L);
                }, 2L);
                break;
            case "spectate-start": {
                IArena target = Bukkit.getServicesManager().load(BedWars.class).getArenaUtil().getArenaByName("bw_picnic");
                check(target != null && target.getStatus() == GameState.waiting, "test arena is ready");
                check(target.addPlayer(first, false) && target.addPlayer(second, false), "two players join the test match");
                check(target.getStartingTask() != null, "match starts with the minimum roster");
                target.getStartingTask().setCountdown(2);
                getLogger().info("BW_SPECTATE_START");
                break;
            }
            case "spectate": {
                Player viewer = Bukkit.getPlayerExact("BwViewer");
                IArena live = arena(first);
                check(viewer != null && !viewer.isOp() && live != null && live.getStatus() == GameState.playing,
                        "an ordinary viewer and a live match are available");
                int players = live.getPlayers().size();
                check(viewer.performCommand("bwmenu"), "viewer opens map selection");
                int slot = liveMatchSlot(viewer);
                check(slot >= 0, "live arena offers the eye of ender");
                live.setAllowSpectate(false);
                click(viewer, slot);
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    check(arena(viewer) == null && liveMatchSlot(viewer) == -1, "stale card respects disabled spectating");
                    live.setAllowSpectate(true);
                    viewer.performCommand("bwmenu");
                    click(viewer, liveMatchSlot(viewer));
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        check(arena(viewer) == live && live.isSpectator(viewer) && !live.isPlayer(viewer)
                                && live.getPlayers().size() == players, "GUI enters native spectator mode without changing the roster");
                        viewer.performCommand("bw leave");
                        check(arena(viewer) == null, "native leave exits spectator mode");
                        getLogger().info("BW_SPECTATE_PASS");
                    }, 2L);
                }, 2L);
                break;
            }
            case "kick":
                check(arena(third).getStatus() == GameState.playing, "active game before kick");
                third.kickPlayer("test reconnect");
                getLogger().info("BW_KICKED");
                break;
            case "returned":
                check(arena(third) != null && arena(third) == arena(first) && arena(third).isPlayer(third) && arena(third).getTeam(third) != null,
                        "native /rejoin restored an active player");
                getLogger().info("BW_REJOIN_PASS");
                break;
            default: return false;
        }
        return true;
    }
}
