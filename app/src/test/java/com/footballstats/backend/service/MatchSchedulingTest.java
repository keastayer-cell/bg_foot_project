package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.*;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@org.springframework.test.context.jdbc.Sql(statements = """
    CREATE TABLE IF NOT EXISTS work.w_discipline_adjustment (
        id BIGINT PRIMARY KEY, competition_id BIGINT, player_id BIGINT, team_id BIGINT,
        new_remaining_matches INTEGER, reason VARCHAR(500), created_at TIMESTAMP WITH TIME ZONE);
    """)
class MatchSchedulingTest {
    @Autowired SeasonService seasons;
    @Autowired CompetitionService competitions;
    @Autowired TeamRepository teams;
    @Autowired TourRepository tours;
    @Autowired TourService fixtures;
    @Autowired MatchProtocolService protocols;
    @Autowired SeasonStandingsService standings;
    @Autowired EntityManager em;

    private final OffsetDateTime kickoff = OffsetDateTime.parse("2026-06-01T15:00:00+03:00");
    private Long season, first, second, a, b, c, d;

    @BeforeEach
    void setup() {
        season = seasons.createSeason("Весна", 1, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, null, List.of(), 2, 1, 1, null).getId();
        List<Long> ids = new ArrayList<>();
        for (String name : List.of("Волга", "Рубин", "Искра", "Заря")) {
            Team team = new Team();
            team.setName(name);
            ids.add(teams.save(team).getId());
        }
        a = ids.get(0);
        b = ids.get(1);
        c = ids.get(2);
        d = ids.get(3);
        seasons.replaceSeasonTeams(season, ids, null);
        competitions.createChampionship(season, "Чемпионат", null);
        seasons.initializeChampionship(season, null);
        var rounds = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "REGULAR");
        first = rounds.getFirst().getId();
        second = rounds.getLast().getId();
        flush();
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private Long create() {
        Long id = fixtures.createMatch(first, a, b, kickoff, null).getId();
        flush();
        return id;
    }

    private void change(Long id, MatchScheduleStatus status, OffsetDateTime at) {
        fixtures.updateMatchSchedule(first, id, status, at, null, "Сильный дождь", null);
        flush();
    }

    @Test void onlyIdenticalInstantsBlockEitherTeam() {
        create();
        fixtures.createMatch(second, c, d, kickoff, null);
        fixtures.createMatch(second, c, a, kickoff.plusMinutes(1), null);
        assertThatThrownBy(() -> fixtures.createMatch(second, b, d, kickoff.withOffsetSameInstant(ZoneOffset.UTC), null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("уже есть матч");
    }

    @Test void cupConflictsWithLeague() {
        create();
        var ids = List.of(a,b,c,d);
        Long cup = competitions.createCup(season, new CompetitionService.CompetitionSettings(
            "Кубок", null, 25, 18, 11, 1, 1, false, 1, false, null, true, 3, 1, 2, ids), null).id();
        competitions.draw(season, cup, ids, null);
        var tie = competitions.confirmDraw(season, cup, null).ties().getFirst();
        fixtures.createMatch(second, c, d, kickoff, null);
        assertThatThrownBy(() -> competitions.scheduleTie(season, cup, tie.id(), List.of(kickoff), null))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("уже есть матч");
    }

    @Test void rescheduleCannotDoubleBook() {
        Long id = create();
        fixtures.createMatch(second, c, a, kickoff.plusHours(1), null);
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.RESCHEDULED, kickoff.plusHours(1)))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("уже есть матч");
    }

