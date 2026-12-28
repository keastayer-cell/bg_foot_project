package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.*;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@org.springframework.test.context.jdbc.Sql(statements = """
    CREATE TABLE IF NOT EXISTS work.w_discipline_adjustment (id BIGINT PRIMARY KEY, competition_id BIGINT, player_id BIGINT, team_id BIGINT, new_remaining_matches INTEGER, reason VARCHAR(500), created_at TIMESTAMP WITH TIME ZONE)
    """)
class TransferLifecycleTest {
    @Autowired EntityManager em;
    @Autowired SeasonPlayerService rosters;
    @Autowired SeasonApplicationService applications;
    @Autowired SeasonApplicationPlayerRepository rows;
    @Autowired PlayerTeamRepository memberships;
    @Autowired TeamRepTransferService transfers;
    @Autowired DisciplineSnapshotService discipline;
    @Autowired JdbcTemplate jdbc;

    final Season season = new Season();
    final Player player = new Player();
    final TeamRepTransferService.TransferActor admin = new TeamRepTransferService.TransferActor(99L, false, true, false);
    Team source, target;

    @BeforeEach
    void setup() {
        season.setName("Сезон");
        season.setStatus(SeasonStatus.ACTIVE);
        em.persist(season);
        source = team("Волга");
        target = team("Рубин");
        player.setFullName("Иван Иванов");
        em.persist(player);
        membership(player, source);
        assignment(source, true);
        em.flush();
    }

    private Team team(String name) {
        Team team = new Team();
        team.setName(name);
        em.persist(team);
        SeasonTeam member = new SeasonTeam();
        member.setSeason(season);
        member.setTeam(team);
        em.persist(member);
        return team;
    }

    private void membership(Player p, Team team) {
        PlayerTeam club = new PlayerTeam();
        club.setPlayer(p);
        club.setTeam(team);
        em.persist(club);
    }

    private SeasonPlayer assignment(Team team, boolean active) {
        SeasonPlayer item = new SeasonPlayer();
        item.setSeason(season);
        item.setTeam(team);
        item.setPlayer(player);
        item.setActive(active);
        em.persist(item);
        return item;
    }

    private SeasonApplication application(Team team) {
        SeasonApplication app = new SeasonApplication();
        app.setSeason(season);
        app.setTeam(team);
        app.setStatus(SeasonApplicationStatus.APPROVED);
        em.persist(app);
        if (team == source) {
            SeasonApplicationPlayer row = new SeasonApplicationPlayer();
            row.setPlayer(player);
            row.setApplication(app);
            em.persist(row);
        }
        return app;
    }

    private void move(Team from, Team to) {
        rosters.transferSeasonPlayer(season.getId(), player.getId(), from.getId(), to.getId(), 99L);
        em.flush();
    }

    @Test
    void bothApprovedApplicationsFollowTransferAndReturn() {
        var a = application(source);
        var b = application(target);
        move(source, target);
        assertThat(rows.findAllDetailedByApplicationId(a.getId())).isEmpty();
        assertThat(rows.findAllDetailedByApplicationId(b.getId())).extracting(r -> r.getPlayer().getId()).containsExactly(player.getId());
        move(target, source);
        assertThat(rows.findAllDetailedByApplicationId(b.getId())).isEmpty();
        assertThat(rows.findAllDetailedByApplicationId(a.getId())).hasSize(1);
    }

