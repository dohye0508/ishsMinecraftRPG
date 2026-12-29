package kr.ishs.raibit.ishsMinecraftRpg.auth;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * 인천과학고 리로스쿨(iscience.riroschool.kr) 로그인 및 회원 정보 파싱
 *
 * 마이페이지 구조 예시 (더미 데이터):
 *   tr → td.td_title("아이디") + td.input_disabled("00-00000") + ... td.td_title("이름") + td.input_disabled("홍길동")
 *   tr → td.td_title("비밀번호") + td.td_title("학번") + td.input_disabled("10101")
 *
 * 이름 = td_title가 "이름"인 행의 input_disabled 값
 * 학번 = td_title가 "학번"인 행의 input_disabled 값
 */
public class RiroSchoolAuth {

    static final int MAX_BODY_BYTES = 1024 * 1024;

    /** Max-Age 가 0 이하이면 쿠키를 지우라는 뜻이다. */
    private static final Pattern DELETED_COOKIE = Pattern.compile(";\\s*max-age\\s*=\\s*(0|-\\d+)\\s*(;|$)", Pattern.CASE_INSENSITIVE);

    private static final String BASE_URL   = "https://iscience.riroschool.kr";
    private static final String AJAX_URL   = BASE_URL + "/ajax.php";
    private static final String USER_URL   = BASE_URL + "/user.php";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private static final String[] TEACHER_KEYWORDS      = {"교원", "교사", "교직원", "선생"};
    private static final String[] STUDENT_ANTI_KEYWORDS = {"학생", "학부", "졸업"};

    private final Logger logger;

    public RiroSchoolAuth(Logger logger) {
        this.logger = logger;
    }

    /**
     * 로그인 응답(ajax.php)을 원인별로 구분한다. 응답 본문은 토큰/개인정보가 들어 있을 수 있으므로 로그에 남기지 않는다.
     *
     * <ul>
     *   <li>JSON 이고 code=000 → 성공, 그 밖의 code(902 등) → 아이디/비밀번호 오류</li>
     *   <li>차단 안내 페이지 또는 HTTP 403 → 네트워크 차단 (해외 IP/VPN)</li>
     *   <li>그 밖의 모든 응답 → 예상하지 못한 응답 (비밀번호 오류로 단정하지 않는다)</li>
     * </ul>
     */
    static RiroLoginResult.Status classifyLoginResponse(int httpStatus, String body) {
        String text = body == null ? "" : body.trim();

        if (text.startsWith("{")) {
            String code = extractJsonField(text, "code");
            if ("000".equals(code)) return RiroLoginResult.Status.SUCCESS;
            // 902 = 비밀번호 오류. 아이디 오타처럼 다른 코드로 거절하는 경우도 있어서(실제 확인됨),
            // 리로스쿨 로그인 API 가 직접 답한 거절은 모두 계정 정보 오류로 본다.
            if (code != null) return RiroLoginResult.Status.BAD_CREDENTIALS;
            return RiroLoginResult.Status.UNEXPECTED_RESPONSE;
        }
        if (isBlockPage(httpStatus, text)) return RiroLoginResult.Status.NETWORK_BLOCKED;
        return RiroLoginResult.Status.UNEXPECTED_RESPONSE;
    }

    /** 리로스쿨의 "해외 IP / VPN 접속 제한" 안내 페이지인지 확인한다. */
    static boolean isBlockPage(int httpStatus, String body) {
        if (httpStatus == 403) return true;
        if (body == null) return false;
        return body.contains("접속이 제한") || (body.contains("해외 IP") && body.contains("VPN"));
    }

