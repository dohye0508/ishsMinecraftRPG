package kr.ishs.raibit.ishsMinecraftRpg.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemCooldownTest {

    @Test
    void showsRemainingSecondsRoundedUp() {
        assertEquals(60, CustomItemListener.remainingSeconds(1_000, 1_000, 60_000));
        assertEquals(60, CustomItemListener.remainingSeconds(1_000, 1_001, 60_000));
        assertEquals(1, CustomItemListener.remainingSeconds(1_000, 60_999, 60_000));
    }

    @Test
    void showsNothingWhenReadyOrWithoutCooldown() {
        assertEquals(0, CustomItemListener.remainingSeconds(1_000, 61_000, 60_000));
        assertEquals(0, CustomItemListener.remainingSeconds(1_000, 1_000, 0));
    }
}
