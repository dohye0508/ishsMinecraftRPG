package kr.ishs.raibit.ishsMinecraftRpg.task;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tab 목록 이름에 소속이 나오는지 실제 설정 파일로 확인한다. */
class TabNameTest {

    @BeforeEach
    void setUp() {
        Logger log = Logger.getLogger("test-tab");
        Messages.load(TestSupport.plugin("messages.yml"), log);
        ClubConfig.load(TestSupport.plugin("clubs.yml"), log);
    }

    @Test
    void showsClubBeforeTheName() {
        assertEquals("§7[§cWIN§7] §fSteve", RpgUpdateTask.tabName("Steve", true, "WIN"));
        assertEquals("[동아리 없음] Steve", RpgUpdateTask.tabName("Steve", true, null).replaceAll("§.", ""));
        assertEquals("[선생님] Alex", RpgUpdateTask.tabName("Alex", false, "WIN").replaceAll("§.", ""));
    }
}
