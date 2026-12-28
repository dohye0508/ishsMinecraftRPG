package kr.ishs.raibit.ishsMinecraftRpg;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * 맵 관련 설정(인증 장소, 최초 스폰, 맵 경계)을 config.yml에서 읽어 보관합니다.
 * 기획팀이 코드를 건드리지 않고 config.yml의 값만 고쳐서 바꿀 수 있도록 하기 위한 클래스입니다.
 *
 * config.yml에는 블록 좌표(F3 화면에 보이는 정수 좌표)를 적고,
 * 여기서 블록 중앙(+0.5)으로 변환해 사용합니다.
 */
public final class MapConfig {

    private MapConfig() {}

    // ---- 리로스쿨 인증 ----
    public static boolean authEnabled = true;
    public static boolean rememberLogin = true;
    public static double authX = 231.5;
    public static double authY = -43.0;
    public static double authZ = 363.5;
    /** 인증 중 이동 가능 범위: 대기소 중심에서 상하좌우로 이만큼 (한 변 길이의 절반) */
    public static double authLockHalf = 7.5;

    /** 인증에 연속으로 실패할 수 있는 횟수. 넘으면 서버에서 내보낸다 */
    public static int authMaxFail = 5;
    /** 인증 대기 중, 인증 성공 후의 게임모드 */
    public static org.bukkit.GameMode authGameModeWaiting = org.bukkit.GameMode.ADVENTURE;
    public static org.bukkit.GameMode authGameModeAfter = org.bukkit.GameMode.SURVIVAL;

    // ---- 테스트 계정 (리로스쿨 확인 없이 통과하는 임시 계정, 운영 서버에서는 꺼 둔다) ----
    public static boolean testAccountEnabled = false;
    public static String testAccountId = "";
    public static String testAccountPassword = "";
    public static String testAccountName = "";
    public static String testAccountStudentId = "";
    public static String testAccountGeneration = "";

    // ---- 최초 스폰 ----
    public static double spawnX = 305.5;
    public static double spawnY = -34.0;
    public static double spawnZ = 156.5;

    // ---- 맵 경계 (직사각형) ----
    public static boolean borderEnabled = true;
    public static double borderMinX = 20.0;
    public static double borderMaxX = 551.0; // 큰 쪽 블록의 끝(+1)
    public static double borderMinZ = 15.0;
    public static double borderMaxZ = 221.0; // 큰 쪽 블록의 끝(+1)

    // ---- 스킬 안전 구역과 스킬 안전 규칙 ----
    /** 스킬 안전 구역 (config.yml 의 skills.safe-zones). 인증 대기소는 여기에 없어도 항상 안전 구역이다 */
    public static java.util.List<kr.ishs.raibit.ishsMinecraftRpg.skill.SafeZone> safeZones = new java.util.ArrayList<>();
    /** 조종(컨트롤) 효과가 끝난 뒤 다시 조종당하지 않는 시간(초) */
    public static double controlImmunitySeconds = 30.0;
    /** 조종/밀치기로 움직일 때 허용하는 최대 낙차(블록). 이보다 높은 곳에서 떨어질 방향이면 수평 이동을 멈춘다 */
    public static int controlMaxDrop = 4;
    /** true 면 아직 레벨이 모자란 스킬도 핫바에 잠긴 상태로 보여 준다 */
    public static boolean showLockedSkills = true;
    /** 스킬 문구를 액션바에 띄운 뒤, 평소 HP/MP 액션바가 다시 덮어쓰기까지 기다리는 시간(초) */
    public static double skillActionBarSeconds = 1.5;

    /** config.yml 값을 읽어 반영합니다. 값이 없으면 jar 안의 기본 config.yml 값이 쓰입니다. */
    public static void load(FileConfiguration c) {
        load(c, null);
    }

