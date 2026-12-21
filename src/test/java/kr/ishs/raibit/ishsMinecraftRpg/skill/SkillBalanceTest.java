package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalMatch;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 축제 동아리 6개의 스킬 수치가 킬 속도 규칙과 등급 순서를 지키는지 검사한다 (docs/SKILL_LIST.md 의 "밸런스 기준").
 *
 * <p>평균 체력 계산 (gameplay.yml, clubs.yml 에서 읽음): 최대 HP = max-hp.base + 체력 스탯 x per-point.
 * 축제 참가자의 체력 스탯 = 시작 값 + 동아리 가입 보너스 + 자유 포인트 중 체력에 쓴 것. 지금 레벨업 포인트 공식은
 * 0 이하라(gameplay.yml 주석) 자유 포인트는 처음 받는 starting-points(5) 뿐이고, 다섯 스탯에 고르게 나눈다고 보고
 * 체력에 1 을 쓴다고 본다. 가장 약한 사람은 체력 보너스가 없는 동아리에서 자유 포인트를 체력에 쓰지 않은 사람이다.</p>
 */
class SkillBalanceTest {

    /** 자유 포인트 중 체력에 쓴다고 보는 양 (starting-points 5 를 다섯 스탯에 고르게) */
    private static final int FREE_HP_POINTS = 1;
    private static final Set<String> HARMFUL = Set.of("SLOWNESS", "WEAKNESS", "BLINDNESS", "POISON", "WITHER",
            "MINING_FATIGUE", "GLOWING", "NAUSEA", "HUNGER", "DARKNESS", "LEVITATION", "UNLUCK");

    private static final YamlConfiguration GAMEPLAY = TestSupport.plugin("gameplay.yml");
    private static final YamlConfiguration CLUBS = TestSupport.plugin("clubs.yml");

    static double maxHp(int hpStat) {
        return GAMEPLAY.getDouble("stats.max-hp.base") + GAMEPLAY.getDouble("stats.max-hp.per-point") * hpStat;
    }

    static int bonus(String club, String stat) {
        return CLUBS.getInt("clubs." + club + ".bonus." + stat, 0);
    }

    static int starting(String stat) {
        return GAMEPLAY.getInt("stats.attributes." + stat + ".starting");
    }

    /** 축제 참가자의 평균 최대 HP (여섯 동아리 평균) */
    static double averageHp() {
        double sum = 0;
        for (String club : FestivalMatch.TEAMS) sum += maxHp(starting("hp") + bonus(club, "hp") + FREE_HP_POINTS);
        return sum / FestivalMatch.TEAMS.size();
    }

    /** 가장 약한 참가자의 최대 HP (체력 보너스가 가장 적은 동아리, 자유 포인트 없음) */
    static double minimumHp() {
        int least = Integer.MAX_VALUE;
        for (String club : FestivalMatch.TEAMS) least = Math.min(least, bonus(club, "hp"));
        return maxHp(starting("hp") + least);
    }

    /** 가장 적은 최대 마나 (지능 보너스가 가장 적은 동아리, 자유 포인트 없음) */
    static double minimumMp() {
        int least = Integer.MAX_VALUE;
        for (String club : FestivalMatch.TEAMS) least = Math.min(least, bonus(club, "intel"));
        return GAMEPLAY.getDouble("stats.max-mp.base") + GAMEPLAY.getDouble("stats.max-mp.per-point") * (starting("intel") + least);
    }

    /** 독/시듦 효과가 지속시간 동안 주는 피해 (마인크래프트: 독 25틱, 시듦 40틱마다 1, 단계가 오를수록 간격 절반) */
    static double dot(String effect, double seconds, int level) {
        int base = switch (effect) {
            case "POISON" -> 25;
            case "WITHER" -> 40;
            default -> 0;
        };
        if (base == 0) return 0;
        int interval = Math.max(1, base >> Math.max(0, level - 1));
        return Math.floor(seconds * 20 / interval);
    }

