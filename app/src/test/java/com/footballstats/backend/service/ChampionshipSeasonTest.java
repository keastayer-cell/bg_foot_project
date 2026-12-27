package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.*;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
class ChampionshipSeasonTest {
    @Autowired SeasonService seasons;
    @Autowired CompetitionService competitions;
    @Autowired TeamRepository teams;
    @Autowired TourRepository tours;
    @Autowired TourService fixtures;
    @Autowired MatchProtocolService protocols;
    @Autowired SeasonPlayoffService playoffs;
    @Autowired SeasonPlayoffConfigRepository configs;
    @Autowired SeasonPlayoffTieRepository ties;
    @Autowired PlayoffProgressionService progression;
    @Autowired EntityManager em;
    @Autowired RefereeRepository referees;
    @Autowired com.footballstats.backend.controller.SeasonController seasonApi;
    @Autowired com.footballstats.backend.controller.MatchController matchApi;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper mapper;

    @Autowired PlayerManagementService players;
    @Autowired CupTieRepository cupTies;

    @org.junit.jupiter.api.Test
    void namesakesRequireConfirmationAndHaveSeparateIdentities() {
        var draft = new PlayerManagementService.PlayerUpsert("Иван Петров", java.time.LocalDate.of(1999,1,2),
            "Богородск", PlayerPosition.GOALKEEPER, null, false);
        var first = players.create(draft, null);
        assertThatThrownBy(() -> players.create(draft, null)).isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("уже существует");
        var second = players.create(new PlayerManagementService.PlayerUpsert(draft.fullName(), draft.birthDate(),
            draft.residence(), draft.position(), null, true), null);
        assertThat(second.id()).isNotEqualTo(first.id());
    }

