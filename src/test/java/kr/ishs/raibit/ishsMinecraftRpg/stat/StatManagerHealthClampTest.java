package kr.ishs.raibit.ishsMinecraftRpg.stat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatManagerHealthClampTest {

    @Test
    void clampsHealthBarWithinVanillaBoundsAndHandlesInvalidValues() {
        assertEquals(10.0, StatManager.scaledHealth(50.0, 100.0), 1e-9);
        assertEquals(20.0, StatManager.scaledHealth(150.0, 100.0), 1e-9);
        assertEquals(1.0, StatManager.scaledHealth(0.0, 100.0), 1e-9);
        assertEquals(1.0, StatManager.scaledHealth(-25.0, 100.0), 1e-9);
        assertEquals(20.0, StatManager.scaledHealth(50.0, 0.0), 1e-9);
        assertEquals(20.0, StatManager.scaledHealth(50.0, -10.0), 1e-9);
        assertEquals(20.0, StatManager.scaledHealth(Double.NaN, 100.0), 1e-9);
        assertEquals(20.0, StatManager.scaledHealth(50.0, Double.POSITIVE_INFINITY), 1e-9);
    }
}
