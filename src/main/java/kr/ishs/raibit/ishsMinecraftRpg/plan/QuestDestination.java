package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import org.bukkit.Location;

/** 학교 지도에 표시할 현재 단계의 목적지. 방향은 플레이어가 보는 쪽과 관계없이 북쪽 기준이다. */
public record QuestDestination(String label, double x, double y, double z) {
    private static final String[] COMPASS = {"동", "남동", "남", "남서", "서", "북서", "북", "북동"};

    public String guide(Location here) {
        if (!FestivalGame.isMain(here.getWorld())) return label + " · /학교";
        double dx = x - here.getX(), dz = z - here.getZ();
        long distance = Math.round(Math.hypot(dx, dz));
        String direction = COMPASS[(int) Math.round(Math.atan2(dz, dx) * 4 / Math.PI) & 7];
        String level = y - here.getY() >= 4 ? " · 위쪽" : here.getY() - y >= 4 ? " · 아래쪽" : "";
        return label + level + (distance < 2 ? "" : " · " + direction + "쪽 " + distance + "칸");
    }

    /** 다른 층은 위아래로, 다른 건물은 그쪽 가장자리를 향해 표시한다. */
    byte direction(FloorPlans.Plan plan, Location here) {
        if (plan.outdoors() || FloorPlans.at(x, y, z) == plan) return 0;
        if (plan.covers(x, z)) return (byte) (y > here.getY() ? 8 : 0);
        return bearing(plan, here);
    }

    byte bearing(FloorPlans.Plan plan, Location here) {
        float yaw = (float) Math.toDegrees(Math.atan2(here.getX() - x, z - here.getZ()));
        return FloorMapRenderer.direction(plan.turn(yaw));
    }
}