    @Test void cancelledGameFreesTimeButCannotBeRestoredOverAnotherGame() {
        Long id = create();
        change(id, MatchScheduleStatus.CANCELLED, kickoff);
        fixtures.createMatch(second, a, c, kickoff, null);
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.SCHEDULED, kickoff))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("уже есть матч");
    }

    @Test void cancelledPairCanBeReplacedButNotCountedTwice() {
        Long id = create();
        change(id, MatchScheduleStatus.CANCELLED, kickoff);
        fixtures.createMatch(second, b, a, kickoff.plusDays(1), null);
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.SCHEDULED, kickoff))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("максимальное число");
    }

    @Test void cancellationCannotChangeKickoff() {
        Long id = create();
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.CANCELLED, kickoff.plusHours(1)))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("При отмене");
    }

    @Test void preserveFirstKickoffAndCompareInstants() {
        Long id = create();
        change(id, MatchScheduleStatus.SCHEDULED, kickoff.withOffsetSameInstant(ZoneOffset.ofHours(-3)));
        change(id, MatchScheduleStatus.RESCHEDULED, kickoff.plusDays(1));
        change(id, MatchScheduleStatus.RESCHEDULED, kickoff.plusDays(2));
        assertThat(protocols.getMatchDetails(id).match().getOriginalKickoffAt()).isEqualTo(kickoff);
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.SCHEDULED, kickoff.plusDays(2)))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Перенесён");
    }

    private void result(Long id, boolean home, boolean away, String notes) {
        protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, 0, 0, home, away,
            null, null, null, null, notes, null, null, List.of(), null, false);
        flush();
    }

    private SeasonStandingsRow row(Long team) {
        return standings.getSeasonStandings(season).rows().stream()
            .filter(r -> r.getTeam().getId().equals(team)).findFirst().orElseThrow();
    }

    @Test void refereeCanRecordNoShowBeforePublication() {
        Long id = create();
        result(id, false, true, "Неявка гостей");
        assertThat(row(a).getMatchesPlayed()).isZero();
        fixtures.publishTour(first, null);
        flush();
        assertThat(row(a).getGoalsFor()).isEqualTo(3);
        assertThat(row(a).getPoints()).isEqualTo(3);
        assertThat(row(b).getLosses()).isOne();
        var details = protocols.getMatchDetails(id);
        assertThat(details.match().getScheduleStatus()).isEqualTo(MatchScheduleStatus.TECHNICAL_RESULT);
        assertThat(details.protocol().getNotes()).isEqualTo("Неявка гостей");
        assertThat(details.events()).isEmpty();
    }

    @Test void refereeCanRecordHomeNoShowAfterPublication() {
        Long id = create();
        fixtures.publishTour(first, null);
        flush();
        result(id, true, false, "Неявка хозяев");
        assertThat(row(b).getPoints()).isEqualTo(3);
        assertThat(row(a).getGoalsAgainst()).isEqualTo(3);
        assertThatThrownBy(() -> change(id, MatchScheduleStatus.CANCELLED, kickoff))
            .hasMessageContaining("подтверждённого");
    }

    @Test void regularResultStillRequiresLineups() {
        Long id = create();
        assertThatThrownBy(() -> result(id, false, false, null))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("обе заявки");
    }

    @Test void noShowNeedsReason() {
        Long id = create();
        assertThatThrownBy(() -> result(id, true, false, "  "))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("основание");
    }

    @Test void noShowRequiresOneLoser() {
        Long id = create();
        assertThatThrownBy(() -> result(id, true, true, "Неявка"))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("обеим");
    }

    @Test void reopeningAndCorrectingResultReplacesPointsInsteadOfAddingAnotherGame() {
        Long id = create();
        fixtures.publishTour(first, null);
        flush();
        result(id, false, true, "Неявка гостей");
        assertThat(row(a).getPoints()).isEqualTo(3);
        protocols.reopenVerifiedProtocol(id, null);
        flush();
        assertThat(row(a).getMatchesPlayed()).isZero();
        assertThat(row(b).getGoalsAgainst()).isZero();
        protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, 2, 2, false, false,
            null, null, null, null, null, null, null, List.of(), null, true);
        flush();
        assertThat(row(a).getPoints()).isOne();
        assertThat(row(b).getDraws()).isOne();
        protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, 1, 2, false, false,
            null, null, null, null, null, null, null, List.of(), null, true);
        flush();
        assertThat(row(b).getPosition()).isOne();
        assertThat(row(b).getPoints()).isEqualTo(3);
        assertThat(row(b).getMatchesPlayed()).isOne();
        assertThat(row(a).getPoints()).isZero();
        assertThat(row(a).getGoalDifference()).isEqualTo(-1);
    }

    private void changeRanking(List<String> rules) {
        seasons.updateSeason(season, "Весна", 1, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, rules, List.of(), 2, 1, 1, null);
        flush();
    }

    @Test void changingCriterionReranksExistingDrawAndUnrelatedEditKeepsIt() {
        Long id = create();
        fixtures.publishTour(first, null);
        flush();
        protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, 1, 1, false, false,
            null, null, null, null, null, null, null, List.of(), null, true);
        flush();
        assertThat(row(a).getPosition()).isOne();
        changeRanking(List.of("POINTS", "AWAY_GOALS", "ALPHABETICAL"));
        assertThat(row(b).getPosition()).isOne();
        changeRanking(null);
        assertThat(row(b).getPosition()).isOne();
        assertThat(row(b).getPoints()).isOne();
        assertThat(row(a).getMatchesPlayed()).isOne();
    }

    @Test void seasonRejectsRemovingLastCriterion() {
        assertThatThrownBy(() -> changeRanking(List.of("POINTS", "ALPHABETICAL")))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("критерий");
    }
}