    /** config.yml 값을 읽어 반영합니다. log 가 있으면 잘못된 안전 구역을 경고합니다. */
    public static void load(FileConfiguration c, java.util.logging.Logger log) {
        authEnabled = c.getBoolean("auth.enabled", true);
        rememberLogin = c.getBoolean("auth.remember-login", true);
        authX = c.getInt("auth.room.x", 231) + 0.5;
        authY = c.getDouble("auth.room.y", -43.0);
        authZ = c.getInt("auth.room.z", 363) + 0.5;
        authLockHalf = Math.max(1.0, c.getDouble("auth.lock-size", 15.0) / 2.0);

        authMaxFail = Math.max(1, c.getInt("auth.max-fail", 5));
        authGameModeWaiting = gameMode(c.getString("auth.gamemode.waiting"), org.bukkit.GameMode.ADVENTURE);
        authGameModeAfter = gameMode(c.getString("auth.gamemode.after"), org.bukkit.GameMode.SURVIVAL);

        // 아이디나 비밀번호가 비어 있으면 켜져 있어도 쓰지 않는다 (빈 값으로 통과되는 일을 막기 위해)
        testAccountId = c.getString("auth.test-account.id", "");
        testAccountPassword = c.getString("auth.test-account.password", "");
        testAccountEnabled = c.getBoolean("auth.test-account.enabled", false)
                && !testAccountId.isEmpty() && !testAccountPassword.isEmpty();
        testAccountName = c.getString("auth.test-account.display-name", "");
        testAccountStudentId = c.getString("auth.test-account.student-id", "");
        testAccountGeneration = c.getString("auth.test-account.generation", "");

        spawnX = c.getInt("spawn.first.x", 305) + 0.5;
        spawnY = c.getDouble("spawn.first.y", -34.0);
        spawnZ = c.getInt("spawn.first.z", 156) + 0.5;

        borderEnabled = c.getBoolean("border.enabled", true);
        int x1 = c.getInt("border.corner1.x", 20);
        int z1 = c.getInt("border.corner1.z", 220);
        int x2 = c.getInt("border.corner2.x", 550);
        int z2 = c.getInt("border.corner2.z", 15);
        // 꼭짓점 순서와 상관없이 작은 값/큰 값으로 정리 (큰 쪽은 블록의 끝까지 포함)
        borderMinX = Math.min(x1, x2);
        borderMaxX = Math.max(x1, x2) + 1.0;
        borderMinZ = Math.min(z1, z2);
        borderMaxZ = Math.max(z1, z2) + 1.0;

        safeZones = kr.ishs.raibit.ishsMinecraftRpg.skill.SafeZone.parseList(c.getMapList("skills.safe-zones"), log);
        controlImmunitySeconds = Math.max(0.0, c.getDouble("skills.control-immunity-seconds", 30.0));
        controlMaxDrop = Math.max(0, c.getInt("skills.control-max-drop", 4));
        showLockedSkills = c.getBoolean("skills.show-locked-skills", true);
        skillActionBarSeconds = Math.max(0.0, c.getDouble("skills.action-bar-seconds", 1.5));
    }

    /** 인증 대기소 범위 안인지 (높이는 보지 않는다) */
    public static boolean isInAuthArea(double x, double z) {
        return Math.abs(x - authX) <= authLockHalf && Math.abs(z - authZ) <= authLockHalf;
    }

    /** 스킬 안전 구역(skills.safe-zones 또는 인증 대기소) 안인지 */
    public static boolean isSafeZone(String world, double x, double y, double z) {
        if (isInAuthArea(x, z)) return true;
        for (kr.ishs.raibit.ishsMinecraftRpg.skill.SafeZone zone : safeZones) {
            if (zone.contains(world, x, y, z)) return true;
        }
        return false;
    }

    /** 스킬 안전 구역 안인지 (Location 버전) */
    public static boolean isSafeZone(Location loc) {
        if (loc == null) return false;
        return isSafeZone(loc.getWorld() == null ? null : loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ());
    }

    /**
     * config.yml 글에서 border: 아래의 enabled 줄만 true/false 로 바꿔 돌려준다. (주석을 지키려고 줄 단위로 고친다)
     * border.enabled 줄을 찾지 못하면 null.
     */
    public static String withBorderEnabled(String text, boolean enabled) {
        String[] lines = text.split("\n", -1);
        boolean inBorder = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].endsWith("\r") ? lines[i].substring(0, lines[i].length() - 1) : lines[i];
            if (line.matches("^border:\\s*(#.*)?$")) {
                inBorder = true;
            } else if (!line.isEmpty() && !line.startsWith(" ") && !line.startsWith("#")) {
                inBorder = false; // 다른 최상위 항목
            } else if (inBorder && line.matches("^\\s+enabled:\\s*(true|false)\\s*(#.*)?$")) {
                String cr = lines[i].endsWith("\r") ? "\r" : "";
                lines[i] = line.replaceFirst("(enabled:\\s*)(true|false)", "$1" + enabled) + cr;
                return String.join("\n", lines);
            }
        }
        return null;
    }

    /** 게임모드 이름(SURVIVAL, ADVENTURE, CREATIVE, SPECTATOR)을 읽고, 잘못되면 기본값을 쓴다 */
    private static org.bukkit.GameMode gameMode(String name, org.bukkit.GameMode fallback) {
        if (name == null || name.isBlank()) return fallback;
        try {
            return org.bukkit.GameMode.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    /** 리로스쿨 인증 대기소 위치 */
    public static Location authLocation(World world) {
        return new Location(world, authX, authY, authZ);
    }

    /** 최초 스폰 위치 */
    public static Location firstSpawnLocation(World world) {
        return new Location(world, spawnX, spawnY, spawnZ);
    }
}
