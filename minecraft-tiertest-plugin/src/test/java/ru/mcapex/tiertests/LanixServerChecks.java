package ru.mcapex.tiertests;

import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.event.player.PlayerMoveEvent;

final class LanixServerChecks {
    @SuppressWarnings("unchecked")
    static void run(FbServerTest harness, Player player) throws Exception {
        FastBridge bridge = harness.fb;
        bridge.join(player);
        testSavedLane(harness, player.getWorld());
        Map<UUID, FastBridge.Sess> sessions = (Map<UUID, FastBridge.Sess>) harness.field(bridge, "sessions");
        FastBridge.Sess session = sessions.get(player.getUniqueId());
        FbSelectorNpcs selectors = (FbSelectorNpcs) harness.field(bridge, "selectorNpcs");
        NPC selector = session == null || selectors == null ? null : selectors.at(session.lane);
        harness.check(selector != null && selector.isSpawned() && selector.getEntity() instanceof Player, "map NPC uses player model");
        selectors.onClick(new NPCRightClickEvent(selector, player));
        harness.check(player.getOpenInventory().getTopInventory().getItem(40).getType() == Material.IRON_BLOCK, "NPC opens menu with Parkour tab");
        player.closeInventory();
        player.performCommand("fb map inf");
        harness.check(session.map == FbMap.INF && FbMap.INF.menuSlot == 37, "endless course restored in command and menu");
        int endlessZ = FastBridge.laneZ(session.lane, session.map);
        harness.check(player.getWorld().getBlockAt(1505, FastBridge.FLOOR_Y + 1, endlessZ).getType() != Material.GOLD_PLATE,
                "endless course has no finish plate");
        session.run.timerStart = session.run.recStart;
        session.run.maxX = 29;
        org.bukkit.event.player.PlayerMoveEvent fall = new org.bukkit.event.player.PlayerMoveEvent(player, player.getLocation(),
                new Location(player.getWorld(), 29, FastBridge.FLOOR_Y - 15, endlessZ + 0.5));
        bridge.onMove(fall);
        FbStats stats = (FbStats) harness.field(bridge, "stats");
        harness.check(session.run.finished && stats.best(player.getUniqueId(), FbMap.INF) == 25
                && fall.getTo().getY() > FastBridge.FLOOR_Y, "fall records endless distance and returns to a safe spot");
        player.performCommand("fb map 16x1");
        player.performCommand("fb practice");
        harness.check(player.getInventory().getItem(1).getType() == Material.WOOL
                && player.getInventory().getItem(1).getAmount() == 64, "practice blocks provided in the second slot");
        harness.check(!(Boolean) harness.call(bridge, "ranked", new Class<?>[]{FastBridge.Sess.class}, session),
                "practice run is outside leaderboard");
        player.performCommand("fb practice");
        harness.check((Boolean) harness.call(bridge, "ranked", new Class<?>[]{FastBridge.Sess.class}, session),
                "switching off practice restores ranked eligible runs");
        player.performCommand("fb island winter");
        harness.check(session.map == FbMap.DEFAULT && session.layout.equals(FbIslands.LANIX), "shop island is locked before purchase");
        player.closeInventory();
        FbShop shop = (FbShop) harness.field(bridge, "shop");
        Map<Player, FbShop.Catalog> catalog = (Map<Player, FbShop.Catalog>) harness.field(shop, "catalogs");
        catalog.put(player, new FbShop.Catalog(new com.google.gson.JsonParser()
                .parse("{\"balance\":350,\"prices\":{\"map-winter\":350,\"map-desert\":350,\"oak-slab\":90,\"oak-stairs\":100},\"owned\":[\"map-winter\",\"map-desert\",\"oak-slab\",\"oak-stairs\"]}").getAsJsonObject()));
        player.performCommand("fb map 51x5");
        player.performCommand("fb island winter");
        harness.check(session.map == FbMap.UP51 && session.layout.equals(FbIslands.WINTER), "purchased island preserves selected distance");
        int straight = FastBridge.laneZ(session.lane, session.map);
        harness.check(player.getWorld().getBlockAt(57, 76, straight).getType() == Material.GOLD_PLATE,
                "winter finish retains the long distance and rise");
        player.performCommand("fb map inclined-normal-up");
        int diagonal = FastBridge.laneZ(session.lane, session.map);
        harness.check(session.map == FbMap.DIAG_UP_NORMAL && session.layout.equals(FbIslands.WINTER)
                && player.getWorld().getBlockAt(30, 74, diagonal + 24).getType() == Material.GOLD_PLATE,
                "winter finish follows diagonal distance, height and offset");
        player.performCommand("fb island desert");
        harness.check(session.layout.equals(FbIslands.DESERT)
                && player.getWorld().getBlockAt(30, 74, diagonal + 24).getType() == Material.GOLD_PLATE,
                "desert theme preserves the same diagonal finish coordinates");
        player.performCommand("fb map 16x1");
        checkShapes(harness, bridge, player, session);
        player.performCommand("fb block sandstone");
        player.performCommand("fb island classic");
        harness.check(session.layout.equals(FbIslands.LANIX), "classic theme is available for free");
        shop.forget(player);
        player.performCommand("fb map parkour-1");
        harness.check(session.map == FbMap.PARKOUR_1 && session.map.title.startsWith("Movement паркур"), "parkour map selects");
        harness.check("bedwarspatrol".equals(selectors.at(session.lane).data().get(NPC.PLAYER_SKIN_UUID_METADATA)),
                "parkour NPC switches to its skin on a shared lane");
        harness.check(player.getInventory().getItem(2) == null, "sandstone kit has no pickaxe");
        int laneZ = FastBridge.laneZ(session.lane, session.map);
        for (int x = 5; x < 36; x++) for (int y = 69; y < 82; y++) for (int z = -4; z <= 4; z++) {
            Block block = player.getWorld().getBlockAt(x, y, laneZ + z);
            harness.check(block.getType() != Material.VINE, "no vines in the parkour template");
            harness.check(block.getType() != Material.WOOL || block.getData() != 6, "no preplaced pink wool");
        }
        FbStats records = (FbStats) harness.field(bridge, "stats");
        records.finish(UUID.randomUUID(), "LanixTest", session.map, 2500, "");
        harness.call(bridge, "refreshLaneBoard", new Class<?>[]{int.class, FbMap.class}, session.lane, session.map);
        int recordLabels = 0;
        for (org.bukkit.entity.ArmorStand stand : player.getWorld().getEntitiesByClass(org.bukkit.entity.ArmorStand.class)) {
            if (FbLeaderboards.owned(stand) && stand.getCustomName().contains("LanixTest")) recordLabels++;
        }
        harness.check(recordLabels == 1, "record is shown only on the start island");
        Location start = player.getLocation();
        PlayerMoveEvent cross = new PlayerMoveEvent(player, start, start.clone().add(0, 0, 8));
        bridge.onMove(cross);
        harness.check(cross.getTo().distanceSquared(start) == 0, "crossing the fourth side block returns to spawn");
        int z = FastBridge.laneZ(session.lane, session.map);
        Block iron = null;
        Block placed = null;
        for (int x = 5; x < 20 && iron == null; x++) {
            for (int y = 69; y < 78 && iron == null; y++) {
                for (int offset = -4; offset <= 4; offset++) {
                    Block block = player.getWorld().getBlockAt(x, y, z + offset);
                    if (block.getType() != Material.IRON_BLOCK) continue;
                    for (org.bukkit.block.BlockFace face : new org.bukkit.block.BlockFace[]{
                            org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST,
                            org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH}) {
                        Block target = block.getRelative(face);
                        if (target.isEmpty()) { iron = block; placed = target; break; }
                    }
                    if (iron != null) break;
                }
            }
        }
        harness.check(iron != null, "imported iron anchor");
        org.bukkit.block.BlockState previous = placed.getState();
        placed.setType(Material.SANDSTONE);
        try {
            BlockPlaceEvent denied = new BlockPlaceEvent(placed, previous, player.getWorld().getBlockAt(1,70,z), player.getItemInHand(), player, true);
            bridge.onPlace(denied);
            harness.check(denied.isCancelled(), "parkour rejects non-iron anchors before the finish island");
            BlockPlaceEvent allowed = new BlockPlaceEvent(placed, previous, iron, player.getItemInHand(), player, true);
            bridge.onPlace(allowed);
            harness.check(!allowed.isCancelled(), "parkour accepts imported iron anchor");
            bridge.onPlaced(allowed);
            Block extension = placed.getRelative(0, 1, 0);
            harness.check(extension.isEmpty(), "route extension starts empty");
            org.bukkit.block.BlockState extensionBefore = extension.getState();
            extension.setType(Material.SANDSTONE);
            BlockPlaceEvent chain = new BlockPlaceEvent(extension, extensionBefore, placed, player.getItemInHand(), player, true);
            bridge.onPlace(chain);
            harness.check(!chain.isCancelled(), "parkour accepts placement on a player's previous route block");
            bridge.onPlaced(chain);
            harness.check(session.run.timerStart >= 0 && session.run.timerStart % 50 == 0, "timestamp uses 50 ms server ticks");
            Block grass = findFinishGrass(player, session.map, z);
            harness.check(grass != null, "finish island has an exposed grass block");
            Block first = grass.getRelative(org.bukkit.block.BlockFace.UP);
            org.bukkit.block.BlockState empty = first.getState();
            first.setType(Material.SANDSTONE);
            BlockPlaceEvent finish = new BlockPlaceEvent(first, empty, grass, player.getItemInHand(), player, true);
            bridge.onPlace(finish);
            harness.check(!finish.isCancelled(), "natural finish island blocks accept placement");
            bridge.onPlaced(finish);
            Block second = first.getRelative(org.bukkit.block.BlockFace.UP);
            empty = second.getState();
            second.setType(Material.SANDSTONE);
            BlockPlaceEvent stacked = new BlockPlaceEvent(second, empty, first, player.getItemInHand(), player, true);
            bridge.onPlace(stacked);
            harness.check(!stacked.isCancelled(), "blocks can stack within the finish island footprint");
            bridge.onPlaced(stacked);
            session.run.finished = true;
            int counted = session.run.count;
            Block third = second.getRelative(org.bukkit.block.BlockFace.UP);
            empty = third.getState();
            third.setType(Material.SANDSTONE);
            BlockPlaceEvent afterFinish = new BlockPlaceEvent(third, empty, second, player.getItemInHand(), player, true);
            bridge.onPlace(afterFinish);
            harness.check(!afterFinish.isCancelled(), "finish island can be built on until reset");
            bridge.onPlaced(afterFinish);
            harness.check(session.run.count == counted, "post-finish placement leaves the result intact");
            BlockPlaceEvent routeAfterFinish = new BlockPlaceEvent(placed, previous, iron, player.getItemInHand(), player, true);
            bridge.onPlace(routeAfterFinish);
            harness.check(routeAfterFinish.isCancelled(), "finished attempts cannot build back on route anchors");
            FbIslands islands = (FbIslands) harness.field(bridge, "islands");
            for (org.bukkit.block.BlockFace face : new org.bukkit.block.BlockFace[]{
                    org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                    org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST}) {
                checkFinishEdge(harness, bridge, islands, player, session.map, z, face);
            }
            player.performCommand("fb practice");
            player.getInventory().setHeldItemSlot(1);
            org.bukkit.block.BlockState beforePractice = placed.getState();
            placed.setType(Material.WOOL);
            BlockPlaceEvent practicePlace = new BlockPlaceEvent(placed, beforePractice,
                    player.getWorld().getBlockAt(1, FastBridge.FLOOR_Y, z), player.getItemInHand(), player, true);
            bridge.onPlace(practicePlace);
            harness.check(!practicePlace.isCancelled(), "practice stack accepts its own non-iron track anchor");
            bridge.onPlaced(practicePlace);
            player.getInventory().setHeldItemSlot(0);
            Block ordinary = placed.getRelative(0, 1, 0);
            org.bukkit.block.BlockState beforeOrdinary = ordinary.getState();
            ordinary.setType(Material.SANDSTONE);
            BlockPlaceEvent ordinaryPlace = new BlockPlaceEvent(ordinary, beforeOrdinary, placed,
                    player.getItemInHand(), player, true);
            bridge.onPlace(ordinaryPlace);
            harness.check(!ordinaryPlace.isCancelled(), "ordinary block can extend a practice block");
            bridge.onPlaced(ordinaryPlace);
            org.bukkit.event.player.PlayerMoveEvent practiceFall = new org.bukkit.event.player.PlayerMoveEvent(player,
                    player.getLocation(), new Location(player.getWorld(), placed.getX(), FastBridge.FLOOR_Y - 15, z + 0.5));
            bridge.onMove(practiceFall);
            harness.check(placed.getType() == Material.WOOL && ordinary.isEmpty(), "fall preserves only the second-slot practice block");
            harness.check(session.run.timerStart < 0 && session.run.count == 0 && session.run.blocks.size() == 1
                    && session.run.blocks.get(0)[0] == 0, "fall resets the run and seeds replay with retained scaffolding");
            player.performCommand("fb practice");
            harness.check(placed.isEmpty(), "disabling practice removes scaffolding before ranked runs");

        } finally {
            bridge.leave(player);
        }
    }

