package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.auth.RiroLoginResult.Status;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 리로스쿨 로그인 응답을 원인별로 구분하는지 확인한다. (실제 서버에 접속하지 않는다) */
class RiroLoginClassifyTest {

    /** 실제로 서버 로그에 남았던 차단 페이지의 핵심 부분 */
    private static final String BLOCK_PAGE = """
            <!doctype html>
            <html lang="ko"><head><style>.error_wrap .error_code .num{font-size:56px;}</style></head>
            <body class="error_wrap"><div class="error_box">
            <div class="error_code"><span class="num">403</span><span class="txt">ERROR</span></div>
            <h1 class="error_title">요청하신 페이지에 접근할 수 없습니다.</h1>
            <p class="error_desc">현재 사용 중인 네트워크가 <strong>해외 IP</strong> 또는 <strong>VPN사용 환경</strong>,<br>
            혹은 <strong>보안상 위험으로 분류된 IP</strong>로 확인되어<br>
            <strong>리로스쿨 서비스 접속이 제한되었습니다.</strong></p>
            </div></body></html>
            """;

    @Test
    void successCode() {
        assertEquals(Status.SUCCESS,
                RiroSchoolAuth.classifyLoginResponse(200, "{\"code\":\"000\",\"token\":\"abc\"}"));
    }

    @Test
    void wrongPasswordCode() {
        assertEquals(Status.BAD_CREDENTIALS,
                RiroSchoolAuth.classifyLoginResponse(200, "{\"code\":\"902\",\"msg\":\"x\"}"));
        assertEquals(Status.BAD_CREDENTIALS,
                RiroSchoolAuth.classifyLoginResponse(200, " {\"code\": 902}\n"));
    }

    @Test
    void vpnBlockPageIsNotAPasswordError() {
        assertEquals(Status.NETWORK_BLOCKED, RiroSchoolAuth.classifyLoginResponse(403, BLOCK_PAGE));
        // 상태 코드가 200 으로 오더라도 차단 안내 문구로 구분한다
        assertEquals(Status.NETWORK_BLOCKED, RiroSchoolAuth.classifyLoginResponse(200, BLOCK_PAGE));
    }

    @Test
    void http403WithOtherHtmlIsBlocked() {
        assertEquals(Status.NETWORK_BLOCKED,
                RiroSchoolAuth.classifyLoginResponse(403, "<html><body>Forbidden</body></html>"));
    }

    @Test
    void unexpectedResponses() {
        assertEquals(Status.UNEXPECTED_RESPONSE,
                RiroSchoolAuth.classifyLoginResponse(200, "<html><body>점검 중입니다</body></html>"));
        assertEquals(Status.UNEXPECTED_RESPONSE, RiroSchoolAuth.classifyLoginResponse(200, ""));
        assertEquals(Status.UNEXPECTED_RESPONSE, RiroSchoolAuth.classifyLoginResponse(200, null));
        assertEquals(Status.UNEXPECTED_RESPONSE, RiroSchoolAuth.classifyLoginResponse(500, "Internal Server Error"));
        // 코드가 없는 JSON 은 로그인 API 의 답으로 보지 않는다
        assertEquals(Status.UNEXPECTED_RESPONSE, RiroSchoolAuth.classifyLoginResponse(200, "{\"msg\":\"x\"}"));
    }

    @Test
    void otherRejectionCodesFromTheLoginApiCountAsWrongCredentials() {
        // 아이디 오타는 902 가 아닌 코드로 거절된다 (실제 서버에서 확인)
        assertEquals(Status.BAD_CREDENTIALS,
                RiroSchoolAuth.classifyLoginResponse(200, "{\"code\":\"777\"}"));
    }

    @Test
    void htmlThatMentionsACodeIsNotTreatedAsJson() {
        String html = "<html><script>var x = {\"code\":\"902\"};</script></html>";
        assertEquals(Status.UNEXPECTED_RESPONSE, RiroSchoolAuth.classifyLoginResponse(200, html));
    }

    @Test
    void onlyWrongCredentialsCountAsAFailedAttempt() {
        assertTrue(RiroLoginResult.failure(Status.BAD_CREDENTIALS).countsAsFailedAttempt());
        assertFalse(RiroLoginResult.failure(Status.NETWORK_BLOCKED).countsAsFailedAttempt());
        assertFalse(RiroLoginResult.failure(Status.UNEXPECTED_RESPONSE).countsAsFailedAttempt());
        assertFalse(RiroLoginResult.failure(Status.CONNECTION_FAILED).countsAsFailedAttempt());
    }

    @Test
    void gsonJsonFieldExtractionHandlesStringsNumbersAndRejectsInvalidJson() {
        assertEquals("abc\"def", RiroSchoolAuth.extractJsonField("{\"token\":\"abc\\\"def\"}", "token"));
        assertEquals("902", RiroSchoolAuth.extractJsonField("{\"code\":902}", "code"));
        assertEquals(null, RiroSchoolAuth.extractJsonField("{\"code\":\"\"}", "code"));
        assertEquals(null, RiroSchoolAuth.extractJsonField("[{\"code\":\"000\"}]", "code"));
        assertEquals(null, RiroSchoolAuth.extractJsonField("{invalid json", "code"));
    }
}
