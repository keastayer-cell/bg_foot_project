package com.footballstats.backend.service;

import com.footballstats.backend.security.AppUserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class NotificationAccessTest {
    @Autowired MockMvc mvc;
    @MockBean ApiAccessRuleService rules;
    @MockBean SiteNotificationService notifications;

    private RequestPostProcessor asRole(String role) {
        return request -> {
            var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
            var principal = new AppUserPrincipal("GUEST".equals(role) ? 0L : 42L, "test@example.org", "Test", false, authorities);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, authorities));
            new RequestAttributeSecurityContextRepository().saveContext(context, request, new MockHttpServletResponse());
            return request;
        };
    }

    @Test void publicReadRoutesStayOpenWhileUnknownAndPrivateReadsRequireLogin() throws Exception {
        mvc.perform(get("/api/notifications/public")).andExpect(status().isOk());
        mvc.perform(get("/api/matches/999999/protocol/pdf")).andExpect(status().isNotFound());
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/seasons/1/protocols/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/seasons/1/protocols/export")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/not-listed")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/not-listed").with(asRole("GUEST"))).andExpect(status().isForbidden());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void protocolSummaryIsAvailableToRefereeAndOrganizer(@Autowired SeasonService seasons) throws Exception {
        var season = seasons.createSeason("Сезон для проверки протоколов", 1, false, null, null,
            com.footballstats.backend.domain.SeasonStatus.ACTIVE, 25, 11, null, null, false,
            null, null, List.of(), 2, 1, 1, null);
        String url = "/api/seasons/" + season.getId() + "/protocols/summary";
        for (String role : List.of("REFEREE", "SUPER_ADMIN")) {
            mvc.perform(get(url).with(asRole(role))).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().json("[]"));
        }
        mvc.perform(get(url).with(asRole("USER"))).andExpect(status().isForbidden());
    }

    @Test void forcedPasswordChangeStillAllowsLogout() throws Exception {
        var filter = new com.footballstats.backend.security.PasswordChangeRequiredFilter(new com.fasterxml.jackson.databind.ObjectMapper());
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"));
        var principal = new AppUserPrincipal(42L, "test@example.org", "Test", true, authorities);
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, authorities));
            var response = new MockHttpServletResponse();
            filter.doFilter(new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/auth/logout"),
                response, (req, res) -> response.setStatus(204));
            org.assertj.core.api.Assertions.assertThat(response.getStatus()).isEqualTo(204);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test void userCanManageOnlyPersonalNotifications() throws Exception {
        // Isolate the security chain from the configurable role rules.
        when(rules.isAllowed(anyList(), eq("POST"), anyString())).thenReturn(true);
        for (String action : List.of("7/read", "7/acknowledge", "read-all")) {
            String url = "/api/notifications/" + action;
            mvc.perform(post(url).with(asRole("USER"))).andExpect(status().isOk());
            mvc.perform(post(url).with(asRole("GUEST"))).andExpect(status().isForbidden());
            mvc.perform(post(url)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/notifications/admin").with(asRole("USER"))).andExpect(status().isForbidden());
        verify(notifications).markRead(42L, 7L);
        verify(notifications).acknowledge(42L, 7L);
        verify(notifications).markAllRead(42L);
        verifyNoMoreInteractions(notifications);
    }
}
