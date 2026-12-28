package com.footballstats.backend.service;

import com.footballstats.backend.domain.AppUser;
import com.footballstats.backend.dto.auth.AuthResponse;
import com.footballstats.backend.dto.auth.LoginRequest;
import com.footballstats.backend.dto.auth.PasswordResetResponse;
import com.footballstats.backend.dto.auth.UpdateAccountRequest;
import com.footballstats.backend.dto.auth.UserAccessResponse;
import com.footballstats.backend.repository.AppUserRepository;
import com.footballstats.backend.security.AppUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String JWT_SECRET = "0123456789abcdef0123456789abcdef";

    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private AccessControlService accessControlService;
    @Mock
    private NotificationEventService notificationEventService;

    private BCryptPasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtService = new JwtService(JWT_SECRET, 30);
        authService = new AuthService(
            appUserRepository,
            jwtService,
            accessControlService,
            notificationEventService,
            passwordEncoder,
            "https://football.example"
        );
    }

    @Test
    void loginNormalizesEmailAndReturnsUserRoles() {
        AppUser user = user(7L, 3);
        user.setPasswordHash(passwordEncoder.encode("secret12"));
        when(appUserRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(accessControlService.getRoleCodes(7L)).thenReturn(List.of("TEAM_REP"));

        LoginRequest request = new LoginRequest();
        request.setEmail(" User@Example.com ");
        request.setPassword("secret12");

        AuthResponse response = authService.login(request);

        assertThat(response.getUserId()).isEqualTo(7L);
        assertThat(response.getRoles()).containsExactly("TEAM_REP");
        assertThat(jwtService.parseToken(response.getToken()).get("ver", Integer.class)).isEqualTo(3);
    }

    @Test
    void adminResetCreatesOneTimeLinkAndInvalidatesExistingSessions() {
        AppUser user = user(9L, 4);
        when(appUserRepository.findById(9L)).thenReturn(Optional.of(user));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PasswordResetResponse response = authService.resetUserPasswordByAdmin(1L, 9L);

        assertThat(response.getEmail()).isEqualTo(user.getEmail());
        assertThat(user.getTokenVersion()).isEqualTo(5);
        assertThat(user.isMustChangePassword()).isTrue();
        assertThat(user.getPasswordResetTokenHash()).hasSize(64);
        assertThat(user.getPasswordResetExpiresAt()).isAfter(OffsetDateTime.now());
        verify(notificationEventService).enqueuePasswordResetRequested(
            any(AppUser.class),
            org.mockito.ArgumentMatchers.startsWith("https://football.example/reset-password?token="),
            any(OffsetDateTime.class)
        );
    }

    @Test
    void publicResetRequestCreatesLinkWithoutInvalidatingPasswordOrSessions() {
        AppUser user = user(12L, 4);
        String currentPasswordHash = passwordEncoder.encode("current-secret");
        user.setPasswordHash(currentPasswordHash);
        when(appUserRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        authService.requestPasswordReset(" User@Example.com ");

        assertThat(user.getPasswordHash()).isEqualTo(currentPasswordHash);
        assertThat(user.getTokenVersion()).isEqualTo(4);
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordResetTokenHash()).hasSize(64);
        assertThat(user.getPasswordResetExpiresAt()).isAfter(OffsetDateTime.now());
        verify(notificationEventService).enqueuePasswordResetRequested(
            any(AppUser.class),
            org.mockito.ArgumentMatchers.startsWith("https://football.example/reset-password?token="),
            any(OffsetDateTime.class)
        );
    }

    @Test
    void publicResetRequestDoesNotRevealUnknownEmailThroughAnError() {
        when(appUserRepository.findByEmailIgnoreCase("unknown@example.com")).thenReturn(Optional.empty());

        authService.requestPasswordReset("unknown@example.com");

        verify(appUserRepository, never()).save(any(AppUser.class));
        verify(notificationEventService, never()).enqueuePasswordResetRequested(any(), any(), any());
    }

    @Test
    void completesPasswordResetAndConsumesOneTimeToken() {
        AppUser user = user(10L, 1);
        when(appUserRepository.findById(10L)).thenReturn(Optional.of(user));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
        authService.resetUserPasswordByAdmin(1L, 10L);
        var link = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(notificationEventService).enqueuePasswordResetRequested(any(), link.capture(), any());
        String rawToken = link.getValue().split("token=")[1];
        when(appUserRepository.findByPasswordResetTokenHash(user.getPasswordResetTokenHash()))
            .thenReturn(Optional.of(user));

        authService.completePasswordReset(rawToken, "new-secret-12");

        assertThat(passwordEncoder.matches("new-secret-12", user.getPasswordHash())).isTrue();
        assertThat(user.getTokenVersion()).isEqualTo(3);
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordResetTokenHash()).isNull();
        assertThat(user.getPasswordResetExpiresAt()).isNull();
    }

    @Test
    void tokenVersionRejectsAnAccessTokenIssuedBeforePasswordChange() {
        AppUser user = user(11L, 1);
        String oldToken = jwtService.generateToken(11L, user.getEmail(), user.getName(), 0);
        when(appUserRepository.findById(11L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.getCurrentUser("Bearer " + oldToken))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("Сессия устарела");
    }

    @Test
    void currentUserReadsProfileFromDatabaseAfterRename() {
        AppUser user = user(14L, 0);
        when(appUserRepository.findById(14L)).thenReturn(Optional.of(user));
        String token = jwtService.generateToken(14L, "old@example.com", "Old", 0);
        var result = authService.getCurrentUser("Bearer " + token);
        assertThat(result.getEmail()).isEqualTo(user.getEmail());
        assertThat(result.getName()).isEqualTo(user.getName());
    }

    @Test
    void changingEmailRequiresCurrentPassword() {
        AppUser user = user(14L, 0);
        when(appUserRepository.findById(14L)).thenReturn(Optional.of(user));
        for (String password : new String[]{null, "wrong"}) {
            assertThatThrownBy(() -> authService.updateProfile(principal(14L),
                new UpdateAccountRequest("other@example.com", "Имя", password)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("текущий пароль");
        }
        verify(appUserRepository, never()).save(any());
    }

    @Test
    void updateProfileNormalizesValuesAndReturnsCurrentAccess() {
        AppUser user = user(14L, 0);
        UserAccessResponse access = new UserAccessResponse(
            14L, "new@example.com", "Новое имя", List.of("USER"), List.of(), List.of(), false
        );
        when(appUserRepository.findById(14L)).thenReturn(Optional.of(user));
        when(appUserRepository.existsByEmailIgnoreCaseAndIdNot("new@example.com", 14L)).thenReturn(false);
        when(appUserRepository.save(user)).thenReturn(user);
        when(accessControlService.getUserAccess(14L)).thenReturn(access);

        UserAccessResponse response = authService.updateProfile(
            principal(14L),
            new UpdateAccountRequest(" New@Example.com ", " Новое имя ", "current-secret")
        );

        assertThat(user.getEmail()).isEqualTo("new@example.com");
        assertThat(user.getName()).isEqualTo("Новое имя");
        assertThat(response).isSameAs(access);
    }

    @Test
    void updateProfileRejectsEmailOwnedByAnotherUser() {
        AppUser user = user(15L, 0);
        when(appUserRepository.findById(15L)).thenReturn(Optional.of(user));
        when(appUserRepository.existsByEmailIgnoreCaseAndIdNot("used@example.com", 15L)).thenReturn(true);

        assertThatThrownBy(() -> authService.updateProfile(
            principal(15L),
            new UpdateAccountRequest("used@example.com", "Имя", "current-secret")
        ))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("уже существует");

        verify(appUserRepository, never()).save(user);
    }

    @Test
    void invalidateAllSessionsIncrementsTokenVersion() {
        AppUser user = user(16L, 6);
        when(appUserRepository.findById(16L)).thenReturn(Optional.of(user));

        authService.invalidateAllSessions(principal(16L));

        assertThat(user.getTokenVersion()).isEqualTo(7);
        verify(appUserRepository).save(user);
    }

    private AppUserPrincipal principal(Long userId) {
        return new AppUserPrincipal(userId, "user@example.com", "Test User", false, Collections.emptyList());
    }

    private AppUser user(Long id, int tokenVersion) {
        AppUser user = new AppUser();
        ReflectionTestUtils.setField(user, "id", id);
        user.setPasswordHash(passwordEncoder.encode("current-secret"));
        user.setEmail("user@example.com");
        user.setName("Test User");
        user.setTokenVersion(tokenVersion);
        return user;
    }
}
