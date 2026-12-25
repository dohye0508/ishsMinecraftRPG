package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The design of one base island, as block data text at offsets from the core beacon. It needs no
 * server, and the same arguments always give the same island.
 *
 * <p>From the top down: a stone plaza ringed in the club colour, with the beacon on an iron base so
 * that it shines a beam tinted by the glass above it; a grass rise with lamp posts, two trees and
 * flowers; a sand beach level with the water; and a rock skirt sloping to the flat sea floor. A path
 * and a wooden jetty lead from the plaza toward the main island, flanked by two club banners.
 *
 * <p>Heights are offsets from the core, which stands two blocks above the water: 0 is where players
 * stand on the plaza, -2 is the top water block, {@code -2 - depth} is the top of the sea floor.
 */
final class FestivalIsland {
    record Offset(int x, int y, int z) {}

    /** No block of the design is farther from the core than this, sideways. */
    static final int REACH = FestivalSeabed.ISLAND_REACH - 2;

    /** The grass rise around the plaza reaches this far from the core. */
    private static final double RISE = 7.6;

    private static final String WATER_PLANT = "[waterlogged=true]";

    private FestivalIsland() {}

    /**
     * @param team the club, which only varies the outline of the island
     * @param color the club's block from festival.yml, such as {@code RED_CONCRETE}
     * @param towardX with {@code towardZ}, the direction from the core to the main island
     * @param depth blocks of water over the flat sea floor around the island
     */
    static Map<Offset, String> plan(String team, String color, double towardX, double towardZ, int depth) {
        Map<Offset, String> plan = new LinkedHashMap<>();
        String block = "minecraft:" + color.toLowerCase();
        String dye = color.endsWith("_CONCRETE") ? color.substring(0, color.length() - 9).toLowerCase() : "white";
        int salt = team.hashCode();
        double phaseA = FestivalSeabed.hash(salt, 1, 7) * Math.PI * 2, phaseB = FestivalSeabed.hash(salt, 2, 7) * Math.PI * 2;
        double length = Math.hypot(towardX, towardZ);
        double ux = length == 0 ? 1 : towardX / length, uz = length == 0 ? 0 : towardZ / length;
        int floor = -2 - depth;

        for (int x = -REACH; x <= REACH; x++)
            for (int z = -REACH; z <= REACH; z++) {
                double r = Math.hypot(x, z);
                double angle = Math.atan2(z, x);
                double edge = 11.5 + 1.4 * Math.sin(3 * angle + phaseA) + .9 * Math.sin(5 * angle + phaseB);
                double pick = FestivalSeabed.hash(x + salt, z, 13);
                int top;
                if (r <= RISE) top = -1;
                else if (r <= edge) top = -2;
                else top = -2 - (int) Math.ceil((r - edge) * 1.1);
                if (top <= floor) continue;

                for (int y = floor + 1; y <= top; y++) plan.put(new Offset(x, y, z), "minecraft:stone");
                if (top == -1) {
                    plan.put(new Offset(x, -1, z), "minecraft:grass_block");
                    plan.put(new Offset(x, -2, z), "minecraft:dirt");
                    plan.put(new Offset(x, -3, z), "minecraft:dirt");
                    if (pick < .22) plan.put(new Offset(x, 0, z), "minecraft:short_grass");
                    else if (pick < .30)
                        plan.put(
                                new Offset(x, 0, z),
                                "minecraft:" + new String[] {"dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower"}[(int) (pick * 1000) % 5]);
                } else if (top == -2) {
                    plan.put(new Offset(x, -2, z), "minecraft:sand");
                    plan.put(new Offset(x, -3, z), "minecraft:sand");
                    plan.put(new Offset(x, -4, z), "minecraft:sandstone");
                } else {
                    String skin = top >= -4 ? "minecraft:sand" : pick < .45 ? "minecraft:stone" : pick < .75 ? "minecraft:andesite" : pick < .9 ? "minecraft:gravel" : "minecraft:mossy_cobblestone";
                    plan.put(new Offset(x, top, z), skin);
                    double grow = FestivalSeabed.hash(x, z + salt, 17);
                    if (top <= -4 && grow < .2) plan.put(new Offset(x, top + 1, z), "minecraft:seagrass");
                    else if (top <= -4 && grow < .25) plan.put(new Offset(x, top + 1, z), "minecraft:sea_pickle[pickles=" + (1 + (int) (grow * 400) % 3) + ",waterlogged=true]");
                    else if (top <= -4 && top >= -8 && grow < .31) {
                        String coral = new String[] {"tube", "brain", "bubble", "fire", "horn"}[(int) (grow * 5000) % 5];
                        plan.put(new Offset(x, top, z), "minecraft:" + coral + "_coral_block");
                        plan.put(new Offset(x, top + 1, z), "minecraft:" + coral + "_coral" + WATER_PLANT);
                    }
                }
            }

        // The path, then the jetty over the beach and the water, toward the main island.
        for (double t = 4.5; t <= 17; t += .25)
            for (int side = -1; side <= 1; side++) {
                int x = (int) Math.round(t * ux - side * uz), z = (int) Math.round(t * uz + side * ux);
                boolean rise = "minecraft:grass_block".equals(plan.get(new Offset(x, -1, z)));
                if (rise && side != 0) continue;
                plan.put(new Offset(x, -1, z), rise ? "minecraft:dirt_path" : "minecraft:spruce_planks");
                plan.remove(new Offset(x, 0, z));
            }
        // Posts under the jetty, a lantern on each side of its far end.
        for (double t : new double[] {11, 14, 17})
            for (int side = -1; side <= 1; side += 2) {
                int x = (int) Math.round(t * ux - side * uz), z = (int) Math.round(t * uz + side * ux);
                if (!"minecraft:spruce_planks".equals(plan.get(new Offset(x, -1, z)))) continue;
                for (int y = -2; y > floor; y--) {
                    String there = plan.get(new Offset(x, y, z));
                    // A post stands on the rock; a sea plant in its way gives up its place.
                    if (there != null && !there.contains("seagrass") && !there.contains("waterlogged")) break;
                    plan.put(new Offset(x, y, z), "minecraft:stripped_spruce_log");
                }
                if (t == 17) {
                    plan.put(new Offset(x, 0, z), "minecraft:spruce_fence");
                    plan.put(new Offset(x, 1, z), "minecraft:lantern");
                }
            }

        // The plaza: iron under the beacon, stone around it, the club colour on the rim.
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                int d = x * x + z * z;
                if (d > 21) continue;
                String tile =
                        Math.abs(x) <= 1 && Math.abs(z) <= 1
                                ? "minecraft:iron_block"
                                : d >= 14 ? block : (x + z & 1) == 0 ? "minecraft:polished_andesite" : "minecraft:smooth_stone";
                plan.put(new Offset(x, -1, z), tile);
                plan.remove(new Offset(x, 0, z));
            }
        plan.put(new Offset(0, 0, 0), "minecraft:beacon");
        plan.put(new Offset(0, 1, 0), "minecraft:" + dye + "_stained_glass");

