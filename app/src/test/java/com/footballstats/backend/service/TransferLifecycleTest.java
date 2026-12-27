package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.*;
import jakarta.persistence.EntityManager;
import java.util.List;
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
        jdbc.update("INSERT INTO work.w_discipline_adjustment VALUES (1,?,?,?,?,?,?)",
            competition.getId(), player.getId(), target.getId(), 1, "Остаток", approved.plusHours(1));
        var result = discipline.players(competition.getId()).getFirst();
        assertThat(result.get("team_id")).isEqualTo(source.getId());
        assertThat(result.get("remaining_matches")).isEqualTo(1);
    }
}
