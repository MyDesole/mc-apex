package ru.mcapex.tiertests;

import java.util.Random;

public final class BlockPlannerChecks {
    private static long reads;

    public static void main(String[] args) {
        long checksum = 1;
        long start = System.nanoTime();
        for (int repeat = 0; repeat < 3; repeat++) {
            for (int scenario = 0; scenario < 8; scenario++) {
                final int seed = scenario;
                BlockPlanner.Grid grid = new BlockPlanner.Grid() {
                    public boolean solid(int x, int y, int z) {
                        reads++;
                        // Flat arena, holes, pillars and a low ceiling.
                        return y < 64 || (seed % 2 == 1 && x == 2 && z >= -2 && z <= 2 && y < 67)
                                || (seed >= 4 && y == 67 && x > -2 && x < 3 && z == 1);
                    }
                };
                for (BlockPlanner.Goal goal : BlockPlanner.Goal.values()) {
                    BlockPlanner.Plan plan = BlockPlanner.plan(goal, grid,
                            -.5, 64, .5, 3.5 + scenario % 3, 64 + scenario % 2, 1.5,
                            3, 6, scenario % 2 == 0, new Random(scenario * 31 + goal.ordinal()));
                    checksum = checksum * 31 + (plan == null ? 0 : plan.breakIdx + 17);
                    if (plan != null) {
                        checksum = checksum * 31 + Double.doubleToLongBits(plan.score);
                        for (int[] cell : plan.cells) {
                            for (int value : cell) checksum = checksum * 31 + value;
                        }
                    }
                }
            }
        }
        if (checksum != 8356431876607205694L) {
            throw new AssertionError("Planner decisions changed: " + checksum);
        }
        if (reads >= 1100000) {
            throw new AssertionError("Repeated world reads: " + reads);
        }
        final boolean[] changed = {false};
        BlockPlanner.Grid source = new BlockPlanner.Grid() {
            public boolean solid(int x, int y, int z) {
                return changed[0];
            }
        };
        BlockGridCache first = new BlockGridCache(source);
        if (first.solid(-17, 64, -33)) throw new AssertionError("Expected air");
        changed[0] = true;
        if (first.solid(-17, 64, -33)) throw new AssertionError("Snapshot changed");
        if (!new BlockGridCache(source).solid(-17, 64, -33)) {
            throw new AssertionError("New search did not observe world change");
        }
        System.out.println("checksum=" + checksum + " reads=" + reads + " ms=" + (System.nanoTime() - start) / 1000000);
    }
}
