package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@org.springframework.test.context.jdbc.Sql(statements = """
    CREATE TABLE IF NOT EXISTS work.w_discipline_adjustment (
        id BIGINT PRIMARY KEY, competition_id BIGINT, player_id BIGINT, team_id BIGINT,
        new_remaining_matches INTEGER, reason VARCHAR(500), created_at TIMESTAMP WITH TIME ZONE);
    """)
class SeasonLifecycleTest {
    @Autowired SeasonService seasons;
    @Autowired SeasonPlayoffService playoffs;
    @Autowired CompetitionService competitions;
    @Autowired EntityManager em;

    private Season create(String name, SeasonStatus status) {
        return seasons.createSeason(name, 1, false, null, null, status, 25, 11, null, null,
            false, null, null, List.of(), 3, 1, 2, null);
    }

    private Season change(Season season, SeasonStatus status) {
        return seasons.updateSeason(season.getId(), season.getName(), 1, false, null, null, status,
            25, 11, null, null, false, null, null, List.of(), 3, 1, 2, null);
    }

    @Test void draftCanBePreparedAndActivatedAfterClosingPreviousSeason() {
        var current = create("2026", SeasonStatus.ACTIVE);
        var next = create("2027", null);
        assertThat(next.getStatus()).isEqualTo(SeasonStatus.DRAFT);
        var championship = competitions.createChampionship(next.getId(), "Лига", null);
        change(current, SeasonStatus.CLOSED);
        change(next, SeasonStatus.ACTIVE);
        em.flush();
        em.clear();
        assertThat(competitions.getCompetition(championship.id()).getStatus()).isEqualTo("ACTIVE");
        assertThat(seasons.listActiveSeasons()).extracting(Season::getStatus)
            .containsExactlyInAnyOrder(SeasonStatus.ACTIVE, SeasonStatus.CLOSED);
        assertThat(seasons.getSeason(current.getId()).getStatus()).isEqualTo(SeasonStatus.CLOSED);
    }

    @Test void cannotCreateSecondActiveSeason() {
        create("2026", SeasonStatus.ACTIVE);
        assertThatThrownBy(() -> create("2027", SeasonStatus.ACTIVE)).hasMessageContaining("активный сезон");
    }

    @Test void cannotActivateWhileAnotherSeasonIsActive() {
        create("2026", SeasonStatus.ACTIVE);
        var next = create("2027", SeasonStatus.DRAFT);
        assertThatThrownBy(() -> change(next, SeasonStatus.ACTIVE)).hasMessageContaining("активный сезон");
    }

    @Test void cannotSkipCompletionByRevertingToDraft() {
        var current = create("2026", SeasonStatus.ACTIVE);
        assertThatThrownBy(() -> change(current, SeasonStatus.DRAFT)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> seasons.deactivateSeason(current.getId(), null)).hasMessageContaining("черновик");
    }

    @Test void unfinishedChampionshipBlocksClosure() {
        var current = create("2026", SeasonStatus.ACTIVE);
        competitions.createChampionship(current.getId(), "Лига", null);
        assertThatThrownBy(() -> change(current, SeasonStatus.CLOSED)).hasMessageContaining("Лига");
    }

    @Test void draftCupCanRemainButArchiveCannotBeEditedOrReopened() {
        var current = create("2026", SeasonStatus.ACTIVE);
        Long id = current.getId();
        competitions.createChampionship(id, "Лига", null);
        competitions.markChampionshipFinished(id, null);
        var cup = cup(current, "DRAFT");
        change(current, SeasonStatus.CLOSED);
        em.flush();
        em.clear();
        assertThat(competitions.list(id)).hasSize(2);
        assertThatThrownBy(() -> change(current, SeasonStatus.ACTIVE)).hasMessageContaining("закрыт");
        assertThatThrownBy(() -> playoffs.completeRegularSeason(id, null)).hasMessageContaining("закрыт");
        assertThatThrownBy(() -> competitions.draw(id, cup.getId(), List.of(), null)).hasMessageContaining("закрыт");
        assertThatThrownBy(() -> seasons.replaceSeasonTeams(id, List.of(), null)).hasMessageContaining("закрыт");
    }

    @Test void ongoingCupBlocksClosureAfterChampionship() {
        var current = create("2026", SeasonStatus.ACTIVE);
        competitions.createChampionship(current.getId(), "Лига", null);
        competitions.markChampionshipFinished(current.getId(), null);
        cup(current, "ACTIVE");
        assertThatThrownBy(() -> change(current, SeasonStatus.CLOSED)).hasMessageContaining("Кубок");
    }

    @Test void pendingFixtureInFinishedTournamentBlocksSeasonClosure() {
        var season = create("2026", SeasonStatus.ACTIVE);
        addFixture(season, cup(season, "FINISHED"));
        assertThatThrownBy(() -> change(season, SeasonStatus.CLOSED)).hasMessageContaining("неподтверждённые");
    }

    @Test void draftScheduleAndCancelledMatchesDoNotBlockClosure() {
        var season = create("2026", SeasonStatus.ACTIVE);
        addFixture(season, cup(season, "DRAFT"));
        var championship = competitions.createChampionship(season.getId(), "Лига", null);
        addFixture(season, competitions.getCompetition(championship.id())).setScheduleStatus(MatchScheduleStatus.CANCELLED);
        competitions.markChampionshipFinished(season.getId(), null);
        assertThat(change(season, SeasonStatus.CLOSED).getStatus()).isEqualTo(SeasonStatus.CLOSED);
    }

    private TourMatch addFixture(Season season, Competition competition) {
        var tour = new Tour();
        tour.setName(competition.getName());
        tour.setSeason(season);
        tour.setCompetition(competition);
        tour.setSortOrder(competition.getId().intValue());
        em.persist(tour);
        var home = new Team();
        var away = new Team();
        home.setName("Хозяева " + tour.getId());
        away.setName("Гости " + tour.getId());
        em.persist(home);
        em.persist(away);
        var match = new TourMatch();
        match.setTour(tour);
        match.setHomeTeam(home);
        match.setAwayTeam(away);
        match.setKickoffAt(java.time.OffsetDateTime.now());
        em.persist(match);
        return match;
    }

    private Competition cup(Season season, String status) {
        var cup = new Competition();
        cup.setSeason(season);
        cup.setType(CompetitionType.CUP);
        cup.setName("Кубок");
        cup.setStatus(status);
        em.persist(cup);
        return cup;
    }
}