    /** 한 번 쓴 스킬이 한 사람에게 줄 수 있는 피해 최대치: damage-cap + 독/시듦 */
    static double worstCase(SkillDef s) {
        double total = s.damageCap;
        for (HitEffect e : s.hitEffects) total += dot(e.effect(), e.seconds(), e.level());
        SkillParams enemy = s.params.sub("enemy-effects");
        double seconds = s.params.getDouble("enemy-effect-seconds", 0);
        for (String key : enemy.keys()) {
            total += dot(enemy.sub(key).getString("type", "").toUpperCase(), seconds, enemy.sub(key).getInt("level", 1));
        }
        return total;
    }

    private static ClubSkillFile load(String club) {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse(club, TestSupport.plugin(SkillConfig.pathFor(club)), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), club + ": " + warnings);
        return f;
    }

    @Test
    void hpModelMatchesTheDocumentedNumbers() {
        // docs/SKILL_LIST.md 의 표와 같은 값 (gameplay.yml, clubs.yml 을 바꾸면 문서와 스킬 수치도 다시 보세요)
        assertEquals(205, averageHp(), 1e-9);
        assertEquals(115, minimumHp(), 1e-9);
        assertEquals(60, minimumMp(), 1e-9);
    }

    @Test
    void everyFestivalClubHasOneSkillPerTierOnNumberKeysSixToEight() {
        Map<SkillTier, Integer> slot = new EnumMap<>(Map.of(SkillTier.BASIC, 5, SkillTier.SIGNATURE, 6, SkillTier.ULTIMATE, 7));
        for (String club : FestivalMatch.TEAMS) {
            ClubSkillFile f = load(club);
            assertFalse(f.staffKit, club);
            assertEquals(3, f.skills.size(), club + " 스킬은 3개");
            Map<SkillTier, SkillDef> byTier = new EnumMap<>(SkillTier.class);
            for (SkillDef s : f.skills.values()) {
                assertNotNull(s.tier, s.key() + " tier");
                assertTrue(byTier.put(s.tier, s) == null, club + " 에 " + s.tier + " 가 둘");
                assertEquals(slot.get(s.tier), s.slot, s.key() + " 칸 (숫자키 6·7·8 = slot 5·6·7)");
            }
        }
    }

    @Test
    void tierHierarchyIsClearInManaAndCooldown() {
        double mp = minimumMp();
        for (String club : FestivalMatch.TEAMS) {
            Map<SkillTier, SkillDef> t = byTier(load(club));
            SkillDef b = t.get(SkillTier.BASIC), s = t.get(SkillTier.SIGNATURE), u = t.get(SkillTier.ULTIMATE);
            assertTrue(b.mana < s.mana && s.mana < u.mana, club + " 마나: 기본기 < 특수기 < 궁극기");
            assertTrue(b.cooldown < s.cooldown && s.cooldown < u.cooldown, club + " 쿨타임: 기본기 < 특수기 < 궁극기");
            assertTrue(u.cooldown >= 45, club + " 궁극기 쿨타임은 45초 이상");
            for (SkillDef d : t.values()) assertTrue(d.mana <= mp, d.key() + " 마나 " + d.mana + " 는 가장 적은 최대 마나 " + mp + " 이하");
        }
    }

    @Test
    void noSingleSkillKillsAFullHealthPlayerAndTiersFollowTheKillSpeedBands() {
        double avg = averageHp(), min = minimumHp();
        for (String club : FestivalMatch.TEAMS) {
            Map<SkillTier, SkillDef> t = byTier(load(club));
            for (SkillDef s : t.values()) {
                double worst = worstCase(s);
                assertTrue(worst < min, s.key() + " 한 번 최대 " + worst + " 는 가장 약한 사람의 체력 " + min + " 보다 작아야 한다");
                if (s.damageCap <= 0) continue;
                double pct = worst / avg;
                switch (s.tier) {
                    case BASIC -> assertTrue(pct >= 0.10 && pct <= 0.15, s.key() + " 기본기 " + pct * 100 + "% (10~15%)");
                    case SIGNATURE -> assertTrue(pct > 0.15 && pct < 0.35, s.key() + " 특수기 " + pct * 100 + "% (15~35% 사이)");
                    case ULTIMATE -> assertTrue(pct >= 0.35 && pct <= 0.40, s.key() + " 궁극기 " + pct * 100 + "% (35~40%)");
                }
            }
            // 피해 스킬끼리 등급이 높을수록 세다
            double prev = 0;
            for (SkillTier tier : SkillTier.values()) {
                SkillDef s = t.get(tier);
                if (s.damageCap <= 0) continue;
                assertTrue(s.damageCap > prev, s.key() + " 의 damage-cap 이 아래 등급보다 커야 한다");
                prev = s.damageCap;
            }
        }
    }

    @Test
    void perHitDamageNeverExceedsTheCapAndOffensiveSkillsCarryDebuffs() {
        for (String club : FestivalMatch.TEAMS) {
            for (SkillDef s : load(club).skills.values()) {
                if (s.params.has("damage")) {
                    assertTrue(s.damageCap > 0, s.key() + " 는 피해를 주므로 damage-cap 이 필요");
                    SkillParams d = s.params.sub("damage");
                    double max = Math.max(d.getDouble("base", 0), d.getDouble("max", 0));
                    assertTrue(max <= s.damageCap, s.key() + " 한 번 피해 최대 " + max + " 가 damage-cap " + s.damageCap + " 보다 크다");
                    assertTrue(d.has("max") || d.getDouble("per-stat", 0) == 0, s.key() + " 스탯 비례 피해에는 max 가 필요");
                }
                if (s.damageCap > 0) {
                    assertFalse(s.hitEffects.isEmpty(), s.key() + " 공격 스킬은 해로운 효과(hit-effects)를 함께 건다");
                }
                for (HitEffect e : s.hitEffects) {
                    assertTrue(HARMFUL.contains(e.effect()), s.key() + " hit-effects 의 '" + e.effect() + "' 은 해로운 효과 이름이 아닙니다");
                    assertTrue(e.seconds() > 0 && e.seconds() <= 10, s.key() + " " + e.effect() + " 지속시간 0~10초");
                    assertTrue(e.level() >= 1 && e.level() <= 2, s.key() + " " + e.effect() + " 단계 I~II");
                }
            }
        }
    }

    @Test
    void eachFestivalClubHasExactlyOneBaseDamageSkillWithinTheFestivalCap() {
        YamlConfiguration festival = TestSupport.plugin("festival.yml");
        int maxPerHit = festival.getInt("skill-base-damage.max-per-hit");
        for (String club : FestivalMatch.TEAMS) {
            List<SkillDef> siege = new ArrayList<>();
            for (SkillDef s : load(club).skills.values()) if (s.params.has("base-damage")) siege.add(s);
            assertEquals(1, siege.size(), club + " 는 거점 피해 스킬이 정확히 하나 (공평하게)");
            SkillParams b = siege.get(0).params.sub("base-damage");
            int amount = b.getInt("amount", 0);
            assertTrue(amount > 0 && amount <= maxPerHit, siege.get(0).key() + " base-damage.amount " + amount + " (1~" + maxPerHit + ")");
            double radius = b.getDouble("radius", 0);
            assertTrue(radius > 0 && radius <= 10, siege.get(0).key() + " base-damage.radius " + radius);
            assertFalse(siege.get(0).tier == SkillTier.BASIC, siege.get(0).key() + " 거점 피해는 특수기/궁극기만");
        }
    }

    @Test
    void staffKitIsRaibitAndHasNoTiers() {
        ClubSkillFile raibit = load("RAIBIT");
        assertTrue(raibit.staffKit);
        assertEquals(9, raibit.skills.size());
        for (SkillDef s : raibit.skills.values()) assertTrue(s.tier == null, s.key() + " 스태프 키트는 해금 시간 없음");
        assertFalse(FestivalMatch.TEAMS.contains("RAIBIT"), "RAIBIT 은 축제 팀이 아니다");
    }

    private static Map<SkillTier, SkillDef> byTier(ClubSkillFile f) {
        Map<SkillTier, SkillDef> m = new EnumMap<>(SkillTier.class);
        for (SkillDef s : f.skills.values()) m.put(s.tier, s);
        assertEquals(3, m.size(), f.file);
        return m;
    }
}
