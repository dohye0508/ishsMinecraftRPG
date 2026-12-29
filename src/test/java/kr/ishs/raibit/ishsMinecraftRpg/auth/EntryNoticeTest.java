package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** 입장/퇴장 알림에 학번과 동아리가 나오고 실명은 나오지 않는지 실제 설정 파일로 확인한다. */
class EntryNoticeTest {

    private static final PlayerAuthData STUDENT = new PlayerAuthData("Steve", "홍길동", "30412", "31", true);
    private static final PlayerAuthData TEACHER = new PlayerAuthData("Alex", "김교사", "교사", "-", false);

    @BeforeEach
    void setUp() {
        Logger log = Logger.getLogger("test-entry");
        Messages.load(TestSupport.plugin("messages.yml"), log);
        ClubConfig.load(TestSupport.plugin("clubs.yml"), log);
    }

    private static String plain(boolean join, PlayerAuthData data, String club) {
        return AuthManager.entryText(join, data, data.getPlayerName(), club).replaceAll("§.", "");
    }

    @Test
    void studentNoticeShowsIdAndClub() {
        assertEquals("[+] Steve (30412 / LOTTOL) 님이 접속했습니다.", plain(true, STUDENT, "LOTTOL"));
        assertEquals("[-] Steve (30412 / WIN) 님이 퇴장했습니다.", plain(false, STUDENT, "WIN"));
    }

    @Test
    void studentWithoutClub() {
        assertEquals("[+] Steve (30412 / 동아리 없음) 님이 접속했습니다.", plain(true, STUDENT, null));
    }

    @Test
    void realNameStaysHidden() {
        assertFalse(plain(true, STUDENT, "WIN").contains("홍길동"));
        assertEquals("[+] Alex (선생님) 님이 접속했습니다.", plain(true, TEACHER, "WIN"));
    }
}