    private static void checkShapes(FbServerTest harness, FastBridge bridge, Player player, FastBridge.Sess session) throws Exception {
        player.performCommand("fb block oak-slab");
        harness.check(player.getItemInHand().getType() == Material.WOOD_STEP, "purchased slab delivered to hotbar");
        harness.check(!(Boolean) harness.call(bridge, "ranked", new Class<?>[]{FastBridge.Sess.class}, session),
                "slabs do not enter the timed leaderboard");
        int z = FastBridge.laneZ(session.lane, session.map);
        Block target = player.getWorld().getBlockAt(6, FastBridge.FLOOR_Y, z);
        Block support = target.getRelative(-1, 0, 0);
        org.bukkit.block.BlockState empty = target.getState();
        target.setTypeIdAndData(Material.WOOD_STEP.getId(), (byte) 8, false);
        BlockPlaceEvent slab = new BlockPlaceEvent(target, empty, support, player.getItemInHand(), player, true);
        bridge.onPlace(slab);
        harness.check(!slab.isCancelled(), "top slab placement allowed");
        bridge.onPlaced(slab);
        org.bukkit.block.BlockState half = target.getState();
        target.setTypeIdAndData(Material.WOOD_DOUBLE_STEP.getId(), (byte) 0, false);
        BlockPlaceEvent merge = new BlockPlaceEvent(target, half, support, player.getItemInHand(), player, true);
        bridge.onPlace(merge);
        harness.check(!merge.isCancelled(), "owned slab can merge into a double slab");
        bridge.onPlaced(merge);
        harness.check(session.run.blocks.size() == 2 && session.run.blocks.get(1)[4] == Material.WOOD_DOUBLE_STEP.getId(),
                "replay captures a double slab at the same coordinate");
        player.performCommand("fb block oak-stairs");
        harness.check(player.getItemInHand().getType() == Material.WOOD_STAIRS, "purchased stairs delivered to hotbar");
        harness.check(target.isEmpty(), "changing materials removes the previous player's slabs");
    }

