package kr.ishs.raibit.ishsMinecraftRpg.auth;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 리로스쿨의 로그아웃 응답은 쿠키를 지우라고 "이름=deleted; Max-Age=0" 을 보낸다.
 * 이것을 진짜 쿠키로 되돌려 보내면 로그인 API 가 JSON 대신 오류 페이지로 답해 아무도 인증하지 못한다.
 */
class RiroCookieTest {

    @Test
    void cookiesDeletedByLogoutAreNotSentBack() {
        Map<String, String> cookies = new HashMap<>();
        RiroSchoolAuth.mergeCookies(List.of(
                "PHPSESSID=abc123; path=/; HttpOnly",
                "cookie_club=index; secure; HttpOnly; SameSite=Lax",
                "cookie_token=deleted; expires=Thu, 01 Jan 1970 00:00:01 GMT; Max-Age=0; path=/; secure; HttpOnly",
                "login_chk=deleted; expires=Thu, 01 Jan 1970 00:00:01 GMT; Max-Age=0; path=/; secure; HttpOnly",
                "ajaxcall=login_check; expires=Tue, 29 Dec 2026 10:09:08 GMT; Max-Age=10; path=/; SameSite=Lax"), cookies);
        assertEquals(Map.of("PHPSESSID", "abc123", "cookie_club", "index", "ajaxcall", "login_check"), cookies);
    }

    @Test
    void deletingACookieRemovesTheEarlierValue() {
        Map<String, String> cookies = new HashMap<>(Map.of("temp", "old", "PHPSESSID", "abc123"));
        RiroSchoolAuth.mergeCookies(List.of("temp=; Max-Age=0; path=/", "PHPSESSID=new=456; path=/"), cookies);
        assertEquals(Map.of("PHPSESSID", "new=456"), cookies);
    }

    @Test
    void responseWithoutCookiesKeepsTheCurrentOnes() {
        Map<String, String> cookies = new HashMap<>(Map.of("PHPSESSID", "abc123"));
        RiroSchoolAuth.mergeCookies(null, cookies);
        assertEquals(Map.of("PHPSESSID", "abc123"), cookies);
    }
}
