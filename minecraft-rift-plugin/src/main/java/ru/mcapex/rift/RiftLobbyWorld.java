package ru.mcapex.rift;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Random;
import java.util.zip.GZIPInputStream;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.generator.ChunkGenerator;

final class RiftLobbyWorld {
    static final String NAME = "gemrush_lobby";
    private static final String INSTALLED = "apexGemRushLobbyBuilt";

    static World open() {
        World world = Bukkit.getWorld(NAME);
        if (world == null) {
            world = new WorldCreator(NAME).generateStructures(false).generator(new ChunkGenerator() {
                @Override public byte[][] generateBlockSections(World w, Random random, int x, int z, BiomeGrid biomes) {
                    return new byte[16][];
                }
                @Override public Location getFixedSpawnLocation(World w, Random random) {
                    return new Location(w, 106.5, 61.5, 72.5);
                }
            }).createWorld();
        }
        if (world == null) throw new IllegalStateException("Cannot create GemRush lobby world");
        world.setAutoSave(true);
        world.setPVP(false);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRuleValue("doMobSpawning", "false");
        world.setGameRuleValue("doDaylightCycle", "false");
        world.setGameRuleValue("doWeatherCycle", "false");
        world.setStorm(false);
        world.setTime(18000);
        if (!"true".equals(world.getGameRuleValue(INSTALLED))) {
            try (InputStream resource = RiftLobbyWorld.class.getResourceAsStream("/winter-lobby.blocks.gz")) {
                if (resource == null) throw new IOException("Missing winter lobby template");
                try (DataInputStream data = new DataInputStream(new GZIPInputStream(resource))) {
                    int x;
                    while ((x = data.read()) != -1) {
                        int y = data.readUnsignedByte(), z = data.readUnsignedByte();
                        int type = data.readUnsignedByte(), variant = data.readUnsignedByte();
                        world.getBlockAt(x, y, z).setTypeIdAndData(type, (byte) variant, false);
                    }
                }
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot load winter lobby", failure);
            }
            world.setGameRuleValue(INSTALLED, "true");
            world.save();
        }
        world.setSpawnLocation(106, 62, 72);
        return world;
    }
}
