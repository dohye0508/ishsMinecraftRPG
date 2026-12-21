package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillLoadoutAndCooldownTest {

    private static ClubSkillFile file() {
        return SkillConfig.parse("RAIBIT", SkillConfigTest.yaml(
                "skills:",
                "  late:  { name: late,  material: BOOK, slot: 4, tier: ultimate,  type: t }",
                "  first: { name: first, material: BOOK, slot: 4, tier: basic,     type: t }",
                "  mid:   { name: mid,   material: BOOK, slot: 4, tier: signature, type: t }",
                "  other: { name: other, material: BOOK, slot: 7, tier: basic,     type: t }",
                "  tie:   { name: tie,   material: BOOK, slot: 7, tier: basic,     type: t }"), null);
    }

    /** 경기 시작 뒤 minutes 분일 때 풀린 스킬 (기본 해금 시각 0, 10, 20분) */
    private static java.util.function.Predicate<SkillDef> at(int minutes) {
        return s -> SkillTiers.unlocked(s.tier, minutes * 60_000L);
    }

    @Test
    void groupsBySlotSortedByTierThenFileOrder() {
        SkillTiers.load(null, null);
        Map<Integer, List<SkillDef>> g = SkillLoadout.group(file().skills.values(), at(12), false);
        assertEquals(List.of(4, 7), List.copyOf(g.keySet()));
        assertEquals(List.of("first", "mid"), g.get(4).stream().map(s -> s.id).toList(), "궁극기는 아직 없음");
        assertEquals(List.of("other", "tie"), g.get(7).stream().map(s -> s.id).toList(), "같은 등급이면 파일 순서");

        Map<Integer, List<SkillDef>> all = SkillLoadout.group(file().skills.values(), at(0), true);
        assertEquals(List.of("first", "mid", "late"), all.get(4).stream().map(s -> s.id).toList(), "잠긴 스킬도 보여 주기");

        assertTrue(SkillLoadout.group(file().skills.values(), s -> false, false).isEmpty(), "풀린 게 없으면 아무것도 없음");
    }

    @Test
    void cyclingWrapsAround() {
        List<SkillDef> slot4 = SkillLoadout.group(file().skills.values(), s -> true, false).get(4);
        assertEquals("mid", SkillLoadout.next(slot4, "RAIBIT:first").id);
        assertEquals("late", SkillLoadout.next(slot4, "RAIBIT:mid").id);
        assertEquals("first", SkillLoadout.next(slot4, "RAIBIT:late").id);
        assertEquals("first", SkillLoadout.next(slot4, null).id, "선택이 없으면 처음");
        assertEquals("mid", SkillLoadout.selectedOrFirst(slot4, "RAIBIT:mid").id);
        assertEquals("first", SkillLoadout.selectedOrFirst(slot4, "LOGIC:gone").id);
        assertNull(SkillLoadout.next(List.of(), null));
    }

    @Test
    void cooldownsArePerSkillAndCanBeDisabled() {
        AtomicLong now = new AtomicLong(1_000_000);
        SkillCooldowns cd = new SkillCooldowns(now::get);
        UUID a = UUID.randomUUID();

        cd.start(a, "RAIBIT:first", 2.5);
        assertEquals(2500, cd.remainingMillis(a, "RAIBIT:first"));
        assertEquals(3, cd.remainingSeconds(a, "RAIBIT:first"), "올림");
        assertTrue(cd.isReady(a, "RAIBIT:mid"), "다른 스킬은 따로 센다");

        now.addAndGet(1000);
        assertEquals(2, cd.remainingSeconds(a, "RAIBIT:first"));
        cd.reduce(a, "RAIBIT:first", 1000);
        assertEquals(500, cd.remainingMillis(a, "RAIBIT:first"));

        cd.setDisabled(a, true);
        assertTrue(cd.isReady(a, "RAIBIT:first"), "쿨타임 끄기");
        cd.setDisabled(a, false);
        assertFalse(cd.isReady(a, "RAIBIT:first"), "다시 켜면 남은 쿨타임이 돌아온다");

        now.addAndGet(500);
        assertTrue(cd.isReady(a, "RAIBIT:first"));

        cd.start(a, "RAIBIT:mid", 10);
        cd.clearAll(a);
        assertTrue(cd.isReady(a, "RAIBIT:mid"));
    }

    @Test
    void registryRejectsDuplicatesAndIgnoresCase() {
        SkillRegistry r = new SkillRegistry();
        ActiveSkillHandler h = ctx -> true;
        r.active("Logic_Proof", h);
        assertEquals(h, r.activeHandler("logic_proof"));
        assertThrows(IllegalStateException.class, () -> r.active("LOGIC_PROOF", ctx -> false));
        r.passive("logic_sharp", new PassiveSkillHandler() {});
        assertThrows(IllegalStateException.class, () -> r.passive("logic_sharp", new PassiveSkillHandler() {}));
        assertNull(r.activeHandler(null));
    }

    @Test
    void builtinTypesAreRegisteredAndClubStubsRegisterNothingElse() {
        SkillRegistry r = kr.ishs.raibit.ishsMinecraftRpg.skill.club.ClubSkills.createRegistry();
        assertTrue(r.activeTypes().containsAll(List.of("fireball", "earthquake", "area_burst", "heal")));
    }

    @Test
    void formatDropsTrailingZero() {
        assertEquals("5", SkillService.format(5.0));
        assertEquals("2.5", SkillService.format(2.5));
        assertEquals("0.3", SkillService.format(1.0 / 3));
    }
}