    @org.junit.jupiter.api.Test
    void publicSeasonAndMatchHideRefereeBirthday() {
        var referee = new Referee();
        referee.setFullName("Судья Петров");
        referee.setCity("Богородск");
        referee.setBirthDate(java.time.LocalDate.of(1994, 5, 10));
        Long refereeId = referees.save(referee).getId();
        Long season = seasons.createSeason("Открытый чемпионат", 1, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, List.of(refereeId), 3, 1, 2, null).getId();
        var ids = new ArrayList<Long>();
        for (String name : List.of("Волна", "Рубин")) {
            var team = new Team();
            team.setName(name);
            team.setActive(true);
            ids.add(teams.save(team).getId());
        }
        seasons.replaceSeasonTeams(season, ids, null);
        competitions.createChampionship(season, "Чемпионат", null);
        seasons.initializeChampionship(season, null);
        var first = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "REGULAR").getFirst();
        Long match = fixtures.createMatch(first.getId(), ids.getFirst(), ids.getLast(), time, null).getId();
        em.flush();
        em.clear();
        for (String role : List.of("GUEST", "USER", "TEAM_REP", "REFEREE", "SUPER_ADMIN")) {
            try {
                if (!role.equals("GUEST")) {
                    org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                        new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(role, null,
                            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role))));
                }
                for (Object body : List.of(seasonApi.listSeasons(1).getBody(), matchApi.getMatch(match).getBody())) {
                    var json = mapper.valueToTree(body);
                    assertThat(json.findValuesAsText("fullName")).contains("Судья Петров");
                    assertThat(json.findValues("birthDate").isEmpty()).isEqualTo(!Set.of("REFEREE", "SUPER_ADMIN").contains(role));
                }
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
    }

    @Autowired SeasonDisciplineService discipline;
    @Autowired DisciplineSnapshotService snapshots;
    @Autowired SeasonPlayerStatsService seasonStats;
    @Autowired CompetitionStatsService competitionStats;
    @Autowired MatchProtocolExportSnapshotRepository exports;

    @org.junit.jupiter.api.Test
    void profileCombinesAllPublishedCompetitionsButSkipsCancelledAndUnpublishedMatches() {
        Player player = new Player();
        player.setFullName("Игрок двух сезонов");
        em.persist(player);
        Team home = new Team();
        Team away = new Team();
        home.setName("Рубин");
        away.setName("Сокол");
        em.persist(home);
        em.persist(away);
        for (var type : List.of(CompetitionType.CHAMPIONSHIP, CompetitionType.CUP)) {
            Season season = new Season();
            season.setName("Сезон " + type);
            em.persist(season);
            Competition tournament = new Competition();
            tournament.setSeason(season);
            tournament.setType(type);
            tournament.setName(type.name());
            em.persist(tournament);
            Tour round = new Tour();
            round.setName("Финал");
            round.setStageType(type == CompetitionType.CUP ? "CUP" : "PLAYOFF");
            round.setSeason(season);
            round.setCompetition(tournament);
            em.persist(round);
            var game = new TourMatch();
            game.setTour(round);
            game.setHomeTeam(home);
            game.setAwayTeam(away);
            game.setKickoffAt(time);
            em.persist(game);
            MatchProtocol protocol = new MatchProtocol();
            protocol.setMatch(game);
            protocol.setStatus(MatchProtocolStatus.VERIFIED);
            em.persist(protocol);
            int order = 0;
            for (var eventType : List.of(MatchEventType.GOAL, MatchEventType.PENALTY_GOAL,
                    MatchEventType.OWN_GOAL, MatchEventType.MISSED_PENALTY, MatchEventType.YELLOW_CARD)) {
                var event = new MatchEvent();
                event.setMatch(game);
                event.setPlayer(player);
                event.setTeam(home);
                event.setSortOrder(++order);
                event.setEventType(eventType);
                em.persist(event);
            }
            int previous = type == CompetitionType.CUP ? 2 : 0;
            assertThat(players.getPlayer(player.getId()).goals()).isEqualTo(previous);
            round.setPublished(true);
            game.setScheduleStatus(MatchScheduleStatus.CANCELLED);
            assertThat(players.getPlayer(player.getId()).goals()).isEqualTo(previous);
            game.setScheduleStatus(MatchScheduleStatus.COMPLETED);
            assertThat(players.getPlayer(player.getId()).goals()).isEqualTo(previous + 2);
        }
        var career = players.getPlayer(player.getId());
        assertThat(career.yellowCards()).isEqualTo(2);
        assertThat(career.redCards()).isZero();
    }

    private void recordCards(Long match, Long team, Long player, int yellow, int red) {
        protocols.upsertProtocol(match, MatchProtocolStatus.VERIFIED, 0, 0, false, false,
            null, null, null, null, null, time, time.plusMinutes(90),
            List.of(new MatchProtocolService.PlayerProtocolStatDraft(team, player, 0, yellow, red)), null, true);
        em.flush();
        em.clear();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2,0,SECOND_YELLOW_RED", "1,1,RED_CARD"})
    void dismissalCountsOnceAndBlocksNextGame(int yellow, int red, MatchEventType cause) throws Exception {
        Long season = seasons.createSeason("Дисциплина", 2, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, List.of(), 2, 1, 1, null).getId();
        var ids = new ArrayList<Long>();
        for (String name : List.of("Сокол", "Олимп")) {
            var team = new Team();
            team.setName(name);
            team.setActive(true);
            ids.add(teams.save(team).getId());
        }
        seasons.replaceSeasonTeams(season, ids, null);
        var competition = competitions.createChampionship(season, "Чемпионат", null).id();
        seasons.initializeChampionship(season, null);
        var regular = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "REGULAR");
        var match = fixtures.createMatch(regular.getFirst().getId(), ids.getFirst(), ids.getLast(), time, null);
        var next = fixtures.createMatch(regular.getLast().getId(), ids.getLast(), ids.getFirst(), time.plusWeeks(1), null);
        var player = new Player();
        player.setFullName("Игрок Сокола");
        em.persist(player);
        for (Team team : List.of(match.getHomeTeam(), match.getAwayTeam())) {
            var lineup = new MatchLineup();
            lineup.setMatch(match);
            lineup.setTeam(team);
            lineup.setSubmittedAt(time);
            em.persist(lineup);
            if (team == match.getHomeTeam()) {
                var entry = new MatchLineupPlayer();
                entry.setLineup(lineup);
                entry.setPlayer(player);
                em.persist(entry);
            }
        }
        fixtures.publishTour(regular.getFirst().getId(), null);
        em.flush();
        em.clear();
        recordCards(match.getId(), ids.getFirst(), player.getId(), yellow, red);
        assertThat(protocols.getMatchDetails(match.getId()).events()).extracting(MatchEvent::getEventType)
            .containsExactly(MatchEventType.YELLOW_CARD, cause);
        assertThat(players.getPlayer(player.getId()).yellowCards()).isEqualTo(yellow);
        assertThat(players.getPlayer(player.getId()).redCards()).isEqualTo(1);
        var filter = new PlayerManagementService.PlayerSearch(1, "Игрок Сокола", null, null, 0, yellow, 1, 0, 10);
        assertThat(players.listPlayers(filter).getContent()).singleElement().satisfies(p -> {
            assertThat(p.redCards()).isOne();
            assertThat(p.yellowCards()).isEqualTo(yellow);
        });
        protocols.reopenVerifiedProtocol(match.getId(), null);
        em.flush();
        em.clear();
        assertThat(players.getPlayer(player.getId()).redCards()).isZero();
        assertThat(players.listPlayers(filter).getContent()).isEmpty();
        recordCards(match.getId(), ids.getFirst(), player.getId(), yellow, red);
        assertThat(players.getPlayer(player.getId()).redCards()).isOne();
        var stats = seasonStats.getSeasonPlayerStats(season).getFirst();
        assertThat(stats.yellowCards()).isEqualTo(yellow);
        assertThat(stats.redCards()).isEqualTo(1);
        var row = competitionStats.playerStats(competition).getFirst();
        assertThat(row.yellowCards()).isEqualTo(yellow);
        assertThat(row.redCards()).isEqualTo(1);
        var pdf = mapper.readTree(exports.findByMatchId(match.getId()).orElseThrow().getTeamsJson());
        assertThat(pdf.findValue("yellowCards").asInt()).isEqualTo(yellow);
        assertThat(pdf.findValue("redCards").asInt()).isEqualTo(1);
        var state = snapshots.players(competition).getFirst();
        assertThat(state.get("yellow_cards")).isEqualTo(yellow);
        assertThat(state.get("red_cards")).isEqualTo(1);
        assertThat(state.get("remaining_matches")).isEqualTo(1);
        assertThat(state.get("near_threshold")).isEqualTo(false);
        assertThat(discipline.getSuspendedPlayersForMatch(season, next.getId())).containsKey(player.getId());

        recordCards(match.getId(), ids.getFirst(), player.getId(), 1, 0);
        assertThat(discipline.getSuspendedPlayersForMatch(season, next.getId())).doesNotContainKey(player.getId());
        assertThat(seasonStats.getSeasonPlayerStats(season).getFirst().redCards()).isZero();

        for (int[] invalid : List.of(new int[] {3, 0}, new int[] {0, 2}, new int[] {2, 1})) {
            assertThatThrownBy(() -> recordCards(match.getId(), ids.getFirst(), player.getId(), invalid[0], invalid[1]))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        }
    }

    private void cupCorrection(Long season, List<Long> ids) {
        Long cup = competitions.createCup(season, new CompetitionService.CompetitionSettings(
            "Кубок", null, 25, 18, 11, 1, 1, false, 1, false, null, true, 3, 1, 2, ids), null).id();
        competitions.draw(season, cup, ids, null);
        var tie = competitions.confirmDraw(season, cup, null).ties().getFirst();
        var data = competitions.scheduleTie(season, cup, tie.id(), List.of(time), null);
        Long id = data.ties().stream().filter(item -> item.id().equals(tie.id())).findFirst().orElseThrow().matches().getFirst().id();
        em.flush();
        em.clear();
        for (int goals : List.of(2, 1)) {
            protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, goals, 1, false, false,
                null, null, null, null, null, time, time.plusMinutes(90), List.of(), null, true);
            em.flush();
            em.clear();
            assertThat(cupTies.findById(tie.id()).orElseThrow().getWinnerTeam() != null).isEqualTo(goals == 2);
        }
        var next = cupTies.findAllDetailedByCompetitionId(cup).stream().filter(t -> "FINAL".equals(t.getRoundCode())).findFirst().orElseThrow();
        assertThat(next.getHomeTeam()).isNull();
        assertThat(next.getAwayTeam()).isNull();
        competitions.chooseTieWinner(season, cup, tie.id(), 4, 5);
        assertThat(cupTies.findById(tie.id()).orElseThrow().getWinnerTeam().getId()).isEqualTo(tie.awayTeam().id());
    }

    private OffsetDateTime time = OffsetDateTime.now().minusDays(100);

    private Long play(Tour tour, Long home, Long away, int a, int b) {
        time = time.plusHours(2);
        Long id = fixtures.createMatch(tour.getId(), home, away, time, null).getId();
        em.flush();
        em.clear();
        protocols.upsertProtocol(id, MatchProtocolStatus.VERIFIED, a, b, false, false,
            null, null, null, null, null, time, time.plusMinutes(90), List.of(), null, true);
        em.flush();
        em.clear();
        return id;
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16})
    void playsThroughBronzeAndFinalWithoutDemo(int size) {
        Long season = seasons.createSeason("Первенство " + size, 1, true, size, null, SeasonStatus.ACTIVE,
            25, 11, null, null, true, null, List.of(), 3, 1, 2, null).getId();
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= size; i++) {
            Team team = new Team();
            team.setName("Команда " + i);
            team.setActive(true);
            ids.add(teams.save(team).getId());
        }
        seasons.replaceSeasonTeams(season, ids, null);
        competitions.createChampionship(season, "Чемпионат", null);
        seasons.initializeChampionship(season, null);
        configs.findBySeason_Id(season).orElseThrow().setSemifinalLegs(2);
        var regular = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "REGULAR");
        if (size == 4) cupCorrection(season, ids);
        List<Long> rotation = new ArrayList<>(ids);
        for (int round = 0; round < size - 1; round++) {
            for (int i = 0; i < size / 2; i++) {
                Long home = rotation.get(i), away = rotation.get(size - 1 - i);
                if (round == 0 && i == 0) {
                    fixtures.createMatch(regular.get(round).getId(), home, away, time, null)
                        .setScheduleStatus(MatchScheduleStatus.CANCELLED);
                } else {
                    play(regular.get(round), home, away, home < away ? 2 : 0, home < away ? 0 : 2);
                }
            }
            rotation.add(1, rotation.removeLast());
        }
        playoffs.completeRegularSeason(season, null);
        var rounds = tours.findAllBySeason_IdAndStageTypeOrderBySortOrderAscIdAsc(season, "PLAYOFF");
        var draw = ties.findAllDetailedBySeasonId(season);
        var first = draw.getFirst().getHomeTeam().getId();
        var second = draw.stream().filter(t -> Integer.valueOf(2).equals(t.getHomeSeed())).findFirst().orElseThrow().getHomeTeam().getId();
        Set<Long> losers = new HashSet<>();
        Long semi = null;
        for (var round : rounds) {
            for (var tie : ties.findAllDetailedBySeasonId(season)) {
                if (!round.getName().equals(SeasonPlayoffService.tourNameForRound(tie.getRoundCode()))) continue;
                Long home = tie.getHomeTeam().getId(), away = tie.getAwayTeam().getId();
                if ("FINAL".equals(tie.getRoundCode())) assertThat(List.of(home, away)).containsExactlyInAnyOrder(first, second);
                if ("THIRD_PLACE".equals(tie.getRoundCode())) assertThat(losers).containsExactlyInAnyOrder(home, away);
                if ("SEMIFINAL".equals(tie.getRoundCode())) {
                    semi = play(round, home, away, 2, 0);
                    assertThat(ties.findById(tie.getId()).orElseThrow().getWinnerTeam()).isNull();
                    play(round, away, home, 3, 1);
                    var drawn = ties.findById(tie.getId()).orElseThrow();
                    assertThat(drawn.getAggregateHomeScore()).isEqualTo(3);
                    assertThat(drawn.getAggregateAwayScore()).isEqualTo(3);
                    assertThat(drawn.getWinnerTeam()).isNull();
                    progression.penalties(season, tie.getId(), 5, 4);
                    losers.add(away);
                } else {
                    play(round, home, away, 2, 1);
                }
            }
        }
        var result = ties.findAllDetailedBySeasonId(season);
        assertThat(result).hasSize(size).allMatch(t -> t.getWinnerTeam() != null);
        assertThat(result.getFirst().getBracket().getStatus()).isEqualTo("COMPLETED");
        assertThat(seasons.getSeason(season).getStatus()).isEqualTo(SeasonStatus.ACTIVE);
        Long previous = semi;
        assertThatThrownBy(() -> protocols.reopenVerifiedProtocol(previous, null))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("следующий матч");
    }
}
