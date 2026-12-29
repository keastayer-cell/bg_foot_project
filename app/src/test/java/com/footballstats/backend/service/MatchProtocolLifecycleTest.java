package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.MatchProtocolExportSnapshotRepository;
import com.footballstats.backend.repository.TourRepository;
import com.footballstats.backend.service.MatchProtocolService.PlayerProtocolStatDraft;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static com.footballstats.backend.domain.MatchProtocolStatus.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@org.springframework.test.context.jdbc.Sql(statements = """
    CREATE TABLE IF NOT EXISTS work.w_discipline_adjustment (
        id BIGINT PRIMARY KEY, competition_id BIGINT, player_id BIGINT, team_id BIGINT,
        new_remaining_matches INTEGER, reason VARCHAR(500), created_at TIMESTAMP WITH TIME ZONE);
    ALTER TABLE work.w_discipline_adjustment ADD COLUMN IF NOT EXISTS old_remaining_matches INTEGER;
    ALTER TABLE work.w_discipline_adjustment ADD COLUMN IF NOT EXISTS adjustment_type VARCHAR(24);
    """)
class MatchProtocolLifecycleTest {
    @Autowired SeasonService seasons;
    @Autowired CompetitionService competitions;
    @Autowired TourRepository tours;
    @Autowired TourService fixtures;
    @Autowired MatchProtocolService protocols;
    @Autowired MatchProtocolExportSnapshotRepository snapshots;
    @Autowired EntityManager em;
    @Autowired DisciplineCenterService center;
    @Autowired DisciplineSnapshotService discipline;
    @Autowired TeamProfileService profiles;
    @Autowired SeasonPlayerStatsService seasonStats;
    @Autowired CompetitionStatsService competitionStats;
    @Autowired PlayerManagementService players;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    Long id, home, away, scorer, visitor, competition;

    @BeforeEach void setup() {
        var at = OffsetDateTime.parse("2026-06-01T15:00:00+03:00");
        var season = seasons.createSeason("Весна", 1, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, null, List.of(), 2, 1, 1, null).getId();
        var ids = List.of("Волга", "Рубин", "Заря", "Искра").stream().map(name -> {
            var team = new Team();
            team.setName(name);
            em.persist(team);
            return team.getId();
        }).toList();
        home = ids.get(0);
        away = ids.get(1);
        seasons.replaceSeasonTeams(season, ids, null);
        competition = competitions.createChampionship(season, "Чемпионат", null).id();
        seasons.initializeChampionship(season, null);
        var tour = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "REGULAR").getFirst();
        var match = fixtures.createMatch(tour.getId(), home, away, at, null);
        id = match.getId();
        for (Team team : List.of(match.getHomeTeam(), match.getAwayTeam())) {
            var player = new Player();
            player.setFullName("Игрок " + team.getName());
            em.persist(player);
            if (team.getId().equals(home)) scorer = player.getId();
            else visitor = player.getId();
            var lineup = new MatchLineup();
            lineup.setMatch(match);
            lineup.setTeam(team);
            lineup.setSubmittedAt(at);
            em.persist(lineup);
            var entry = new MatchLineupPlayer();
            entry.setLineup(lineup);
            entry.setPlayer(player);
            entry.setStarter(team.getId().equals(home));
            em.persist(entry);
        }
        fixtures.publishTour(tour.getId(), null);
        flush();
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private void save(MatchProtocolStatus status, boolean admin, int goals, PlayerProtocolStatDraft... stats) {
        protocols.upsertProtocol(id, status, goals, 0, false, false, null, null, null, null,
            null, null, null, List.of(stats), null, admin);
        flush();
    }