    public RiroLoginResult login(String playerName, String userId, String password) {
        Map<String, String> cookies = new HashMap<>();
        boolean loggedIn = false;
        try {
            // 1. 로그아웃으로 세션 초기화 (쿠키 수집)
            HttpURLConnection initLogoutConn = null;
            try {
                initLogoutConn = openPost(USER_URL + "?action=user_logout", "", null);
                collectCookies(initLogoutConn, cookies);
            } catch (Exception ignored) {
            } finally {
                if (initLogoutConn != null) initLogoutConn.disconnect();
            }

            // 2. ajax.php 로그인 - HttpURLConnection으로 JSON 원문 수신
            String loginBody = "app=user&mode=login&userType=1"
                    + "&id="       + URLEncoder.encode(userId,   StandardCharsets.UTF_8)
                    + "&pw="       + URLEncoder.encode(password, StandardCharsets.UTF_8)
                    + "&deeplink=&redirect_link=";

            int loginStatus;
            String jsonText;
            HttpURLConnection loginConn = openPost(AJAX_URL, loginBody, cookies);
            try {
                loginStatus = loginConn.getResponseCode();
                collectCookies(loginConn, cookies);
                jsonText = readBody(loginConn);
            } finally {
                loginConn.disconnect();
            }

            // 보안: 로그인 응답(토큰, 개인정보 포함)과 아이디/비밀번호는 로그에 출력하지 않는다.
            RiroLoginResult.Status status = classifyLoginResponse(loginStatus, jsonText);
            switch (status) {
                case BAD_CREDENTIALS -> {
                    logger.warning("[RiroAuth] 아이디/비밀번호 오류 (code=" + safeCode(jsonText) + ") - player: " + playerName);
                    return RiroLoginResult.failure(status);
                }
                case NETWORK_BLOCKED -> {
                    logger.severe("[RiroAuth] 리로스쿨이 이 서버의 네트워크를 차단했습니다 (해외 IP/VPN, HTTP "
                            + loginStatus + "). 계정 문제가 아닙니다 - player: " + playerName);
                    return RiroLoginResult.failure(status);
                }
                case UNEXPECTED_RESPONSE -> {
                    logger.warning("[RiroAuth] 예상하지 못한 로그인 응답 (HTTP " + loginStatus + ", "
                            + describeBody(jsonText) + ", code=" + safeCode(jsonText) + ") - player: " + playerName);
                    return RiroLoginResult.failure(status);
                }
                default -> {} // SUCCESS: 계속 진행
            }

            String token = extractJsonField(jsonText, "token");
            if (token == null || token.isEmpty()) {
                logger.warning("[RiroAuth] 토큰 미발급 - player: " + playerName);
                return RiroLoginResult.failure(RiroLoginResult.Status.UNEXPECTED_RESPONSE);
            }
            cookies.put("cookie_token", token);
            loggedIn = true;

            // 3. user.php 마이페이지 - HttpURLConnection으로 HTML 수신 후 Jsoup 파싱
            String mypageBody = "pw=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
            int userStatus;
            String htmlBody;
            HttpURLConnection userConn = openPost(USER_URL, mypageBody, cookies);
            try {
                userStatus = userConn.getResponseCode();
                htmlBody = readBody(userConn);
            } finally {
                userConn.disconnect();
            }

            if (isBlockPage(userStatus, htmlBody)) {
                logger.severe("[RiroAuth] 리로스쿨이 회원 정보 조회를 차단했습니다 (해외 IP/VPN, HTTP "
                        + userStatus + ") - player: " + playerName);
                return RiroLoginResult.failure(RiroLoginResult.Status.NETWORK_BLOCKED);
            }

            Document doc = Jsoup.parse(htmlBody, USER_URL);

            Elements allTitles = doc.select(".td_title");

            // 4. 계정 유형 판별 (통합아이디)
            String accountType = "normal";
            if (!allTitles.isEmpty() && "통합아이디".equals(allTitles.first().text().trim())) {
                accountType = "integrated";
            }
            logger.info("[RiroAuth] accountType: " + accountType);

            // 5. 파싱 진행
            PlayerAuthData data = "normal".equals(accountType)
                    ? parseNormal(playerName, userId, doc)
                    : parseIntegrated(playerName, userId, doc);
            if (data == null) {
                // 로그인은 됐지만 마이페이지에서 이름을 읽지 못함 (사이트 구조 변경 등)
                return RiroLoginResult.failure(RiroLoginResult.Status.UNEXPECTED_RESPONSE);
            }
            return RiroLoginResult.success(data);

        } catch (IOException e) {
            // 시간 초과, TLS 오류, DNS 실패 등. 요청 본문(아이디/비밀번호)은 예외 메시지에 들어가지 않는다.
            logger.severe("[RiroAuth] 리로스쿨 연결 실패: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return RiroLoginResult.failure(RiroLoginResult.Status.CONNECTION_FAILED);
        } finally {
            if (loggedIn) logoutSilently(cookies);
        }
    }

    private static final int LOGOUT_TIMEOUT_MS = 3_000;

    /** 발급받은 세션을 즉시 파기한다. */
    private void logoutSilently(Map<String, String> cookies) {
        HttpURLConnection logoutConn = null;
        try {
            logoutConn = openPost(USER_URL + "?action=user_logout", "", cookies, LOGOUT_TIMEOUT_MS, LOGOUT_TIMEOUT_MS);
            logoutConn.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (logoutConn != null) logoutConn.disconnect();
        }
    }
    /** 로그용 결과 코드. 숫자/영문 몇 글자일 때만 남기고, 그 밖의 내용은 남기지 않는다. */
    private static String safeCode(String body) {
        String code = body == null ? null : extractJsonField(body.trim(), "code");
        return code != null && code.matches("[0-9A-Za-z_-]{1,12}") ? code : "?";
    }


    /** 로그에 남길 응답 요약. 본문 내용은 남기지 않고 종류와 길이만 남긴다. */
    private static String describeBody(String body) {
        String text = body == null ? "" : body.trim();
        if (text.isEmpty()) return "빈 응답";
        String kind = text.startsWith("{") ? "JSON" : (text.startsWith("<") ? "HTML" : "기타");
        return kind + " " + text.length() + "자";
    }

    // ─────────────────────────────────────────────
    //  파싱 메서드
    // ─────────────────────────────────────────────

    private PlayerAuthData parseNormal(String playerName, String userId, Document doc) {
        Element elStudent   = doc.selectFirst("span.m_level3, span.m_level1, span.m_level2");
        String studentText  = elStudent != null ? elStudent.text().trim() : "";

        // \uc774\ub984=이름, \uc131\uba85=성명, \ud559\ubc88=학번
        String name             = extractByTitle(doc, "\uc774\ub984", "\uc131\uba85");
        String studentNumberRaw = extractByTitle(doc, "\ud559\ubc88", "\ud559\ubc88/\uc0ac\ubc88");
        if (studentNumberRaw.isEmpty()) logger.warning("[RiroAuth] student number not found - " + describeTitles(doc));

        if (name.isEmpty()) {
            logger.warning("[RiroAuth] parseNormal \uc2e4\ud328: \uc774\ub984 \ud30c\uc2f1 \uc548\ub428");
            return null;
        }
        if (isTeacherRole(studentText)) {
            return new PlayerAuthData(playerName, name, "\uad50\uc0ac", "-", false);
        }

        String studentNumber = parseStudentNumber(studentNumberRaw);
        int gen = calcGeneration(userId);
        if (gen == 0 && isDigits(studentNumberRaw) && studentNumberRaw.length() >= 4)
            gen = calcGeneration(studentNumberRaw);

        String genStr = gen > 0 ? String.valueOf(gen) : "\ubbf8\ud655\uc778";
        String sidStr = !studentNumber.isEmpty() ? studentNumber
                : (studentNumberRaw.isEmpty() ? "\ud559\uc0dd" : studentNumberRaw);

        return new PlayerAuthData(playerName, name, sidStr, genStr, true);
    }

    private PlayerAuthData parseIntegrated(String playerName, String userId, Document doc) {
        String riroId = "", studentText = "";
        Elements elemFixes = doc.select(".elem_fix");
        if (!elemFixes.isEmpty()) {
            String raw = elemFixes.first().text();
            if (raw.length() >= 8)  riroId      = raw.substring(0, 8).trim();
            if (raw.length() >  15) studentText = raw.substring(15, raw.length() - 1).trim();
        }

        String name             = extractByTitle(doc, "\uc774\ub984", "\uc131\uba85");
        String studentNumberRaw = extractByTitle(doc, "\ud559\ubc88", "\ud559\ubc88/\uc0ac\ubc88");
        if (studentNumberRaw.isEmpty()) logger.warning("[RiroAuth] student number not found (integrated) - " + describeTitles(doc));

        if (name.isEmpty()) {
            logger.warning("[RiroAuth] parseIntegrated \uc2e4\ud328: \uc774\ub984 \ud30c\uc2f1 \uc548\ub428");
            return null;
        }
        if (isTeacherRole(studentText)) {
            return new PlayerAuthData(playerName, name, "\uad50\uc0ac", "-", false);
        }

        String studentNumber = parseStudentNumber(studentNumberRaw);
        int gen = calcGeneration(riroId);
        if (gen == 0) gen = calcGeneration(userId);
        if (gen == 0 && isDigits(studentNumberRaw) && studentNumberRaw.length() >= 4)
            gen = calcGeneration(studentNumberRaw);

        String genStr = gen > 0 ? String.valueOf(gen) : "\ubbf8\ud655\uc778";
        String sidStr = !studentNumber.isEmpty() ? studentNumber
                : (studentNumberRaw.isEmpty() ? "\ud559\uc0dd" : studentNumberRaw);

        return new PlayerAuthData(playerName, name, sidStr, genStr, true);
    }

    /**
     * 전체 문서에서 .td_title(항목명)을 찾아 해당 요소의 다음 형제 요소(nextElementSibling)에서 값을 추출
     */
    static String extractByTitle(Document doc, String... targetTitles) {
        for (Element titleEl : doc.select(".td_title")) {
            String title = normalizeTitle(titleEl.text());
            boolean isTarget = false;
            for (String t : targetTitles) {
                if (title.equals(normalizeTitle(t))) {
                    isTarget = true;
                    break;
                }
            }
            if (!isTarget) continue;

            // 항목명 바로 다음 칸이 비어 있거나 빈 항목명 칸이 끼어 있는 경우가 있어서,
            // 다음 항목명(내용이 있는 .td_title)이 나오기 전까지의 칸을 차례로 살펴본다.
            for (Element cell = titleEl.nextElementSibling(); cell != null; cell = cell.nextElementSibling()) {
                if (cell.hasClass("td_title") && !normalizeTitle(cell.text()).isEmpty()) break;
                String value = cellValue(cell);
                if (!value.isEmpty()) return value;
            }
        }
        return "";
    }

    /** 칸 하나에서 값을 꺼낸다: .input_disabled 글자 → 입력칸(input/select)의 값 → 칸의 글자 순서. */
    private static String cellValue(Element cell) {
        for (Element el : cell.select(".input_disabled")) {
            String text = el.text().trim();
            if (!text.isEmpty()) return text;
            String val = el.val().trim();
            if (!val.isEmpty()) return val;
        }
        for (Element input : cell.select("input:not([type=hidden]):not([type=password]):not([type=button]), select")) {
            String val = input.val().trim();
            if (!val.isEmpty()) return val;
        }
        return cell.text().trim();
    }

    /** 항목명 비교용: 공백(줄바꿈, &nbsp; 포함)과 필수 표시(*), 화살표(▶)를 뺀다. */
    private static String normalizeTitle(String title) {
        return title == null ? "" : title.replaceAll("[\\s\\u00a0*\\u25b6]", "");
    }

    /**
     * 학번을 읽지 못했을 때 원인을 찾기 위한 기록. 값(개인정보)은 남기지 않고
     * 항목명 목록과, "학번"처럼 보이는 항목 옆 칸들의 구조(태그/클래스/값 유무)만 남긴다.
     */
    static String describeTitles(Document doc) {
        StringBuilder sb = new StringBuilder("td_title 목록: ");
        for (Element t : doc.select(".td_title")) sb.append('[').append(t.text().trim()).append(']');
        for (Element t : doc.select(".td_title")) {
            String title = normalizeTitle(t.text());
            if (!title.contains("학번") && !title.contains("학년") && !title.contains("번호")) continue;
            sb.append(" | '").append(t.text().trim()).append("' 옆 칸:");
            int count = 0;
            for (Element cell = t.nextElementSibling(); cell != null && count < 4; cell = cell.nextElementSibling(), count++) {
                sb.append(' ').append(cell.tagName());
                if (!cell.className().isEmpty()) sb.append('.').append(cell.className().replace(' ', '.'));
                sb.append("(글자 ").append(cell.text().trim().length()).append("자");
                for (Element child : cell.select("input, select, span, div")) {
                    if (child == cell) continue;
                    sb.append(", ").append(child.tagName());
                    if (!child.className().isEmpty()) sb.append('.').append(child.className().replace(' ', '.'));
                    if (child.hasAttr("type")) sb.append("[type=").append(child.attr("type")).append(']');
                    sb.append(child.val().isEmpty() ? "" : "+값");
                }
                sb.append(')');
            }
        }
        return sb.toString();
    }

    // ─────────────────────────────────────────────
    //  유틸 메서드
    // ─────────────────────────────────────────────

    static boolean isTeacherRole(String text) {
        if (text == null || text.isEmpty()) return false;
        boolean hasTeacher = false;
        for (String kw : TEACHER_KEYWORDS) { if (text.contains(kw)) { hasTeacher = true; break; } }
        if (!hasTeacher) return false;
        for (String kw : STUDENT_ANTI_KEYWORDS) { if (text.contains(kw)) return false; }
        return true;
    }

    private String parseStudentNumber(String raw) {
        if (isDigits(raw) && raw.length() >= 3) return raw.substring(0, 1) + raw.substring(2);
        return raw;
    }

    private int calcGeneration(String id) {
        if (id != null && id.length() >= 2 && isDigits(id.substring(0, 2))) {
            try { return Integer.parseInt("20" + id.substring(0, 2)) - 1994 + 1; }
            catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    private boolean isDigits(String s) { return s != null && s.matches("^[0-9]+$"); }

    static String extractJsonField(String json, String key) {
        if (json == null || key == null) return null;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return null;
            JsonObject obj = root.getAsJsonObject();
            JsonElement value = obj.get(key);
            if (value == null || !value.isJsonPrimitive()) return null;
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            if (primitive.isString()) {
                String s = primitive.getAsString();
                return s.isEmpty() ? null : s;
            }
            if (primitive.isNumber()) {
                return primitive.getAsString();
            }
            return null;
        } catch (JsonSyntaxException | IllegalStateException e) {
            return null;
        }
    }

    /** HttpURLConnection POST 요청 생성 (쿠키 헤더 포함, 리다이렉트 비허용) */
    private HttpURLConnection openPost(String url, String body, Map<String, String> cookies) throws IOException {
        return openPost(url, body, cookies, 8_000, 12_000);
    }

    private HttpURLConnection openPost(
            String url, String body, Map<String, String> cookies, int connectTimeoutMs, int readTimeoutMs)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setInstanceFollowRedirects(false);
        conn.setDoOutput(true);
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        if (cookies != null && !cookies.isEmpty()) {
            StringBuilder cookieHdr = new StringBuilder();
            for (Map.Entry<String, String> e : cookies.entrySet()) {
                if (cookieHdr.length() > 0) cookieHdr.append("; ");
                cookieHdr.append(e.getKey()).append("=").append(e.getValue());
            }
            conn.setRequestProperty("Cookie", cookieHdr.toString());
        }
        if (body != null && !body.isEmpty()) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setRequestProperty("Content-Length", String.valueOf(bytes.length));
            try (OutputStream os = conn.getOutputStream()) { os.write(bytes); }
        }
        return conn;
    }

