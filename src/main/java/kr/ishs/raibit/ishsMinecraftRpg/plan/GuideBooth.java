package kr.ishs.raibit.ishsMinecraftRpg.plan;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 그림 안내방의 모양 (plans.yml 의 guide). 그림 벽 하나와, 거기서 몇 칸 떨어져 서는 자리로 된 닫힌 방이다.
 * 칸은 보는 사람 쪽에서 센다: 오른쪽으로 column, 아래로 row (왼쪽 위 액자가 0, 0), 벽에서 보는 사람 쪽으로 out.
 */
record GuideBooth(WorldBoard.Settings wall, List<String> pages) {

    /** 그림 옆에 이전, 다음 글자가 들어갈 칸 */
    private static final int SIDE = 2;
    private static final double EYE = 1.62;
    /** 눈에서 이만큼 앞부터 누르는 판이 시작한다. 손이 닿는 거리(3칸) 안이어야 한다 */
    private static final double PRESS_NEAR = 0.6;
    static final float PRESS_WIDTH = 2.6f, PRESS_HEIGHT = 5f;
    /** 가운데를 그냥 누르면 다음으로 넘어가게, 두 판의 경계를 왼쪽으로 살짝 옮긴 거리와 그만큼의 각도 */
    private static final double PRESS_SHIFT = 0.1;
    private static final float PRESS_SHIFT_DEGREES = 5f;

    record Cell(int x, int y, int z) {}

    /** @return 꺼져 있으면 null */
    static GuideBooth read(ConfigurationSection c) {
        WorldBoard.Settings wall = WorldBoard.read(c);
        if (wall == null) return null;
        List<String> pages = c.getStringList("pages");
        if (pages.isEmpty()) throw new IllegalArgumentException("guide.pages 에 그림 이름을 적어야 합니다");
        if (pages.size() > 10) throw new IllegalArgumentException("guide.pages 는 10장까지입니다");
        return new GuideBooth(wall, List.copyOf(pages));
    }

    /** 다음 쪽 번호 (0부터). 마지막 쪽에서 더 넘기면 pages 와 같아지고, 그러면 안내가 끝난다 */
    static int turned(int page, int step, int pages) {
        return Math.max(0, Math.min(pages, page + step));
    }

    /** 서는 자리의 out. 휴대폰 가로 화면에서도 그림의 위아래가 다 보이는 거리 */
    int distance() {
        return (wall.height() * 8 + 6) / 7;
    }

    /** 발이 놓이는 row. 화면 아래쪽은 아이템 칸이 가리므로 그림을 눈높이보다 위로 둔다 */
    private int feetRow() {
        return wall.height() - 1 - (int) Math.max(1, Math.round(wall.height() * 0.375 - EYE));
    }

    private int standColumn() {
        return wall.width() / 2;
    }

    private Cell cell(int column, int row, int out) {
        int[] at = wall.frame(column, row);
        return new Cell(at[0] + wall.face().getModX() * out, at[1], at[2] + wall.face().getModZ() * out);
    }

    /**
     * 세울 블록. 바닥과 천장은 보이지 않는 방벽에 검은 양탄자를 깔아서 만든다. 둘 다 햇빛을 막지 않아 아래 땅에
     * 그림자가 지지 않는다. 서는 자리는 발높이의 방벽과 머리 위의 방벽으로 둘러싸서, 눈앞을 가리지 않고 못 벗어나게 한다.
     */
    Map<Cell, Material> blocks() {
        Map<Cell, Material> out = new LinkedHashMap<>();
        int left = -SIDE - 1, right = wall.width() + SIDE, top = -3, bottom = wall.height() + 1, back = distance() + 1;
        for (int c = left; c <= right; c++) for (int o = -1; o <= back; o++) {
            if (c == left || c == right || o == -1 || o == back) {
                for (int r = top; r <= bottom; r++) out.put(cell(c, r, o), wall.block());
            } else {
                out.put(cell(c, bottom, o), Material.BARRIER);
                out.put(cell(c, bottom - 1, o), Material.BLACK_CARPET);
                out.put(cell(c, top + 1, o), Material.BARRIER);
                out.put(cell(c, top, o), Material.BLACK_CARPET);
            }
        }
        int c = standColumn(), feet = feetRow(), o = distance();
        out.put(cell(c, feet + 1, o), Material.BARRIER);
        out.put(cell(c - 1, feet, o), Material.BARRIER);
        out.put(cell(c + 1, feet, o), Material.BARRIER);
        out.put(cell(c, feet, o - 1), Material.BARRIER);
        out.put(cell(c, feet - 2, o), Material.BARRIER);
        out.put(cell(c, -1, 2), Material.LIGHT);
        out.put(cell(c, -1, o - 2), Material.LIGHT);
        return out;
    }

    /** 방의 두 모서리 [작은 X, Y, Z, 큰 X, Y, Z] */
    int[] bounds() {
        Cell a = cell(-SIDE - 1, -3, -1), b = cell(wall.width() + SIDE, wall.height() + 1, distance() + 1);
        return new int[]{Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z),
                Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)};
    }

    boolean contains(double x, double y, double z) {
        int[] b = bounds();
        return x >= b[0] && x < b[3] + 1 && y >= b[1] && y < b[4] + 1 && z >= b[2] && z < b[5] + 1;
    }

    /** 서는 자리에서 오른쪽으로 side, 위로 up, 그림 쪽으로 ahead 만큼 떨어진 점 [x, y, z] */
    double[] from(double side, double up, double ahead) {
        Cell feet = cell(standColumn(), feetRow(), distance());
        BlockFace right = wall.right(), face = wall.face();
        return new double[]{feet.x + 0.5 + right.getModX() * side - face.getModX() * ahead, feet.y + up,
                feet.z + 0.5 + right.getModZ() * side - face.getModZ() * ahead};
    }

    /** 누르는 판의 바닥 가운데. 화면 왼쪽 절반이 이전, 오른쪽 절반이 다음이다 */
    double[] press(boolean next) {
        double half = PRESS_WIDTH / 2.0;
        return from((next ? half : -half) - PRESS_SHIFT, -1, PRESS_NEAR + half);
    }

    /** 이전, 다음 글자가 뜨는 곳: 그림의 양옆 */
    double[] label(boolean next) {
        double side = wall.width() / 2.0 + 0.9;
        return from(next ? side : -side, 1.2, distance());
    }

    /** 그림을 똑바로 바라보는 방향 */
    float yaw() {
        return switch (wall.face()) {
            case NORTH -> 0f;
            case EAST -> 90f;
            case SOUTH -> 180f;
            default -> -90f;
        };
    }

    /** 누르는 판을 거치지 않고 눌렀을 때, 바라보는 쪽이 이전(-1)인지 다음(1)인지 */
    int side(float lookingYaw) {
        float off = ((lookingYaw - yaw()) % 360 + 540) % 360 - 180;
        return off < -PRESS_SHIFT_DEGREES ? -1 : 1;
    }
}
