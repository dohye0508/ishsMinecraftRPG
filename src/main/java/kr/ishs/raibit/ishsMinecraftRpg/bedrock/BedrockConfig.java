package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** config.yml 의 bedrock 항목. 기본값은 이 파일과 config.yml 주석이 같다. */
public final class BedrockConfig {

    private BedrockConfig() {}

    /** 베드락/교육용 플레이어에게 리로스쿨 로그인 창(폼)을 띄울지. false 면 자바처럼 채팅으로 입력 */
    public static boolean loginForm = true;
    /** 폼을 띄우기 전 기다리는 시간(틱). 접속 직후에는 폼이 안 뜨는 경우가 있어 조금 기다린다 */
    public static long loginFormDelayTicks = 40;
    /** 교육용 에디션 플레이어가 trustedTenants 학교 계정이면 리로스쿨 로그인을 건너뛸지 */
    public static boolean educationSkipLogin = false;
    /** 리로스쿨 로그인을 건너뛰어도 되는 Microsoft 365 테넌트 ID (소문자) */
    public static Set<String> trustedTenants = Set.of();
    /** 플레이어 이름 접두사 (Floodgate 가 알려 주는 값이 우선, 없을 때 쓰는 기본값) */
    public static List<String> namePrefixes = List.of(".", "+");

    public static void load(ConfigurationSection root) {
        ConfigurationSection c = root == null ? null : root.getConfigurationSection("bedrock");
        if (c == null) {
            loginForm = true;
            loginFormDelayTicks = 40;
            educationSkipLogin = false;
            trustedTenants = Set.of();
            namePrefixes = List.of(".", "+");
            return;
        }
        loginForm = c.getBoolean("login-form", true);
        loginFormDelayTicks = Math.max(0, Math.round(c.getDouble("login-form-delay-seconds", 2.0) * 20));
        educationSkipLogin = c.getBoolean("education.skip-riro-login", false);
        trustedTenants = normalizeTenants(c.getStringList("education.trusted-tenants"));
        List<String> prefixes = new ArrayList<>();
        for (String p : c.getStringList("name-prefixes")) if (p != null && !p.isEmpty()) prefixes.add(p);
        namePrefixes = prefixes.isEmpty() ? List.of(".", "+") : List.copyOf(prefixes);
    }

    /** 테넌트 ID 목록을 비교하기 쉽게 소문자/공백 제거 */
    public static Set<String> normalizeTenants(List<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw != null) {
            for (String t : raw) {
                if (t != null && !t.isBlank()) out.add(t.trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(out);
    }

    /**
     * 이 교육용 플레이어가 리로스쿨 로그인을 건너뛰어도 되는지.
     * 켜져 있고, 테넌트 ID 가 목록에 있어야 한다. (목록이 비어 있으면 아무도 건너뛰지 않는다)
     */
    public static boolean maySkipLogin(ClientType type, String tenantId) {
        if (!educationSkipLogin || type != ClientType.EDUCATION || tenantId == null) return false;
        return trustedTenants.contains(tenantId.trim().toLowerCase(Locale.ROOT));
    }
}
