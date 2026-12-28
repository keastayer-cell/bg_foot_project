package com.footballstats.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class AuthRateLimitFilterTest {

    @Test
    void allowsLoginRequestsUpToLimitAndBlocksNextAttempt() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(new ObjectMapper(), new ClientAddress(""));

        for (int index = 0; index < 10; index += 1) {
            MockHttpServletResponse response = execute(filter, "/api/auth/login");
            assertThat(response.getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse blocked = execute(filter, "/api/auth/login");

        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getContentAsString()).contains("RATE_LIMIT_EXCEEDED");
    }

    @Test
    void ignoresNonAuthPostRequests() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(new ObjectMapper(), new ClientAddress(""));

        MockHttpServletResponse response = execute(filter, "/api/teams");

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void limitsPublicPasswordResetRequests() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(new ObjectMapper(), new ClientAddress(""));

        for (int index = 0; index < 5; index += 1) {
            assertThat(execute(filter, "/api/auth/password-reset/request").getStatus()).isEqualTo(200);
        }

        assertThat(execute(filter, "/api/auth/password-reset/request").getStatus()).isEqualTo(429);
    }

    private MockHttpServletResponse execute(AuthRateLimitFilter filter, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.10");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        return response;
    }

    @Test
    void loginCleanupPreservesTenMinutePasswordResetLimit() throws Exception {
        var clock = org.mockito.Mockito.mock(java.time.Clock.class);
        org.mockito.Mockito.when(clock.instant()).thenReturn(java.time.Instant.EPOCH);
        var filter = new AuthRateLimitFilter(new ObjectMapper(), new ClientAddress(""), clock);
        for (int i = 0; i < 5; i++) execute(filter, "/api/auth/password-reset/request");
        for (int i = 0; i < 511; i++) {
            var request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("192.0." + (i / 256) + "." + (i % 256));
            filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        }
        org.mockito.Mockito.when(clock.instant()).thenReturn(java.time.Instant.EPOCH.plusSeconds(180));
        execute(filter, "/api/auth/login");
        assertThat(execute(filter, "/api/auth/password-reset/request").getStatus()).isEqualTo(429);
        org.mockito.Mockito.when(clock.instant()).thenReturn(java.time.Instant.EPOCH.plusSeconds(600));
        assertThat(execute(filter, "/api/auth/password-reset/request").getStatus()).isEqualTo(200);
    }

    @Test
    void separatesClientsOnlyBehindConfiguredProxy() throws Exception {
        var addresses = new ClientAddress("192.0.2.1");
        var filter = new AuthRateLimitFilter(new ObjectMapper(), addresses);
        for (int i = 0; i < 12; i++) {
            var request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("192.0.2.1");
            request.addHeader("X-Real-IP", i == 11 ? "198.51.100.2" : "198.51.100.1");
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(i == 10 ? 429 : 200);
            request.setRemoteAddr("192.0.2.2");
            assertThat(addresses.resolve(request)).isEqualTo("192.0.2.2");
        }
    }
}
