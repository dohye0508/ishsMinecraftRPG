package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WildSupplyTest {
    private static final Logger QUIET = Logger.getLogger("test-wild-supply");

    @AfterEach
    void restore() {
        GameplayConfig.load(TestSupport.plugin("gameplay.yml"), QUIET);
    }

    @Test
    void cowsAreSharedOutByWeight() {
        Map<EntityType, Integer> mix = Map.of(EntityType.COW, 1, EntityType.PIG, 2, EntityType.CHICKEN, 1);
        Map<EntityType, Integer> seen = new EnumMap<>(EntityType.class);
        Random random = new Random(7);
        for (int i = 0; i < 40_000; i++)
            seen.merge(WildSupply.pick(new UUID(random.nextLong(), random.nextLong()), mix), 1, Integer::sum);
        assertEquals(.25, seen.get(EntityType.COW) / 40_000., .02);
        assertEquals(.50, seen.get(EntityType.PIG) / 40_000., .02);
        assertEquals(.25, seen.get(EntityType.CHICKEN) / 40_000., .02);
    }

    @Test
    void theSameCowIsAlwaysAnsweredTheSame() {
        Map<EntityType, Integer> mix = Map.of(EntityType.COW, 1, EntityType.PIG, 1);
        UUID cow = new UUID(11, 42);
        EntityType first = WildSupply.pick(cow, mix);
        for (int i = 0; i < 20; i++) assertEquals(first, WildSupply.pick(cow, mix));
        assertEquals(EntityType.COW, WildSupply.pick(cow, Map.of()));
        assertEquals(EntityType.COW, WildSupply.pick(cow, Map.of(EntityType.COW, 1)));
    }

    @Test
    void wrongAnimalNamesAreReportedAndSkipped() {
        List<String> warnings = new ArrayList<>();
        Logger log = Logger.getLogger("test-wild-supply-warnings");
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { warnings.add(r.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        YamlConfiguration cfg = TestSupport.plugin("gameplay.yml");
        cfg.set("wild.cow-mix", null);
        cfg.set("wild.cow-mix.PIG", 1);
        cfg.set("wild.cow-mix.ZOMBIE", 1);
        cfg.set("wild.cow-mix.PIGG", 1);
        cfg.set("wild.cow-mix.CHICKEN", 0);
        GameplayConfig.load(cfg, log);
        assertEquals(Map.of(EntityType.PIG, 1), GameplayConfig.WILD_COW_MIX);
        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.stream().allMatch(w -> w.contains("cow-mix")));
    }
}
