package ru.mcapex.tiertests;

/** Геометрия мира остаётся постоянной в пределах одного синхронного поиска. */
final class BlockGridCache implements BlockPlanner.Grid {
    private final BlockPlanner.Grid source;
    private final long[] keys = new long[4096];
    private final byte[] values = new byte[4096];

    BlockGridCache(BlockPlanner.Grid source) {
        this.source = source;
    }

    @Override
    public boolean solid(int x, int y, int z) {
        long key = ((long) x & 0x3FFFFFFL) << 38
                | ((long) z & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
        long hash = (key ^ (key >>> 33)) * 0xff51afd7ed558ccdL;
        int slot = (int) (hash ^ (hash >>> 33)) & (values.length - 1);
        byte value = values[slot];
        if (value != 0 && keys[slot] == key) {
            return value == 2;
        }

        boolean solid = source.solid(x, y, z);
        keys[slot] = key;
        values[slot] = (byte) (solid ? 2 : 1);
        return solid;
    }
}
