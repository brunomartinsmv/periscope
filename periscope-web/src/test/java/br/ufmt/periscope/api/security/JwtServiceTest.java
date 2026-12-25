package br.ufmt.periscope.api.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        jwtService.setSecretForTests("unit-test-secret-key-32bytes!!".getBytes(StandardCharsets.UTF_8));
        jwtService.setExpirationSecondsForTests(3600);
    }

    @Test
    void issuesAndValidatesTokenWithUniqueJti() {
        String token1 = jwtService.issueToken("admin", "ADMIN");
        String token2 = jwtService.issueToken("admin", "ADMIN");
        assertThat(token1.split("\\.")).hasSize(3);

        JwtService.JwtClaims claims1 = jwtService.parseAndValidate(token1);
        JwtService.JwtClaims claims2 = jwtService.parseAndValidate(token2);
        assertThat(claims1.subject()).isEqualTo("admin");
        assertThat(claims1.userLevel()).isEqualTo("ADMIN");
        assertThat(claims1.exp()).isGreaterThan(claims1.iat());
        assertThat(claims1.jti()).isNotBlank();
        assertThat(claims2.jti()).isNotBlank().isNotEqualTo(claims1.jti());
    }

    @Test
    void rejectsTamperedSignature() {
        String token = jwtService.issueToken("admin", "ADMIN");
        String tampered = token.substring(0, token.length() - 2) + "ab";
        assertThatThrownBy(() -> jwtService.parseAndValidate(tampered))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("signature");
    }

    @Test
    void rejectsNonHs256Algorithm() {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\",\"exp\":9999999999,\"iat\":1}".getBytes(StandardCharsets.UTF_8));
        String forged = header + "." + payload + ".sig";
        assertThatThrownBy(() -> jwtService.parseAndValidate(forged))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("algorithm");
    }

    @Test
    void rejectsExpiredToken() {
        jwtService.setExpirationSecondsForTests(-10);
        String token = jwtService.issueToken("admin", "USER");
        assertThatThrownBy(() -> jwtService.parseAndValidate(token))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void rejectsMalformedToken() {
        assertThatThrownBy(() -> jwtService.parseAndValidate("not-a-jwt"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> jwtService.parseAndValidate(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requiresStrongSecretInProductionMode() {
        JwtService prodService = new JwtService();
        assertThatThrownBy(() -> prodService.init(Map.of("PERISCOPE_PRODUCTION", "true")::get))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PERISCOPE_JWT_SECRET");

        assertThatThrownBy(() -> prodService.init(Map.of(
                "PERISCOPE_PRODUCTION", "true",
                "PERISCOPE_JWT_SECRET", "too-short")::get))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");

        prodService.init(Map.of(
                "PERISCOPE_PRODUCTION", "true",
                "PERISCOPE_JWT_SECRET", "this-is-a-strong-production-secret-key-with-32-plus-bytes!")::get);
        String tok = prodService.issueToken("admin", "ADMIN");
        assertThat(prodService.parseAndValidate(tok).subject()).isEqualTo("admin");
    }

    @Test
    void encodesMustChangePasswordAndTokenVersion() {
        String restricted = jwtService.issueToken("admin", "ADMIN", true, 3L);
        JwtService.JwtClaims claims = jwtService.parseAndValidate(restricted);
        assertThat(claims.mustChangePassword()).isTrue();
        assertThat(claims.tokenVersion()).isEqualTo(3L);
    }

    @Test
    void rejectsTrailingDotNullJsonHeaderAndInvalidExpirationHours() {
        assertThatThrownBy(() -> jwtService.parseAndValidate("a.b.c."))
                .isInstanceOf(IllegalArgumentException.class);

        String nullHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("null".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\",\"exp\":9999999999,\"iat\":1}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> jwtService.parseAndValidate(nullHeader + "." + payload + ".sig"))
                .isInstanceOf(IllegalArgumentException.class);

        JwtService svc = new JwtService();
        svc.init(Map.of("PERISCOPE_JWT_EXPIRATION_HOURS", "0")::get);
        assertThat(svc.getExpirationSeconds()).isEqualTo(8L * 3600L);

        JwtService overflowSvc = new JwtService();
        overflowSvc.init(Map.of("PERISCOPE_JWT_EXPIRATION_HOURS", "9999999999999999")::get);
        assertThat(overflowSvc.getExpirationSeconds()).isEqualTo(8L * 3600L);
    }
}
