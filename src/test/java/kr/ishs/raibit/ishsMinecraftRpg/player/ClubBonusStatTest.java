package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClubBonusStatTest {

    @BeforeAll
    static void loadConfigs() {
        Logger log = Logger.getLogger("test-club-bonus");
        GameplayConfig.load(TestSupport.plugin("gameplay.yml"), log);
        ClubConfig.load(TestSupport.plugin("clubs.yml"), log);
    }

    @Test
    void repeatedJoinAndLeaveNeverStacksBaseStats() {
        PlayerData data = new PlayerData(UUID.randomUUID());
        int baseIntel = data.getIntel();
        int baseHp = data.getHpStat();
        int bonusIntel = ClubConfig.get("LOGIC").bonus.get("intel");
        int bonusHp = ClubConfig.get("LOGIC").bonus.getOrDefault("hp", 0);

        for (int i = 0; i < 5; i++) {
            data.setClub("LOGIC");
            assertEquals(baseIntel, data.getIntel());
            assertEquals(baseHp, data.getHpStat());
            assertEquals(baseIntel + bonusIntel, data.getEffectiveIntel());
            assertEquals(baseHp + bonusHp, data.getEffectiveHpStat());

            data.setClub(null);
            assertEquals(baseIntel, data.getEffectiveIntel());
            assertEquals(baseHp, data.getEffectiveHpStat());
        }
    }

    @Test
    void switchingClubsReplacesBonusCleanly() {
        PlayerData data = new PlayerData(UUID.randomUUID());
        int baseStr = data.getStr();
        int baseIntel = data.getIntel();

        data.setClub("LOGIC");
        assertEquals(baseIntel + ClubConfig.get("LOGIC").bonus.get("intel"), data.getEffectiveIntel());
        assertEquals(baseStr + ClubConfig.get("LOGIC").bonus.getOrDefault("str", 0), data.getEffectiveStr());

        data.setClub("WIN");
        assertEquals(baseIntel + ClubConfig.get("WIN").bonus.getOrDefault("intel", 0), data.getEffectiveIntel());
        assertEquals(baseStr + ClubConfig.get("WIN").bonus.get("str"), data.getEffectiveStr());
    }

    /** 예전 저장 파일의 스탯에는 가입 보너스가 이미 들어 있다. 한 번만 빼고, 그 뒤로는 그대로 둔다. */
    @Test
    void theBonusInAnOldSaveIsNotAddedTwice() {
        PlayerData fresh = new PlayerData(UUID.randomUUID());
        fresh.setClub("WIN");
        var old = new org.bukkit.configuration.file.YamlConfiguration();
        old.set("club", "WIN");
        old.set("stats.str", fresh.getEffectiveStr() + 3); // 스탯 포인트로 3을 올렸다
        old.set("stats.dex", fresh.getDex()); // 보너스를 받지 않고 소속만 바뀐 경우
        PlayerData data = new PlayerData(UUID.randomUUID());
        data.loadFromYaml(old);
        assertEquals(fresh.getEffectiveStr() + 3, data.getEffectiveStr());
        assertEquals(fresh.getDex(), data.getDex());

        var saved = new org.bukkit.configuration.file.YamlConfiguration();
        data.saveToYaml(saved);
        PlayerData again = new PlayerData(UUID.randomUUID());
        again.loadFromYaml(saved);
        assertEquals(data.getEffectiveStr(), again.getEffectiveStr());
        assertEquals(data.getDex(), again.getDex());
    }
}