    @Test
    void editingApprovedRosterAfterTransferKeepsIncomingPlayerAndRejectsOverflow() {
        season.setMaxRosterSize(2);
        application(source);
        application(target);
        move(source, target);
        Player extra = new Player();
        extra.setFullName("Андрей Смирнов");
        em.persist(extra);
        membership(extra, target);
        applications.addPlayers(99L, season.getId(), List.of(extra.getId()), target.getId(), true);
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId())).containsExactly(player.getId());
        var pending = applications.submit(99L, season.getId(), target.getId(), true);
        applications.approve(99L, pending.applicationId(), null);
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId()))
            .containsExactlyInAnyOrder(extra.getId(), player.getId());

        Player overflow = new Player();
        overflow.setFullName("Олег Зотов");
        em.persist(overflow);
        assertThatThrownBy(() -> applications.addPlayers(99L, season.getId(),
            List.of(overflow.getId()), target.getId(), true))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("максимальный размер");
    }

    @Test
    void replacementCountsOnlyFinalDistinctPlayers() {
        season.setMaxRosterSize(2);
        Player other = new Player();
        other.setFullName("Пётр Петров");
        em.persist(other);
        membership(other, source);
        rosters.replaceSeasonPlayers(source.getId(), season.getId(), List.of(player.getId(), other.getId(), other.getId()), 99L);
        assertThat(rosters.countActiveSeasonPlayers(source.getId(), season.getId())).isEqualTo(2);
    }

    @Test
    void returningToInactiveSeasonRowDoesNotDuplicateIt() {
        var old = assignment(target, false);
        move(source, target);
        assertThat(old.isActive()).isTrue();
        assertThat(rosters.getActiveAssignmentForSeason(season.getId(), player.getId()).getId()).isEqualTo(old.getId());
    }

    @Test
    void sameDayReturnKeepsValidUniqueClubPeriods() {
        move(source, target);
        move(target, source);
        var history = memberships.findHistoryByPlayerId(player.getId());
        assertThat(history).allMatch(m -> m.getValidTo() == null || !m.getValidTo().isBefore(m.getValidFrom()));
        assertThat(history).extracting(m -> List.of(m.getTeam().getId(), m.getValidFrom())).doesNotHaveDuplicates();
        assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).singleElement()
            .satisfies(m -> assertThat(m.getTeam()).isEqualTo(source));
    }

    @Test
    void revocationKeepsTheTeamAtTimeOfSuspensionDecision() {
        var competition = new Competition();
        competition.setName("Кубок");
        competition.setSeason(season);
        competition.setType(CompetitionType.CUP);
        em.persist(competition);
        var request = new SeasonTransferRequest();
        request.setPlayer(player);
        request.setSeason(season);
        request.setFromTeam(source);
        request.setToTeam(target);
        request.setRequestedByUserId(99L);
        em.persist(request);
        transfers.approveTransferRequest(admin, request.getId(), null);
        var approved = request.getProcessedAt().minusDays(1);
        request.setApprovedAt(approved);
        transfers.revokeTransferRequest(admin, request.getId(), null);
        em.flush();
        jdbc.update("INSERT INTO work.w_discipline_adjustment (id, competition_id, player_id, team_id, new_remaining_matches, reason, created_at) VALUES (1,?,?,?,?,?,?)",
            competition.getId(), player.getId(), target.getId(), 1, "Остаток", approved.plusHours(1));
        var result = discipline.players(competition.getId()).getFirst();
        assertThat(result.get("team_id")).isEqualTo(source.getId());
        assertThat(result.get("remaining_matches")).isEqualTo(1);
    }

    private void release(Team team) {
        applications.removePlayer(99L, season.getId(), player.getId(), team.getId(), true);
        assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).isEmpty();
        assertThat(rosters.getActiveAssignmentForSeason(season.getId(), player.getId())).isNull();
    }

    private void draft(Team team) {
        var view = applications.addPlayers(99L, season.getId(), List.of(player.getId()), team.getId(), true);
        assertThat(view.players()).anyMatch(p -> p.id().equals(player.getId()) && !p.admitted() && p.selectedForSeason());
        assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).isEmpty();
    }

    private Long submit(Team team) {
        return applications.submit(99L, season.getId(), team.getId(), true).applicationId();
    }

    @Test
    void freeAgentCanReturnAndChangeClubsRepeatedlyOutsideTransferWindow() {
        season.setTransferWindowEndDate(LocalDate.now().minusDays(1));
        season.setApplicationDeadline(LocalDate.now());
        application(source);
        release(source);
        for (Team destination : List.of(target, source, target)) {
            draft(destination);
            Long id = submit(destination);
            assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).isEmpty();
            applications.approve(99L, id, null);
            assertThat(rosters.getActiveAssignmentForSeason(season.getId(), player.getId()).getTeam()).isEqualTo(destination);
            release(destination);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work.w_free_agent_event WHERE player_id=?",
            Integer.class, player.getId())).isEqualTo(7);
    }

    @Test
    void onlySubmissionReservesAnAgentAndReturnReleasesReservation() {
        application(source);
        release(source);
        draft(target);
        draft(source);
        var id = submit(target);
        applications.returnToTeam(99L, id, "Уточнить данные");
        submit(source);
        assertThatThrownBy(() -> submit(target)).isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("на проверке");
    }

    @Test
    void deletingUnapprovedCandidateDoesNotReleaseAnotherClubsPlayer() {
        application(source);
        release(source);
        draft(target);
        draft(source);
        applications.approve(99L, submit(source), null);
        applications.removePlayer(99L, season.getId(), player.getId(), target.getId(), true);
        assertThat(rosters.getActiveAssignmentForSeason(season.getId(), player.getId()).getTeam()).isEqualTo(source);
    }

    @Test
    void rejectedSupplementDoesNotRevokeAdmittedPlayersOrBlockNewApplications() {
        application(source);
        release(source);
        var other = new Player();
        other.setFullName("Игрок основы");
        em.persist(other);
        membership(other, target);
        applications.addPlayers(99L, season.getId(), List.of(other.getId()), target.getId(), true);
        applications.approve(99L, submit(target), null);
        draft(target);
        var pending = submit(target);
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId())).containsExactly(other.getId());
        applications.reject(99L, pending, "Нужна фотография");
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId())).containsExactly(other.getId());
        assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).isEmpty();
        draft(source);
        applications.approve(99L, submit(source), null);
    }

    @Test
    void closedApplicationDeadlineBlocksFreeAgentsEvenWithOpenTransferWindow() {
        application(source);
        release(source);
        season.setApplicationDeadline(LocalDate.now().minusDays(1));
        assertThatThrownBy(() -> draft(target)).isInstanceOf(ResponseStatusException.class).hasMessageContaining("истек");
    }

    @Test
    void freeAgentBanPausesAndFollowsTheApprovedTeam() {
        var cup = new Competition();
        cup.setSeason(season);
        cup.setName("Кубок");
        cup.setType(CompetitionType.CUP);
        em.persist(cup);
        jdbc.update("INSERT INTO work.w_discipline_adjustment (id, competition_id, player_id, team_id, new_remaining_matches, reason, created_at) VALUES (2,?,?,?,?,?,?)",
            cup.getId(), player.getId(), source.getId(), 2, "Решение", java.time.OffsetDateTime.now().minusDays(1));
        application(source);
        release(source);
        draft(target);
        applications.approve(99L, submit(target), null);
        em.flush();
        var state = discipline.players(cup.getId()).getFirst();
        assertThat(state.get("team_id")).isEqualTo(target.getId());
        assertThat(state.get("remaining_matches")).isEqualTo(2);
    }

    private UserTeamScope representative(boolean canEdit) {
        AppUser rep = new AppUser();
        rep.setEmail("representative@example.test");
        rep.setName("Представитель");
        rep.setPasswordHash("test");
        em.persist(rep);
        UserTeamScope scope = new UserTeamScope();
        scope.setUser(rep);
        scope.setTeam(source);
        scope.setCanEditApplication(canEdit);
        scope.setValidFrom(java.time.OffsetDateTime.now().minusDays(1));
        em.persist(scope);
        return scope;
    }

    @Test
    void representativeCanReleaseImmediatelyOnlyFromOwnClub() {
        application(source);
        Long rep = representative(true).getUser().getId();
        var result = applications.removePlayer(rep, season.getId(), player.getId(), target.getId(), false);
        assertThat(result.teamId()).isEqualTo(source.getId());
        assertThat(result.players()).isEmpty();
        assertThat(memberships.findByPlayer_IdAndActiveTrue(player.getId())).isEmpty();
    }

    @Test
    void representativeWithoutApplicationPermissionCannotRelease() {
        application(source);
        Long rep = representative(false).getUser().getId();
        assertThatThrownBy(() -> applications.removePlayer(rep, season.getId(), player.getId(), source.getId(), false))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThat(rosters.getActivePlayerIds(source.getId(), season.getId())).containsExactly(player.getId());
    }

    @Test
    void transferDuringReviewDoesNotDisappearOnApproval() {
        var newcomer = new Player();
        newcomer.setFullName("Кандидат");
        em.persist(newcomer);
        applications.addPlayers(99L, season.getId(), List.of(newcomer.getId()), target.getId(), true);
        var pending = submit(target);
        move(source, target);
        applications.approve(99L, pending, null);
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId()))
            .containsExactlyInAnyOrder(newcomer.getId(), player.getId());
        assertThat(rows.findAllDetailedByApplicationId(pending)).hasSize(2);
    }

    @Test
    void removingLastDraftCandidateDoesNotRestoreTheSelection() {
        var empty = applications.removePlayer(99L, season.getId(), player.getId(), source.getId(), true);
        assertThat(empty.players()).noneMatch(p -> p.selectedForSeason());
        assertThat(empty.applicationSubmittable()).isFalse();
        assertThatThrownBy(() -> submit(source)).isInstanceOf(ResponseStatusException.class);
    }

    private Long requestMove(Team from, Team to) {
        return transfers.createTransferRequest(admin, season.getId(), from.getId(), to.getId(), player.getId(), null)
            .requests().getFirst().id();
    }

    @Test
    void closedWindowBlocksDecisionsButAllowsRequesterWithdrawal() {
        application(source);
        Long id = requestMove(source, target);
        season.setTransferWindowEndDate(LocalDate.now().minusDays(1));
        var pending = transfers.getSeasonTransfers(admin, season.getId()).requests().getFirst();
        assertThat(pending.canApprove()).isFalse();
        assertThat(pending.canReject()).isFalse();
        assertThat(pending.canRevoke()).isTrue();
        assertThatThrownBy(() -> transfers.rejectTransferRequest(admin, id, "Окно закрыто"))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Окно трансферов закрыто");
        assertThatThrownBy(() -> transfers.approveTransferRequest(admin, id, null))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Окно трансферов закрыто");
        var result = transfers.revokeTransferRequest(admin, id, null);
        assertThat(result.requests().getFirst().status()).isEqualTo(SeasonTransferStatus.REVOKED);
    }

    @Test
    void cannotUndoTransferAfterNewClubSubmittedLineup() {
        application(source);
        Long id = requestMove(source, target);
        transfers.approveTransferRequest(admin, id, null);
        var tour = new Tour();
        tour.setName("Тур");
        tour.setSeason(season);
        tour.setRoundNumber(1);
        em.persist(tour);
        var match = new TourMatch();
        match.setTour(tour);
        match.setHomeTeam(target);
        match.setAwayTeam(source);
        match.setKickoffAt(java.time.OffsetDateTime.now().plusDays(1));
        em.persist(match);
        var lineup = new MatchLineup();
        lineup.setMatch(match);
        lineup.setTeam(target);
        lineup.setSubmittedAt(java.time.OffsetDateTime.now());
        em.persist(lineup);
        var entry = new MatchLineupPlayer();
        entry.setPlayer(player);
        entry.setLineup(lineup);
        em.persist(entry);
        em.flush();
        assertThat(transfers.getSeasonTransfers(admin, season.getId()).requests().getFirst().canRevoke()).isFalse();
        assertThatThrownBy(() -> transfers.revokeTransferRequest(admin, id, null)).hasMessageContaining("заявку на матч");
    }

    @Test
    void releaseClosesPendingRequestAndAllowsNewClubToNegotiate() {
        application(source);
        Long old = requestMove(source, target);
        release(source);
        var closed = transfers.getSeasonTransfers(admin, season.getId()).requests().getFirst();
        assertThat(closed.id()).isEqualTo(old);
        assertThat(closed.status()).isEqualTo(SeasonTransferStatus.REVOKED);
        assertThat(closed.decisionComment()).contains("отзаявке");
        assertThat(closed.canApprove()).isFalse();
        assertThat(closed.canRevoke()).isFalse();
        Team third = team("Олимп");
        draft(third);
        applications.approve(99L, submit(third), null);
        assertThat(requestMove(third, target)).isNotEqualTo(old);
    }

    @Test
    void newRegistrationInSourceDoesNotRestoreOldRequest() {
        application(source);
        var old = requestMove(source, target);
        release(source);
        draft(source);
        applications.approve(99L, submit(source), null);
        assertThatThrownBy(() -> transfers.approveTransferRequest(admin, old, null))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("уже обработана");
        assertThat(rosters.getActivePlayerIds(source.getId(), season.getId())).containsExactly(player.getId());
    }

    @Test
    void newRegistrationInTargetCannotBeUndoneByOldTransfer() {
        application(source);
        application(target);
        var old = requestMove(source, target);
        var approved = transfers.approveTransferRequest(admin, old, null).requests().getFirst();
        assertThat(approved.canRevoke()).isTrue();
        release(target);
        assertThat(transfers.getSeasonTransfers(admin, season.getId()).requests().getFirst().canRevoke()).isFalse();
        draft(target);
        applications.approve(99L, submit(target), null);
        var history = transfers.getSeasonTransfers(admin, season.getId()).requests().getFirst();
        assertThat(history.status()).isEqualTo(SeasonTransferStatus.APPROVED);
        assertThat(history.canRevoke()).isFalse();
        assertThatThrownBy(() -> transfers.revokeTransferRequest(admin, old, null))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409").hasMessageContaining("отзаявлен");
        assertThat(rosters.getActivePlayerIds(target.getId(), season.getId())).containsExactly(player.getId());
    }

    @Test
    void earlierReleaseDoesNotBlockReversalOfLaterTransfer() {
        application(source);
        release(source);
        draft(source);
        applications.approve(99L, submit(source), null);
        var id = requestMove(source, target);
        assertThat(transfers.approveTransferRequest(admin, id, null).requests().getFirst().canRevoke()).isTrue();
        transfers.revokeTransferRequest(admin, id, null);
        assertThat(rosters.getActivePlayerIds(source.getId(), season.getId())).containsExactly(player.getId());
    }
}
