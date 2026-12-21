package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BedrockConfigTest {

    @AfterEach
    void reset() {
        BedrockConfig.load(new YamlConfiguration());
    }

    @Test
    void shippedConfigLoadsWithSafeDefaults() throws Exception {
        YamlConfiguration c = YamlConfiguration.loadConfiguration(new File("configs/ishsMinecraftRpg/config.yml"));
        assertTrue(c.isConfigurationSection("bedrock"), "config.yml 에 bedrock 항목이 있어야 합니다");
        BedrockConfig.load(c);
        assertTrue(BedrockConfig.loginForm);
        assertEquals(40, BedrockConfig.loginFormDelayTicks);
        assertEquals(List.of(".", "+"), BedrockConfig.namePrefixes);
        // 기본값으로는 누구도 리로스쿨 로그인을 건너뛰지 않는다
        assertFalse(BedrockConfig.educationSkipLogin);
        assertTrue(BedrockConfig.trustedTenants.isEmpty());
    }

    @Test
    void missingSectionFallsBackToDefaults() {
        BedrockConfig.load(new YamlConfiguration());
        assertTrue(BedrockConfig.loginForm);
        assertFalse(BedrockConfig.educationSkipLogin);
        assertEquals(List.of(".", "+"), BedrockConfig.namePrefixes);
    }

    @Test
    void skipLoginNeedsSwitchEducationAndListedTenant() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("bedrock.education.skip-riro-login", true);
        c.set("bedrock.education.trusted-tenants", List.of("  03B5E7A1-CB09-4417-9E1A-C686B440B2C5 ", ""));
        BedrockConfig.load(c);

        String tenant = "03b5e7a1-cb09-4417-9e1a-c686b440b2c5";
        assertEquals(Set.of(tenant), BedrockConfig.trustedTenants);
        assertTrue(BedrockConfig.maySkipLogin(ClientType.EDUCATION, tenant.toUpperCase()));
        assertFalse(BedrockConfig.maySkipLogin(ClientType.EDUCATION, "11111111-2222-3333-4444-555555555555"));
        assertFalse(BedrockConfig.maySkipLogin(ClientType.EDUCATION, null));
        assertFalse(BedrockConfig.maySkipLogin(ClientType.BEDROCK, tenant), "베드락은 테넌트가 없으므로 건너뛰지 않는다");
        assertFalse(BedrockConfig.maySkipLogin(ClientType.JAVA, tenant));

        c.set("bedrock.education.skip-riro-login", false);
        BedrockConfig.load(c);
        assertFalse(BedrockConfig.maySkipLogin(ClientType.EDUCATION, tenant), "스위치가 꺼져 있으면 건너뛰지 않는다");
    }

    @Test
    void emptyTenantListTrustsNobody() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("bedrock.education.skip-riro-login", true);
        BedrockConfig.load(c);
        assertFalse(BedrockConfig.maySkipLogin(ClientType.EDUCATION, "03b5e7a1-cb09-4417-9e1a-c686b440b2c5"));
    }

    @Test
    void formDelayIsConvertedToTicks() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("bedrock.login-form-delay-seconds", 0.5);
        BedrockConfig.load(c);
        assertEquals(10, BedrockConfig.loginFormDelayTicks);
        c.set("bedrock.login-form-delay-seconds", -3);
        BedrockConfig.load(c);
        assertEquals(0, BedrockConfig.loginFormDelayTicks);
    }
}
