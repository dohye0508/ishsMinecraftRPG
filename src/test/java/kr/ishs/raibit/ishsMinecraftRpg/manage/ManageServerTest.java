package kr.ishs.raibit.ishsMinecraftRpg.manage;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 관리 포트가 인터넷 쪽 주소에서 열리지 않고, 비밀번호가 저절로 생기는지 */
class ManageServerTest {

    @Test
    void neverOnAPublicAddress() {
        for (String ok : List.of("127.0.0.1", "::1", "192.168.0.10", "10.1.2.3", "172.20.0.1", "100.100.1.2", "fd7a:115c:a1e0::1")) {
            assertTrue(ManageServer.allowed(ok), ok);
        }
        for (String no : List.of("0.0.0.0", "::", "203.0.113.7", "100.128.0.1", "100.63.0.1", "8.8.8.8", "2001:db8::1", "localhost", "example.com", "", "1.2.3")) {
            assertFalse(ManageServer.allowed(no), no);
        }
        assertFalse(ManageServer.allowed(null));
    }

    @Test
    void offUntilSomeoneTurnsItOn() {
        var manage = TestSupport.plugin("config.yml").getConfigurationSection("manage");
        assertFalse(manage.getBoolean("enabled"));
        manage.getStringList("bind").forEach(a -> assertTrue(ManageServer.allowed(a), a));
    }

    @Test
    void tokenIsMadeOnceAndKept(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("state/manage-token.txt");
        String made = ManageServer.loadToken(file);
        assertTrue(made.length() >= 43);
        assertEquals(made, ManageServer.loadToken(file));
        Files.writeString(file, "1234"); // 너무 짧으면 쓰지 않는다
        assertNotEquals("1234", ManageServer.loadToken(file));
    }

    @Test
    void logTail(@TempDir Path dir) throws Exception {
        Path log = dir.resolve("latest.log");
        assertEquals(List.of(), ManageServer.tail(log, 5));
        Files.writeString(log, "가\n나\n다\n");
        assertEquals(List.of("나", "다"), ManageServer.tail(log, 2));
        Files.writeString(log, "줄입니다\n".repeat(50_000));
        assertEquals(200, ManageServer.tail(log, 200).size());
        assertEquals("줄입니다", ManageServer.tail(log, 200).getFirst());
    }

    @Test
    void pageNamesEverySetting() throws Exception {
        String page = Files.readString(Path.of("src/main/resources/manage.html"));
        for (String name : ServerSettings.NAMES) assertTrue(page.contains(name + ":'"), name);
        assertFalse(page.contains("innerHTML")); // 로그와 닉네임을 태그로 읽지 않는다
    }
}
