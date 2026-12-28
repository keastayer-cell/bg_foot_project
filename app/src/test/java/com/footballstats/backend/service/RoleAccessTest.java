package com.footballstats.backend.service;

import com.footballstats.backend.controller.*;
import com.footballstats.backend.domain.*;
import com.footballstats.backend.security.AppUserPrincipal;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RoleAccessTest {
    @Autowired EntityManager em;
    @Autowired AccessControlService access;
    @Autowired AdminAccessController admin;
    @Autowired TeamRepController cabinet;
    @Autowired MatchController matches;
    @Autowired PlayerController players;
    @Autowired SeasonApplicationController review;
    @Autowired SeasonApplicationService applications;
    @Autowired TeamRepTransferService transfers;
    AppUser user;
    Team team;
    UserTeamScope scope;

    @BeforeEach void prepare() {
        user = new AppUser();
        user.setName("Представитель");
        user.setEmail("access@example.test");
        user.setPasswordHash("test");
        em.persist(user);
        team = new Team();
        team.setName("Заря");
        em.persist(team);
        scope = new UserTeamScope();
        scope.setUser(user);
        scope.setTeam(team);
        em.persist(scope);
    }

    private Authentication login(String role) {
        var roles = List.of(new SimpleGrantedAuthority("ROLE_" + role));
        var principal = new AppUserPrincipal(user.getId(), user.getEmail(), user.getName(), false, roles);
        var auth = new UsernamePasswordAuthenticationToken(principal, null, roles);
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }

    @AfterEach void logout() { SecurityContextHolder.clearContext(); }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "REFEREE"})
    void assignmentAloneCannotAuthorizeTeamActions(String role) {
        var auth = login(role);
        assertThatThrownBy(() -> cabinet.listSeasons(null, auth)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> matches.upsertLineup(1L, team.getId(), null, auth)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> players.addPlayerToTeam(team.getId(), 1L, auth)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> players.removePlayerFromTeam(team.getId(), 1L, auth)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> admin.getUserAccess(user.getId())).isInstanceOf(AccessDeniedException.class);
    }

    @Test void representativeHasOnlyOwnTeamAndGrantedPermissions() {
        var auth = login("TEAM_REP");
        scope.setCanEditApplication(false);
        assertThat(cabinet.listSeasons(null, auth).getBody()).isEmpty();
        assertThat(access.hasTeamPermission(user.getId(), team.getId(), "ROSTER_EDIT")).isTrue();
        assertThat(access.hasTeamPermission(user.getId(), team.getId(), "APPLICATION_EDIT")).isFalse();
        assertThat(access.hasTeamPermission(user.getId(), -1L, "ROSTER_EDIT")).isFalse();
        assertThatThrownBy(() -> review.getQueue(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> admin.getUserAccess(user.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> matches.reopenVerifiedProtocol(1L, auth)).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "future", "revoked", "inactiveTeam"})
    void invalidAssignmentCannotBeUsed(String reason) {
        var auth = login("TEAM_REP");
        switch (reason) {
            case "expired" -> scope.setValidTo(OffsetDateTime.now().minusHours(1));
            case "future" -> scope.setValidFrom(OffsetDateTime.now().plusHours(1));
            case "revoked" -> scope.setActive(false);
            case "inactiveTeam" -> team.setActive(false);
        }
        assertThat(access.hasTeamPermission(user.getId(), team.getId(), "ROSTER_EDIT")).isFalse();
        forbidden(() -> cabinet.listSeasons(null, auth));
        forbidden(() -> applications.getSeasonApplicationView(user.getId(), 1L, null, false));
        forbidden(() -> transfers.getSeasonTransfers(new TeamRepTransferService.TransferActor(user.getId(), true, false, false), 1L));
    }

    private void forbidden(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
    }

    @Test void refereeReviewsApplicationsButCannotReopen() {
        var auth = login("REFEREE");
        assertThat(review.getQueue(null).getBody()).isNotNull();
        assertThatThrownBy(() -> matches.reopenVerifiedProtocol(1L, auth)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void duplicateAssignmentIsRejectedAndLegacyConflictRequiresRevocation() {
        var auth = login("TEAM_REP");
        Team second = new Team();
        second.setName("Волга");
        em.persist(second);
        var request = new com.footballstats.backend.dto.auth.AssignTeamScopeRequest();
        request.setTeamId(second.getId());
        assertThatThrownBy(() -> access.assignTeamScope(user.getId(), user.getId(), request))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Заря");
        var other = new UserTeamScope();
        other.setTeam(second);
        other.setUser(user);
        em.persist(other);
        assertThat(access.getAccessForAdministration(user.getId()).getTeamScopes()).hasSize(2);
        forbidden(() -> cabinet.listSeasons(null, auth));
        forbidden(() -> access.hasTeamPermission(user.getId(), team.getId(), "ROSTER_EDIT"));
        access.revokeTeamScope(user.getId(), second.getId());
        assertThat(access.hasTeamPermission(user.getId(), team.getId(), "ROSTER_EDIT")).isTrue();
    }

    @Test void guestCanReadPublicSeasonsOnly() {
        SecurityContextHolder.clearContext();
        assertThat(seasons.listSeasons(1).getBody()).isNotNull();
        assertThatThrownBy(() -> cabinet.listSeasons(null, null))
            .isInstanceOf(org.springframework.security.core.AuthenticationException.class);
    }

    @Autowired SeasonController seasons;

    @Test void personalProfileRequiresRoleAndEffectiveAssignmentWhileAdminCanReviewHistory() {
        assertThat(access.getUserAccess(user.getId()).getTeamScopes()).isEmpty();
        Role role = new Role();
        role.setCode(RoleCode.TEAM_REP);
        role.setNameRu("Представитель");
        em.persist(role);
        access.ensureRole(user.getId(), RoleCode.TEAM_REP, user.getId());
        assertThat(access.getUserAccess(user.getId()).getTeamScopes()).hasSize(1);
        scope.setValidTo(OffsetDateTime.now().minusMinutes(1));
        assertThat(access.getUserAccess(user.getId()).getTeamScopes()).isEmpty();
        assertThat(access.getAccessForAdministration(user.getId()).getTeamScopes()).hasSize(1);
    }

    @Autowired com.footballstats.backend.repository.UserTeamScopeRepository scopes;
    @Autowired SiteNotificationService notifications;

    @Test void teamNotificationAudienceFollowsActiveAssignment() {
        var now = OffsetDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        assertThat(scopes.findNotificationRecipients(team.getId(), now)).isEmpty();
        Role role = new Role();
        role.setCode(RoleCode.TEAM_REP);
        role.setNameRu("Представитель");
        em.persist(role);
        access.ensureRole(user.getId(), RoleCode.TEAM_REP, user.getId());
        assertThat(scopes.findNotificationRecipients(team.getId(), now)).containsExactly(scope);
        scope.setValidFrom(now.plusDays(1));
        assertThat(scopes.findNotificationRecipients(team.getId(), now)).isEmpty();
        scope.setValidFrom(null);
        scope.setValidTo(now);
        assertThat(scopes.findNotificationRecipients(team.getId(), now)).isEmpty();
        scope.setValidTo(null);
        var other = new Team();
        other.setName("Волга");
        em.persist(other);
        var duplicate = new UserTeamScope();
        duplicate.setTeam(other);
        duplicate.setUser(user);
        em.persist(duplicate);
        assertThat(scopes.findNotificationRecipients(team.getId(), now)).isEmpty();
    }

    private SiteNotificationRecipient message(AppUser target, OffsetDateTime expiry) {
        var n = new SiteNotification();
        n.setEventType("MANUAL_ANNOUNCEMENT");
        n.setTitle("Тур");
        n.setBody("Тур опубликован");
        n.setSummary("Тур опубликован");
        n.setCreatedAt(OffsetDateTime.now().minusDays(2));
        n.setExpiresAt(expiry);
        em.persist(n);
        var recipient = new SiteNotificationRecipient();
        recipient.setUser(target);
        recipient.setNotification(n);
        recipient.setDeliveredAt(n.getCreatedAt());
        em.persist(recipient);
        return recipient;
    }

    @Test void readAllLeavesExpiredAndForeignMessagesUntouched() {
        var other = new AppUser();
        other.setEmail("other@example.test");
        other.setPasswordHash("test");
        other.setName("Другой");
        em.persist(other);
        var fresh = message(user, null);
        var expired = message(user, OffsetDateTime.now().minusDays(1));
        var foreign = message(other, null);
        notifications.markAllRead(user.getId());
        em.clear();
        assertThat(em.find(SiteNotificationRecipient.class, fresh.getId()).getReadAt()).isNotNull();
        for (var item : List.of(expired, foreign)) {
            assertThat(em.find(SiteNotificationRecipient.class, item.getId()).getReadAt()).isNull();
            assertThatThrownBy(() -> notifications.acknowledge(user.getId(), item.getId()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
        }
    }

    @Test void adminCanReadAccessAndChooseTeam() {
        var auth = login("SUPER_ADMIN");
        assertThat(admin.getUserAccess(user.getId()).getBody()).isNotNull();
        assertThat(cabinet.listSeasons(team.getId(), auth).getBody()).isEmpty();
    }
}
