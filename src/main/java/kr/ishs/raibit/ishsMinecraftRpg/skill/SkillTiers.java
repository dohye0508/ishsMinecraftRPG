package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.configuration.ConfigurationSection;

import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 스킬 등급별 설정 (config.yml 의 skills.tiers): 해금 시각, 이름표, 시전/해금 효과음.
 * 해금 계산은 서버 없이 테스트할 수 있는 순수 계산이다.
 *
 * <p>경기 시간 규칙: 경기가 진행 중이면 경기 시작 뒤 지난 시간으로, 경기가 없거나 끝났으면 0분으로 본다.
 * 그래서 경기가 없을 때는 해금 시각이 0분인 등급(기본기)만 쓸 수 있다. {@code /축제 시간} 은 끝나는 시각만
 * 바꾸므로 해금에는 영향이 없다.</p>
 */
public final class SkillTiers {

    private SkillTiers() {}

    /** 등급 하나의 설정 */
    public record Settings(String label, int unlockMinutes, String castSound, float castVolume, float castPitch,
                           String unlockSound) {}

    private static final Map<SkillTier, Settings> DEFAULTS = new EnumMap<>(Map.of(
            SkillTier.BASIC, new Settings("&7기본기", 0, "ENTITY_EXPERIENCE_ORB_PICKUP", 0.5f, 1.6f, "ENTITY_PLAYER_LEVELUP"),
            SkillTier.SIGNATURE, new Settings("&b특수기", 10, "BLOCK_BEACON_POWER_SELECT", 0.8f, 1.4f, "ENTITY_PLAYER_LEVELUP"),
            SkillTier.ULTIMATE, new Settings("&6&l궁극기", 20, "ENTITY_ENDER_DRAGON_GROWL", 0.6f, 1.2f, "UI_TOAST_CHALLENGE_COMPLETE")));

    private static Map<SkillTier, Settings> current = new EnumMap<>(DEFAULTS);
    /** 궁극기를 쓰면 이 거리(블록) 안의 다른 플레이어에게 경고가 뜬다. 0 이면 경고 없음 */
    private static double ultimateWarningRadius = 24;

    /** config.yml 의 skills 항목을 읽는다. 해금 시각은 기본기 ≤ 특수기 ≤ 궁극기 순이어야 한다 */
    public static void load(ConfigurationSection skills, Logger log) {
        Map<SkillTier, Settings> next = new EnumMap<>(SkillTier.class);
        int previous = 0;
        for (SkillTier tier : SkillTier.values()) {
            Settings d = DEFAULTS.get(tier);
            ConfigurationSection s = skills == null ? null : skills.getConfigurationSection("tiers." + tier.id);
            if (s == null) {
                next.put(tier, d);
                previous = Math.max(previous, d.unlockMinutes());
                continue;
            }
            int minutes = s.getInt("unlock-minutes", d.unlockMinutes());
            if (minutes < 0) {
                warn(log, "[config.yml] skills.tiers." + tier.id + ".unlock-minutes 는 0 이상이어야 합니다. 0 으로 씁니다.");
                minutes = 0;
            }
            if (minutes < previous) {
                warn(log, "[config.yml] skills.tiers." + tier.id + ".unlock-minutes(" + minutes
                        + ") 가 아래 등급보다 빠릅니다. " + previous + " 분으로 씁니다.");
                minutes = previous;
            }
            previous = minutes;
            next.put(tier, new Settings(s.getString("label", d.label()), minutes,
                    s.getString("cast-sound", d.castSound()), (float) s.getDouble("cast-volume", d.castVolume()),
                    (float) s.getDouble("cast-pitch", d.castPitch()), s.getString("unlock-sound", d.unlockSound())));
        }
        current = next;
        ultimateWarningRadius = skills == null ? 24 : Math.max(0, skills.getDouble("ultimate-warning-radius", 24));
    }

    private static void warn(Logger log, String msg) {
        if (log != null) log.warning(msg);
    }

    public static Settings of(SkillTier tier) {
        return current.get(tier);
    }

    public static double ultimateWarningRadius() {
        return ultimateWarningRadius;
    }

    /** 등급이 풀리는 시각 (경기 시작 뒤 밀리초). 등급이 없으면 0 */
    public static long unlockMillis(SkillTier tier) {
        return tier == null ? 0 : current.get(tier).unlockMinutes() * 60_000L;
    }

    /** 경기 시작 뒤 elapsedMillis 가 지났을 때 tier 를 쓸 수 있는지 (tier 가 null 이면 언제나) */
    public static boolean unlocked(SkillTier tier, long elapsedMillis) {
        return elapsedMillis >= unlockMillis(tier);
    }

    /** 해금까지 남은 밀리초 (이미 풀렸으면 0) */
    public static long millisLeft(SkillTier tier, long elapsedMillis) {
        return Math.max(0, unlockMillis(tier) - elapsedMillis);
    }

    /** 풀린 등급 수 (0~3). 바뀌면 핫바를 다시 맞추고 해금을 알린다 */
    public static int stage(long elapsedMillis) {
        int n = 0;
        for (SkillTier tier : SkillTier.values()) if (unlocked(tier, elapsedMillis)) n++;
        return n;
    }

    /** "12:05" 형식 (분:초, 올림) */
    public static String clock(long millis) {
        long s = (Math.max(0, millis) + 999) / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