        // Four lamp posts at the corners of the plaza.
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) {
                plan.put(new Offset(4 * sx, -1, 4 * sz), "minecraft:stone_bricks");
                plan.put(new Offset(4 * sx, 0, 4 * sz), "minecraft:stone_brick_wall");
                plan.put(new Offset(4 * sx, 1, 4 * sz), "minecraft:stone_brick_wall");
                plan.put(new Offset(4 * sx, 2, 4 * sz), "minecraft:lantern");
            }

        // Two club banners where the path leaves the plaza, facing the main island.
        int rotation = Math.floorMod((int) Math.round(Math.atan2(-ux, uz) / (Math.PI / 8)), 16);
        for (int side = -1; side <= 1; side += 2) {
            int x = (int) Math.round(5.6 * ux - side * 2.2 * uz), z = (int) Math.round(5.6 * uz + side * 2.2 * ux);
            if (!"minecraft:grass_block".equals(plan.get(new Offset(x, -1, z)))) continue;
            plan.put(new Offset(x, 0, z), "minecraft:" + dye + "_banner[rotation=" + rotation + "]");
        }

        // Two trees on the far side of the rise, clear of the plaza and its lamp posts.
        for (int side = -1; side <= 1; side += 2) {
            int tx = 0, tz = 0;
            for (int turn : new int[] {155, 145, 165, 135, 175, 125, 115}) {
                double a = Math.atan2(uz, ux) + side * Math.toRadians(turn);
                tx = (int) Math.round(6.6 * Math.cos(a));
                tz = (int) Math.round(6.6 * Math.sin(a));
                if (Math.max(Math.abs(Math.abs(tx) - 4), Math.abs(Math.abs(tz) - 4)) >= 3
                        && "minecraft:grass_block".equals(plan.get(new Offset(tx, -1, tz)))) break;
            }
            int height = side < 0 ? 4 : 5;
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++)
                    for (int y = height - 2; y <= height + 1; y++) {
                        int wide = y >= height ? 1 : 2;
                        if (Math.abs(x) > wide || Math.abs(z) > wide) continue;
                        if (Math.abs(x) == wide && Math.abs(z) == wide && FestivalSeabed.hash(tx + x, tz + z, y + salt) < .6)
                            continue;
                        plan.putIfAbsent(
                                new Offset(tx + x, y, tz + z),
                                FestivalSeabed.hash(tx + x, tz + z, y + 31) < .15
                                        ? "minecraft:flowering_azalea_leaves[persistent=true]"
                                        : "minecraft:oak_leaves[persistent=true]");
                    }
            plan.put(new Offset(tx, -1, tz), "minecraft:dirt");
            for (int y = 0; y < height; y++) plan.put(new Offset(tx, y, tz), "minecraft:oak_log");
            plan.remove(new Offset(tx, height + 1, tz));
            plan.put(new Offset(tx, height + 1, tz), "minecraft:oak_leaves[persistent=true]");
        }
        return plan;
    }
}