    @Test void guestsStayOnThisProtocolAndCanBeReplaced() throws Exception {
        var names = new MatchProtocolService.GuestReferees(" Иванов   Иван ", "Пётр Волков", "Лев Орлов");
        protocols.upsertProtocol(id, FINISHED, 0, 0, false, false, null, null, null, null,
            null, null, null, List.of(), null, false, names);
        flush();
        var data = protocols.getMatchDetails(id);
        assertThat(data.protocol().getChiefRefereeName()).isEqualTo("Иванов Иван");
        assertThat(data.protocol().getChiefReferee()).isNull();
        assertThat(data.availableReferees()).isEmpty();
        protocols.upsertProtocol(id, VERIFIED, 0, 0, false, false, null, null, null, null,
            null, null, null, List.of(), null, false, names);
        flush();
        var exported = protocols.getVerifiedMatchProtocolExport(id);
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(MatchProtocolPdf.render("Лига", exported))) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc))
                .contains("Иванов Иван", "Пётр Волков", "Лев Орлов");
        }
        save(VERIFIED, true, 0);
        assertThat(protocols.getVerifiedMatchProtocolExport(id).referees()).allMatch(r -> r.name() == null);
    }

    @Test void disallowsRepeatingGuestInTwoRoles() {
        assertThatThrownBy(() -> protocols.upsertProtocol(id, FINISHED, 0, 0, false, false, null, null, null, null,
            null, null, null, List.of(), null, false,
            new MatchProtocolService.GuestReferees("Пётр Волков", "петр   Волков", null)))
            .hasMessageContaining("две позиции");
    }

    @Test void archiveIncludesCupAndPlayoffWithoutDeletingSnapshots() {
        var game = em.find(TourMatch.class, id);
        var season = game.getTour().getSeason();
        var seasonId = season.getId();
        assertThat(protocols.protocolSummary(seasonId).getFirst().pending()).hasSize(1);
        save(VERIFIED, false, 0);
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, "regular")).hasSize(1);
        game = em.find(TourMatch.class, id);
        game.getTour().setStageType("PLAYOFF");
        flush();
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, "playoff")).hasSize(1);
        var cup = new Competition();
        cup.setName("Открытый");
        cup.setSeason(em.find(Season.class, seasonId));
        cup.setType(CompetitionType.CUP);
        em.persist(cup);
        var key = "cup-" + cup.getId();
        var tour = em.find(TourMatch.class, id).getTour();
        tour.setStageType("CUP");
        tour.setCompetition(cup);
        flush();
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, "regular")).isEmpty();
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, key)).hasSize(1);
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, null)).hasSize(1);
        assertThat(protocols.protocolSummary(seasonId).getFirst().verified()).isEqualTo(1);
        em.find(TourMatch.class, id).setScheduleStatus(MatchScheduleStatus.CANCELLED);
        flush();
        assertThat(protocols.protocolSummary(seasonId)).isEmpty();
        assertThat(protocols.getSeasonProtocolExportMatches(seasonId, null)).isEmpty();
        assertThat(snapshots.findByMatchId(id)).isPresent();
    }

    @Test void replacesEventsAndSnapshotOnCorrection() {
        var first = new PlayerProtocolStatDraft(home, scorer, 2, 2, 0);
        save(FINISHED, false, 2, first);
        assertThat(snapshots.findByMatchId(id)).isEmpty();
        save(VERIFIED, false, 2, first);
        assertThat(protocols.getMatchDetails(id).events()).extracting(MatchEvent::getEventType)
            .containsExactly(MatchEventType.GOAL, MatchEventType.GOAL, MatchEventType.YELLOW_CARD, MatchEventType.SECOND_YELLOW_RED);
        assertThat(snapshots.findByMatchId(id)).isPresent();
        save(VERIFIED, true, 1, new PlayerProtocolStatDraft(home, scorer, 1, 1, 1));
        assertThat(protocols.getMatchDetails(id).events()).extracting(MatchEvent::getEventType)
            .containsExactly(MatchEventType.GOAL, MatchEventType.YELLOW_CARD, MatchEventType.RED_CARD);
        assertThat(protocols.getVerifiedMatchProtocolExport(id).homeScore()).isEqualTo(1);
    }

    @Test void refereeCannotOverwriteVerified() {
        save(VERIFIED, false, 0);
        assertThatThrownBy(() -> save(FINISHED, false, 0)).isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("403");
    }

    @Test void reopeningRemovesSnapshotAndLetsRefereeCorrect() {
        save(VERIFIED, false, 0);
        protocols.reopenVerifiedProtocol(id, null);
        flush();
        assertThat(snapshots.findByMatchId(id)).isEmpty();
        var data = protocols.getMatchDetails(id);
        assertThat(data.protocol().getStatus()).isEqualTo(FINISHED);
        assertThat(profiles.getTeamProfile(home).summary().matchesPlayed()).isZero();
        assertThat(data.match().getScheduleStatus()).isEqualTo(MatchScheduleStatus.SCHEDULED);
        save(VERIFIED, false, 1, new PlayerProtocolStatDraft(home, scorer, 1, 0, 0));
        assertThat(protocols.getVerifiedMatchProtocolExport(id).homeScore()).isEqualTo(1);
    }

    @Test void rejectsWrongScore() {
        assertThatThrownBy(() -> save(VERIFIED, false, 2, new PlayerProtocolStatDraft(home, scorer, 1, 0, 0)))
            .hasMessageContaining("Сумма голов");
    }

    @Test void bestPlayerMustBelongToMatchLineup() {
        var outsider = new Player();
        outsider.setFullName("Другой игрок");
        em.persist(outsider);
        assertThatThrownBy(() -> protocols.upsertProtocol(id, VERIFIED, 0, 0, false, false, outsider.getId(),
            null, null, null, null, null, null, List.of(), null, false))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Лучший игрок");
    }

    @Test void acceptsBestPlayerFromMatchLineup() {
        protocols.upsertProtocol(id, VERIFIED, 0, 0, false, false, scorer,
            null, null, null, null, null, null, List.of(), null, false);
        flush();
        assertThat(em.find(TourMatch.class, id).getProtocol().getBestPlayer().getId()).isEqualTo(scorer);
    }

    @Test void rejectsWrongTeam() {
        assertThatThrownBy(() -> save(VERIFIED, false, 1, new PlayerProtocolStatDraft(home, visitor, 1, 0, 0)))
            .hasMessageContaining("включенных");
    }

    @Test void rejectsDuplicate() {
        var row = new PlayerProtocolStatDraft(home, scorer, 1, 0, 0);
        assertThatThrownBy(() -> save(VERIFIED, false, 2, row, row)).hasMessageContaining("повторяться");
    }

    @Test void rejectsTwoDismissals() {
        assertThatThrownBy(() -> save(VERIFIED, false, 0, new PlayerProtocolStatDraft(home, scorer, 0, 2, 1)))
            .hasMessageContaining("Вторая ЖК");
    }

    @Test void countsPenaltyOnceAndOwnGoalForOpponentOnly() throws Exception {
        var row = new PlayerProtocolStatDraft(home, scorer, 2, 0, 0, 1, 1, 0);
        var own = new PlayerProtocolStatDraft(away, visitor, 0, 0, 0, 0, 0, 1);
        save(VERIFIED, false, 3, row, own);
        var summary = profiles.getTeamProfile(home).summary();
        assertThat(summary.goalsFor()).isEqualTo(3);
        assertThat(summary.matchesPlayed()).isOne();
        assertThat(profiles.getTeamProfile(away).summary().goalsAgainst()).isEqualTo(3);
        assertThat(players.getPlayer(scorer).goals()).isEqualTo(2);
        assertThat(players.getPlayer(visitor).goals()).isZero();
        assertThat(competitionStats.playerStats(competition)).extracting(CompetitionStatsService.PlayerStats::goals)
            .containsExactly(2);
        var data = protocols.getMatchDetails(id);
        assertThat(data.events()).extracting(MatchEvent::getEventType)
            .containsExactlyInAnyOrder(MatchEventType.GOAL, MatchEventType.PENALTY_GOAL,
                MatchEventType.MISSED_PENALTY, MatchEventType.OWN_GOAL);
        var exported = protocols.getVerifiedMatchProtocolExport(id);
        var seasonId = data.match().getTour().getSeason().getId();
        var archived = protocols.getSeasonProtocolExportMatches(seasonId, null).stream()
            .filter(item -> id.equals(item.matchId())).findFirst().orElseThrow();
        assertThat(archived.pdf().counts()).isEqualTo(exported.pdf().counts());
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(MatchProtocolPdf.render("Лига", exported))) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc))
                .contains("С пенальти: 1", "Не забил пен.: 1", "Автогол: 1", "3:0");
        }
        assertThat(exported.teams())
            .flatExtracting(team -> team.players()).extracting(player -> player.goals()).containsExactlyInAnyOrder(2, 0);
    }

    @Test void rejectsDoubleCountedPenalty() {
        assertThatThrownBy(() -> save(VERIFIED, false, 2, new PlayerProtocolStatDraft(home, scorer, 1, 0, 0, 1, 0, 0)))
            .hasMessageContaining("Сумма голов");
    }

    @Test void rejectsMorePenaltiesThanGoals() {
        assertThatThrownBy(() -> save(VERIFIED, false, 1, new PlayerProtocolStatDraft(home, scorer, 1, 0, 0, 2, 0, 0)))
            .hasMessageContaining("пенальти");
    }

    @Test void technicalResultCannotContainMissedPenalty() {
        var row = new PlayerProtocolStatDraft(home, scorer, 0, 0, 0, 0, 1, 0);
        assertThatThrownBy(() -> protocols.upsertProtocol(id, VERIFIED, 3, 0, false, true,
            null, null, null, null, "Неявка", null, null, List.of(row), null, true))
            .isInstanceOf(ResponseStatusException.class);
    }

    private void decision(int number, Long player, Long team, int remaining, int hoursBefore) {
        jdbc.update("""
            INSERT INTO work.w_discipline_adjustment
              (id, competition_id, player_id, team_id, new_remaining_matches, reason, created_at)
            VALUES (?, ?, ?, ?, ?, 'Решение судьи', ?)
            """, number, competition, player, team, remaining,
            OffsetDateTime.parse("2026-06-01T15:00:00+03:00").minusHours(hoursBefore));
    }

    @Test void newlySuspendedStarterBlocksConfirmationButAllowsDraft() {
        save(FINISHED, false, 0);
        decision(1, scorer, home, 1, 1);
        assertThatThrownBy(() -> save(VERIFIED, false, 0))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Дисквалификация");
        assertThat(snapshots.findByMatchId(id)).isEmpty();
    }

    @Test void suspendedSubstituteAlsoBlocksScoreOnlyConfirmation() {
        decision(1, visitor, away, 1, 1);
        assertThatThrownBy(() -> save(VERIFIED, true, 1)).hasMessageContaining("Дисквалификация");
    }

    @Test void refereeDecisionBeforeKickoffRestoresEligibility() {
        decision(1, scorer, home, 2, 3);
        decision(2, scorer, home, 0, 1);
        save(VERIFIED, false, 0);
        assertThat(snapshots.findByMatchId(id)).isPresent();
    }

    @Test void laterDecisionDoesNotBlockAnEarlierGame() {
        decision(1, scorer, home, 1, -1);
        save(VERIFIED, false, 0);
        assertThat(snapshots.findByMatchId(id)).isPresent();
    }

    @Test void technicalResultAllowedAndServesOneMatch() {
        decision(1, visitor, away, 2, 1);
        protocols.upsertProtocol(id, VERIFIED, 3, 0, false, true,
            null, null, null, null, "Неявка", null, null, List.of(), null, false);
        flush();
        assertThat(center.suspendedForMatch(competition, id, home, away).get(visitor).suspensionMatchesRemaining()).isEqualTo(2);
        assertThat(discipline.players(competition).getFirst().get("remaining_matches")).isEqualTo(1);
        protocols.reopenVerifiedProtocol(id, null);
        flush();
        assertThat(discipline.players(competition).getFirst().get("remaining_matches")).isEqualTo(2);
    }

    @Test void cannotChangeLineupOnVerifiedProtocol() {
        save(VERIFIED, false, 0);
        assertThatThrownBy(() -> protocols.upsertLineup(id, home, List.of(), List.of(), null, true))
            .hasMessageContaining("откройте подтверждённый протокол");
    }

    @Test void staleAdjustmentDoesNotOverwriteAnotherDecision() {
        decision(1, scorer, home, 2, 1);
        assertThatThrownBy(() -> center.adjust(competition, scorer, home, 1, 0, "Пересмотр", 1L))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test void adjustmentCannotMoveBanToAnotherTeam() {
        decision(1, scorer, home, 2, 1);
        assertThatThrownBy(() -> center.adjust(competition, scorer, away, 2, 1, "Пересмотр", 1L))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test void transferCombinesPlayerStatsButKeepsBothClubNames() {
        save(VERIFIED, false, 1, new PlayerProtocolStatDraft(home, scorer, 1, 1, 0));
        var game = em.find(TourMatch.class, id);
        var seasonId = game.getTour().getSeason().getId();
        game.getHomeTeam().setShortName("ВЛГ");
        game.getAwayTeam().setShortName(null);
        var next = new TourMatch();
        next.setTour(game.getTour());
        next.setHomeTeam(game.getAwayTeam());
        next.setAwayTeam(game.getHomeTeam());
        next.setKickoffAt(game.getKickoffAt().plusWeeks(1));
        em.persist(next);
        var protocol = new MatchProtocol();
        protocol.setMatch(next);
        protocol.setHomeScore(1);
        protocol.setAwayScore(0);
        protocol.setStatus(VERIFIED);
        em.persist(protocol);
        var event = new MatchEvent();
        event.setMatch(next);
        event.setTeam(next.getHomeTeam());
        event.setPlayer(em.find(Player.class, scorer));
        event.setEventType(MatchEventType.PENALTY_GOAL);
        event.setSortOrder(1);
        em.persist(event);
        flush();
        var rows = seasonStats.getSeasonPlayerStats(seasonId);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().teamShortName()).isEqualTo("ВЛГ, Рубин");
        assertThat(rows.getFirst().goals()).isEqualTo(2);
        assertThat(rows.getFirst().yellowCards()).isOne();
        var byCompetition = competitionStats.playerStats(competition);
        assertThat(byCompetition).hasSize(1);
        assertThat(byCompetition.getFirst().teamNames()).isEqualTo("ВЛГ, Рубин");
        assertThat(players.getPlayer(scorer).goals()).isEqualTo(2);
        assertThat(profiles.getTeamProfile(home).summary().wins()).isOne();
        assertThat(profiles.getTeamProfile(away).summary().wins()).isOne();
        protocols.reopenVerifiedProtocol(id, null);
        flush();
        assertThat(players.getPlayer(scorer).goals()).isOne();
        assertThat(competitionStats.playerStats(competition).getFirst().teamNames()).isEqualTo("Рубин");
        assertThat(seasonStats.getSeasonPlayerStats(seasonId).getFirst().yellowCards()).isZero();
        assertThat(profiles.getTeamProfile(home).summary().wins()).isZero();
        assertThat(profiles.getTeamProfile(home).summary().matchesPlayed()).isOne();
    }
}