    /** 응답 본문을 UTF-8 문자열로 읽기. 4xx/5xx 응답은 오류 본문(차단 안내 페이지 등)을 읽으며 최대 크기를 제한한다. */
    private String readBody(HttpURLConnection conn) throws IOException {
        InputStream in = conn.getResponseCode() >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in == null) return "";
        try (InputStream stream = in) {
            return readBounded(stream, MAX_BODY_BYTES);
        }
    }

    static String readBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Response body exceeds " + maxBytes + " bytes");
            }
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /** 응답 Set-Cookie 헤더를 name=value로 파싱하여 cookies 맵에 수집 */
    private void collectCookies(HttpURLConnection conn, Map<String, String> cookies) {
        mergeCookies(conn.getHeaderFields().get("Set-Cookie"), cookies);
    }

    /**
     * 받은 쿠키를 합친다. 서버가 지우라고 한 쿠키("이름=deleted; Max-Age=0")는 브라우저처럼 버린다.
     * 로그아웃 응답의 삭제 표시를 진짜 쿠키로 되돌려 보내면 로그인 API 가 JSON 대신 오류 페이지로 답한다.
     */
    static void mergeCookies(List<String> setCookies, Map<String, String> cookies) {
        if (setCookies == null) return;
        for (String sc : setCookies) {
            String[] parts = sc.split(";")[0].split("=", 2);
            if (parts.length != 2) continue;
            String name = parts[0].trim();
            String value = parts[1].trim();
            if (value.equals("deleted") || DELETED_COOKIE.matcher(sc).find()) cookies.remove(name);
            else cookies.put(name, value);
        }
    }
}