    private static void testSavedLane(FbServerTest harness, org.bukkit.World world) {
        int lane = FastBridge.LANES - 1;
        int z = FastBridge.laneZ(lane, FbMap.PARKOUR_2);
        FbIslands beforeRestart = new FbIslands(harness);
        beforeRestart.build(world, lane, FbMap.PARKOUR_2);
        Block previous = world.getBlockAt(14, FastBridge.FLOOR_Y + 2, z + 1);
        harness.check(previous.getType() == Material.IRON_BLOCK, "old parkour was built");
        Block staleVine = world.getBlockAt(14, FastBridge.FLOOR_Y + 5, z);
        staleVine.setTypeIdAndData(Material.VINE.getId(), (byte) 4, false);
        beforeRestart.removeVines(staleVine.getChunk());
        harness.check(staleVine.isEmpty(), "existing vine removed from the FastBridge chunk");

        beforeRestart.build(world, lane, FbMap.PARKOUR_6);
        harness.check(world.getBlockAt(12, FastBridge.FLOOR_Y - 2, z).getType() == Material.IRON_BLOCK,
                "sixth course contains the first iron obstacle");
        harness.check(beforeRestart.finishPlate(FbMap.PARKOUR_6, 60, 2, -2)
                && world.getBlockAt(60, FastBridge.FLOOR_Y + 2, z - 2).getType() == Material.GOLD_PLATE,
                "sixth course includes its real finish plate");
        harness.check(world.getBlockAt(10, FastBridge.FLOOR_Y - 1, z).isEmpty(), "parkour route has no preplaced wool bridge");
        beforeRestart.build(world, lane, FbMap.WINTER);
        harness.check(world.getBlockAt(12, FastBridge.FLOOR_Y - 2, z).isEmpty(), "parkour is cleared when selecting a shop island");
        harness.check(world.getBlockAt(1, FastBridge.FLOOR_Y, z).getType() == Material.GOLD_BLOCK,
                "winter island has a supported spawn");
        beforeRestart.build(world, lane, FbMap.DESERT);
        harness.check(world.getBlockAt(1, FastBridge.FLOOR_Y, z).getType() == Material.GOLD_BLOCK,
                "desert island has a supported spawn");
        int replayZ = FastBridge.replayZ(lane);
        beforeRestart.build(world, lane, FbMap.UP83, FbIslands.DESERT, replayZ);
        harness.check(world.getBlockAt(89, 78, replayZ).getType() == Material.GOLD_PLATE,
                "new replays use their recorded theme at the original distance");
        beforeRestart.build(world, lane, FbMap.DESERT, FbIslands.LANIX, replayZ);
        harness.check(world.getBlockAt(23, 73, replayZ).getType() == Material.GOLD_PLATE
                && world.getBlockAt(89, 78, replayZ).isEmpty(),
                "old desert replays retain the old finish and clear the previous layout");
        beforeRestart.build(world, lane, FbMap.PARKOUR_2);

        FbIslands afterRestart = new FbIslands(harness);
        afterRestart.build(world, lane, FbMap.DEFAULT);
        harness.check(previous.isEmpty(), "a saved parkour does not overlap another map on initial build");
        afterRestart.build(world, lane, FbMap.PARKOUR_2);
        harness.check(previous.getType() == Material.IRON_BLOCK, "selecting parkour builds its own iron");
        afterRestart.build(world, lane, FbMap.PARKOUR_1);
        harness.check(previous.isEmpty(), "changing courses clears previous iron");
    }

