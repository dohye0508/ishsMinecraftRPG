package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What the sea looks like at one column, worked out from the coordinates alone: the same settings
 * always give the same sea, so running the job twice changes nothing the second time.
 *
 * <p>The floor lies {@code sea.depth} blocks under the surface, give or take {@link #RELIEF}, and
 * climbs to the shore of the main island. Plants come in patches rather than evenly: seagrass
 * meadows, kelp forests in deeper water, coral on the shallow shelf, and a few magma vents far from
 * every shore. Around each base the floor is flat and bare, which is where the island is built.
 *
 * <p>Blocks are named as block data text ({@code minecraft:kelp[age=25]}), so this class needs no
 * server.
 */
final class FestivalSeabed {
    /** How far the floor wanders above and below {@code sea.depth}. */
    static final int RELIEF = 3;
    /** Around a base core the floor is flat and bare within this distance. */
    static final int ISLAND_REACH = 26;
    /** Past this distance from a base core the floor is as uneven as anywhere. */
    private static final int ISLAND_BLEND = 38;
    /** Blocks under the floor that the job lays, and so the room the world needs below the deepest floor. */
    static final int UNDER_FLOOR = 2;

    static final String WATER = "minecraft:water";
    static final String STONE = "minecraft:stone";
    static final String MAGMA = "minecraft:magma_block";
    static final String BUBBLES = "minecraft:bubble_column[drag=true]";
    private static final String[] CORAL = {"tube", "brain", "bubble", "fire", "horn"};
    private static final int VENT_CELL = 72;

    private FestivalSeabed() {}

    enum Kind {
        /** Outside the sea area: untouched. */
        OUTSIDE,
        /** The outermost ring of the sea area: a barrier wall up to the water line. */
        RIM,
        /** The main island: kept, and the hollow under it is filled with stone. */
        LAND,
        /** Open sea: everything above the floor is cut away and becomes water. */
        SEA
    }

    /**
     * @param depth how many blocks of water stand here (the floor's top block is {@code level - depth})
     * @param ground the top two blocks of the floor
     * @param above what stands on the floor, from the bottom up; water fills the rest
     */
    record Column(Kind kind, int depth, String ground, List<String> above) {}

    private static final Column OUTSIDE = new Column(Kind.OUTSIDE, 0, null, List.of());
    private static final Column RIM = new Column(Kind.RIM, 0, null, List.of());
    private static final Column LAND = new Column(Kind.LAND, 0, null, List.of());

    static Column column(FestivalSettings s, int x, int z) {
        var area = s.sea.area();
        if (!area.contains(x, z)) return OUTSIDE;
        if (x == area.minX() || x == area.maxX() || z == area.minZ() || z == area.maxZ()) return RIM;
        if (s.island != null && s.island.contains(x, z)) return LAND;

        String sand = "minecraft:" + s.sea.floor().name().toLowerCase();
        double base = nearestBase(s, x, z);
        if (base <= ISLAND_REACH) return new Column(Kind.SEA, s.sea.depth(), sand, List.of());

        int open = openDepth(s, x, z, base);
        int depth = Math.min(open, shelf(s, x, z));
        List<String> above = new ArrayList<>();

        // Magma vents: a dark ring of basalt around glowing magma that pulls swimmers down.
        double[] vent = vent(s, x, z);
        if (vent != null) {
            double d = Math.hypot(x - vent[0], z - vent[1]);
            if (d <= vent[2] + 1.5) {
                double pick = hash(x, z, 91);
                if (d <= 1.2 || d <= vent[2] && pick < .35) {
                    for (int i = 0; i < depth + (d <= 1.2 ? 1 : 0); i++) above.add(BUBBLES);
                    return new Column(Kind.SEA, depth + (d <= 1.2 ? 1 : 0), MAGMA, above);
                }
                String rock =
                        d <= vent[2]
                                ? (pick < .7 ? "minecraft:basalt" : "minecraft:blackstone")
                                : (pick < .5 ? "minecraft:smooth_basalt" : pick < .8 ? "minecraft:blackstone" : "minecraft:gravel");
                return new Column(Kind.SEA, depth, rock, above);
            }
        }

        double patch = noise(x, z, 20, 11);
        String ground = depth <= 2 ? sand : patch > .68 ? "minecraft:gravel" : patch < .2 && depth >= 4 ? "minecraft:clay" : sand;

        // Coral on the shallow shelf, one colour to a patch.
        if (depth >= 2 && depth <= 6 && noise(x, z, 16, 23) > .6) {
            String coral = CORAL[(int) (noise(x, z, 34, 29) * 15) % CORAL.length];
            double pick = hash(x, z, 31);
            if (pick < .55) {
                ground = "minecraft:" + coral + "_coral_block";
                if (depth >= 3 && hash(x, z, 37) < .3) depth--;
                double top = hash(x, z, 41);
                if (top < .4) above.add("minecraft:" + coral + "_coral[waterlogged=true]");
                else if (top < .55) above.add("minecraft:" + coral + "_coral_fan[waterlogged=true]");
                else if (top < .63) above.add(pickles(x, z));
            } else if (pick < .7) above.add("minecraft:seagrass");
            return new Column(Kind.SEA, depth, ground, above);
        }

        // Kelp forests in deeper water; every stalk leaves at least a block of water over it.
        if (depth >= 6 && noise(x, z, 34, 47) > .62 && hash(x, z, 53) < .5) {
            int height = 2 + (int) (hash(x, z, 59) * (depth - 3));
            for (int i = 1; i < height; i++) above.add("minecraft:kelp_plant");
            above.add("minecraft:kelp[age=25]");
            return new Column(Kind.SEA, depth, ground, above);
        }

        double scatter = hash(x, z, 61);
        if (depth >= 5 && scatter < .005) {
            // A lone mossy rock.
            above.add(hash(x, z, 67) < .5 ? "minecraft:mossy_cobblestone" : "minecraft:andesite");
            if (hash(x, z, 71) < .4) above.add("minecraft:mossy_cobblestone");
            return new Column(Kind.SEA, depth, "minecraft:mossy_cobblestone", above);
        }
        if (depth >= 6 && scatter < .009) {
            above.add(pickles(x, z));
            return new Column(Kind.SEA, depth, ground, above);
        }
        if (!ground.endsWith("clay")) {
            boolean meadow = noise(x, z, 22, 73) > .58;
            double blade = hash(x, z, 79);
            if (meadow && blade < .12 && depth >= 3) {
                above.add("minecraft:tall_seagrass[half=lower]");
                above.add("minecraft:tall_seagrass[half=upper]");
            } else if (blade < (meadow ? .5 : .03)) above.add("minecraft:seagrass");
        }
        return new Column(Kind.SEA, depth, ground, above);
    }

    /** The deepest any column can be, vents included. */
    static int deepest(FestivalSettings s) {
        return s.sea.depth() + RELIEF + 1;
    }

    /** The depth away from the main island's shore. */
    private static int openDepth(FestivalSettings s, int x, int z, double base) {
        double uneven = Math.min(1, Math.max(0, (base - ISLAND_REACH) / (ISLAND_BLEND - ISLAND_REACH)));
        return s.sea.depth() + (int) Math.round(uneven * (noise(x, z, 48, 3) - .5) * 2 * RELIEF);
    }

    /** The depth the shore of the main island allows: one block at the water's edge, deeper outward. */
    private static int shelf(FestivalSettings s, int x, int z) {
        return s.island == null ? Integer.MAX_VALUE : 1 + (int) (shore(s.island, x, z) * .6);
    }

    /** About how far outside the island outline a point is. */
    static double shore(FestivalSettings.Shape island, int x, int z) {
        double dx = x - island.centerX(), dz = z - island.centerZ();
        double f =
                Math.pow(
                        Math.pow(Math.abs(dx) / island.radiusX(), island.roundness())
                                + Math.pow(Math.abs(dz) / island.radiusZ(), island.roundness()),
                        1 / island.roundness());
        return f <= 1 ? 0 : Math.hypot(dx, dz) * (1 - 1 / f);
    }

    private static double nearestBase(FestivalSettings s, int x, int z) {
        double nearest = Double.MAX_VALUE;
        for (FestivalSettings.Base b : s.bases.values())
            nearest = Math.min(nearest, Math.hypot(x - b.core().x(), z - b.core().z()));
        return nearest;
    }

    /** The vent this column belongs to, as {centre x, centre z, radius}, or null. */
    private static double[] vent(FestivalSettings s, int x, int z) {
        int cx = Math.floorDiv(x, VENT_CELL), cz = Math.floorDiv(z, VENT_CELL);
        for (int ix = cx - 1; ix <= cx + 1; ix++)
            for (int iz = cz - 1; iz <= cz + 1; iz++) {
                if (hash(ix, iz, 83) >= .5) continue;
                int vx = ix * VENT_CELL + 8 + (int) (hash(ix, iz, 87) * (VENT_CELL - 16));
                int vz = iz * VENT_CELL + 8 + (int) (hash(ix, iz, 89) * (VENT_CELL - 16));
                double radius = 2.2 + hash(ix, iz, 97) * 1.3;
                if (Math.hypot(x - vx, z - vz) > radius + 1.5) continue;
                // Only in deep water, well away from the island and every base.
                double base = nearestBase(s, vx, vz);
                if (base < 60 || s.island != null && shore(s.island, vx, vz) < 36) continue;
                if (openDepth(s, vx, vz, base) < s.sea.depth()) continue;
                var area = s.sea.area();
                if (vx - area.minX() < 8 || area.maxX() - vx < 8 || vz - area.minZ() < 8 || area.maxZ() - vz < 8)
                    continue;
                return new double[] {vx, vz, radius};
            }
        return null;
    }

    private static String pickles(int x, int z) {
        return "minecraft:sea_pickle[pickles=" + (1 + (int) (hash(x, z, 101) * 4)) + ",waterlogged=true]";
    }

    /** A number from 0 up to 1 that depends only on the arguments. */
    static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise from 0 to 1 whose patches are about {@code size} blocks wide. */
    static double noise(int x, int z, int size, int salt) {
        return (lattice(x, z, size, salt) * 2 + lattice(x, z, Math.max(2, size / 2), salt + 1)) / 3;
    }

    private static double lattice(int x, int z, int size, int salt) {
        int ix = Math.floorDiv(x, size), iz = Math.floorDiv(z, size);
        double fx = (x - ix * size) / (double) size, fz = (z - iz * size) / (double) size;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, iz, salt), b = hash(ix + 1, iz, salt);
        double c = hash(ix, iz + 1, salt), d = hash(ix + 1, iz + 1, salt);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    /** The clubs whose core lies within {@link #ISLAND_REACH} of the column, among {@code standing}. */
    static boolean onStandingIsland(FestivalSettings s, int x, int z, Set<String> standing) {
        for (var base : s.bases.entrySet()) {
            if (!standing.contains(base.getKey())) continue;
            var core = base.getValue().core();
            if (Math.hypot(x - core.x(), z - core.z()) <= ISLAND_REACH) return true;
        }
        return false;
    }
}
