package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.bedrock.ClientType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RememberedLoginTest {
    private final UUID id = UUID.randomUUID();
    private final PlayerAuthData student = new PlayerAuthData("old", "학생", "30412", "30", true);

    @Test
    void rejoinUsesCurrentMinecraftNameAndPreservesSchoolProfile() {
        var account = RememberedLogin.forAccount(true, true, id, ClientType.JAVA, null);
        var saved = account.encode(student);
        var returning = RememberedLogin.forAccount(true, true, id, ClientType.JAVA, null);
        var profile = returning.restore(saved, "new");
        assertEquals("new", profile.getPlayerName());
        assertEquals("학생", profile.getRealName());
        assertEquals("30412", profile.getStudentId());
        assertEquals("30", profile.getGeneration());
        assertTrue(profile.isStudent());

        var teacher = new PlayerAuthData("old", "선생님", "교사", "-", false);
        assertFalse(returning.restore(account.encode(teacher), "new").isStudent());
    }

    @Test
    void requiresSameAccountEditionAndEducationTenant() {
        var account = RememberedLogin.forAccount(true, true, id, ClientType.EDUCATION, "school");
        var saved = account.encode(student);
        assertNotNull(account.restore(saved, "old"));
        assertNull(RememberedLogin.forAccount(true, true, UUID.randomUUID(), ClientType.EDUCATION, "school")
                .restore(saved, "old"));
        assertNull(RememberedLogin.forAccount(true, true, id, ClientType.EDUCATION, "other")
                .restore(saved, "old"));
        var bedrock = RememberedLogin.forAccount(true, true, id, ClientType.BEDROCK, null);
        assertNull(RememberedLogin.forAccount(true, true, id, ClientType.JAVA, null)
                .restore(bedrock.encode(student), "old"));
    }

    @Test
    void disabledOrUnverifiedAccountsCannotRememberLogin() {
        assertNull(RememberedLogin.forAccount(false, true, id, ClientType.JAVA, null));
        assertNull(RememberedLogin.forAccount(true, false, id, ClientType.JAVA, null));
        assertNull(RememberedLogin.forAccount(true, true, id, ClientType.EDUCATION, null));
    }

    @Test
    void missingOrInvalidProfileRequiresNewLogin() {
        var account = RememberedLogin.forAccount(true, true, id, ClientType.JAVA, null);
        assertNull(account.restore(null, "old"));
        assertNull(account.restore(List.of("incomplete"), "old"));
        var invalid = new ArrayList<>(account.encode(student));
        invalid.set(6, "unknown");
        assertNull(account.restore(invalid, "old"));
    }
}