    private static void checkFinishEdge(FbServerTest harness, FastBridge bridge, FbIslands islands, Player player,
                                        FbMap map, int lane, org.bukkit.block.BlockFace face) {
        Block anchor = null;
        for (int x = map.gap + 2; x < map.gap + 9 && anchor == null; x++) {
            for (int z = -6; z <= 6 && anchor == null; z++) {
                int outsideX = x + 2 * face.getModX();
                int outsideZ = z + 2 * face.getModZ();
                if (!islands.parkourFinishColumn(map, x, z)
                        || islands.parkourFinishColumn(map, x + face.getModX(), z + face.getModZ())
                        || islands.parkourFinishColumn(map, outsideX, outsideZ)
                        || islands.parkourFinishColumn(map, outsideX - 1, outsideZ)
                        || islands.parkourFinishColumn(map, outsideX + 1, outsideZ)
                        || islands.parkourFinishColumn(map, outsideX, outsideZ - 1)
                        || islands.parkourFinishColumn(map, outsideX, outsideZ + 1)) continue;
                for (int y = FastBridge.FLOOR_Y - 1; y <= FastBridge.FLOOR_Y + 4; y++) {
                    Block possible = player.getWorld().getBlockAt(x, y, lane + z);
                    if (possible.getType().isSolid() && possible.getRelative(face).isEmpty()
                            && Math.abs(z + 2 * face.getModZ()) <= 7) {
                        anchor = possible;
                        break;
                    }
                }
            }
        }
        harness.check(anchor != null, "finish island has an exposed " + face + " face");
        Block side = anchor.getRelative(face);
        org.bukkit.block.BlockState empty = side.getState();
        side.setType(Material.SANDSTONE);
        BlockPlaceEvent sidePlace = new BlockPlaceEvent(side, empty, anchor, player.getItemInHand(), player, true);
        bridge.onPlace(sidePlace);
        harness.check(!sidePlace.isCancelled(), "finish accepts placement on the " + face + " side");
        bridge.onPlaced(sidePlace);
        Block beyond = side.getRelative(face);
        empty = beyond.getState();
        beyond.setType(Material.SANDSTONE);
        try {
            BlockPlaceEvent beyondPlace = new BlockPlaceEvent(beyond, empty, side, player.getItemInHand(), player, true);
            bridge.onPlace(beyondPlace);
            harness.check(beyondPlace.isCancelled(), "finish build remains local on the " + face + " side");
        } finally {
            empty.update(true, false);
        }
    }

    private static Block findFinishGrass(Player player, FbMap map, int z) {
        for (int x = map.gap + 2; x < map.gap + 9; x++) {
            for (int offset = -5; offset <= 5; offset++) {
                Block block = player.getWorld().getBlockAt(x, FastBridge.FLOOR_Y, z + offset);
                if (block.getType() == Material.GRASS && block.getRelative(0, 1, 0).isEmpty()
                        && block.getRelative(0, 2, 0).isEmpty()) return block;
            }
        }
        return null;
    }
}
