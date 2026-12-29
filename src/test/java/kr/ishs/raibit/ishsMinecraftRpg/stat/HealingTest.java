package kr.ishs.raibit.ishsMinecraftRpg.stat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** 피해와 회복은 최대 HP 가 얼마든 화면의 하트와 같은 비율로 움직인다 */
class HealingTest {

    @Test
    void oneHeartIsATenthOfTheMaximumHp() {
        assertEquals(11.5, StatManager.toHp(2, 115), 1e-9);
        assertEquals(34, StatManager.toHp(2, 340), 1e-9);
        assertEquals(115, StatManager.toHp(20, 115), 1e-9);
    }

    @Test
    void aHitOfSixTakesSixHpWhateverTheMaximumIs() {
        for (double max : new double[] {100, 115, 340}) {
            double health = 20 - StatManager.toHearts(6, max);
            assertEquals(max - 6, StatManager.toHp(health, max), 1e-9);
        }
    }
}
