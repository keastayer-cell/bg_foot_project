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
class CupLifecycleTest {
    @Autowired SeasonService seasons;
    @Autowired CompetitionHonorsService honors;
    @Autowired CompetitionService cups;
    @Autowired MatchProtocolService protocols;
    @Autowired CupTieRepository ties;
    @Autowired EntityManager em;

    private Long season, cup;
    private final List<Long> ids = new ArrayList<>();
    private OffsetDateTime date = OffsetDateTime.parse("2026-06-01T15:00:00+03:00");

    private void create(int count, boolean bronze, boolean penalties, CompetitionRosterMode mode) {
        season = seasons.createSeason("Лето", 1, false, null, null, SeasonStatus.ACTIVE,
            25, 11, null, null, false, null, null, List.of(), 3, 1, 2, null).getId();
        for (int i = 0; i < count; i++) {
            Team team = new Team();
            team.setName("Команда " + i);
            em.persist(team);
            ids.add(team.getId());
        }
        seasons.replaceSeasonTeams(season, ids, null);
        cup = cups.createCup(season, new CompetitionService.CompetitionSettings("Кубок", mode,
            1, 1, 1, 2, 1, bronze, 1, !penalties, 30, penalties, 3, 1, 2, ids), null).id();
        flush();
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private void draw(int count, boolean bronze) {
        create(count, bronze, true, CompetitionRosterMode.SEASON_SHARED);
        cups.draw(season, cup, ids, null);
        cups.confirmDraw(season, cup, null);
        flush();
    }

    private CupTie tie(String code) {
        return ties.findAllDetailedByCompetitionId(cup).stream()
            .filter(t -> code.equals(t.getRoundCode())).findFirst().orElseThrow();
    }

    private void score(Long game, int home, int away) {
        protocols.upsertProtocol(game, MatchProtocolStatus.VERIFIED, home, away, false, false,
            null, null, null, null, null, null, null, List.of(), null, true);
        flush();
    }

    private List<CompetitionService.MatchData> schedule(CupTie tie) {
        var dates = new ArrayList<OffsetDateTime>();
        for (int i = 0; i < tie.getLegCount(); i++) {
            date = date.plusDays(1);
            dates.add(date);
        }
        var data = cups.scheduleTie(season, cup, tie.getId(), dates, null);
        flush();
        return data.ties().stream().filter(item -> item.id().equals(tie.getId())).findFirst().orElseThrow().matches();
    }

    @Test void archivedCupFinalRemainsReadableAndCannotBeReopened() {
        draw(2, false);
        Long match = schedule(tie("FINAL")).getFirst().id();
        score(match, 1, 0);
        seasons.updateSeason(season, "Лето", 1, false, null, null, SeasonStatus.CLOSED,
            25, 11, null, null, false, null, null, List.of(), 3, 1, 2, null);
        flush();
        assertThat(protocols.getMatchDetails(match)).isNotNull();
        assertThatThrownBy(() -> protocols.reopenVerifiedProtocol(match, null)).hasMessageContaining("закрыт");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 5, 6, 7, 8})
    void playsToCompletionWithReversedLegsAndShootouts(int count) {
        draw(count, count >= 4);
        var initial = ties.findAllDetailedByCompetitionId(cup);
        var entrants = new ArrayList<Long>();
        for (var item : initial) {
            if (item.getRoundOrder() != 1) continue;
            entrants.add(item.getHomeTeam().getId());
            if (item.getAwayTeam() != null) entrants.add(item.getAwayTeam().getId());
        }
        assertThat(entrants).containsExactlyElementsOf(ids);
        int played = 0;
        for (var item : initial) {
            var current = ties.findById(item.getId()).orElseThrow();
            if ("BYE".equals(current.getStatus())) continue;
            var home = current.getHomeTeam().getId();
            var away = current.getAwayTeam().getId();
            var games = schedule(current);
            played++;
            if (games.size() == 2) {
                assertThat(games.getLast().homeTeam().id()).isEqualTo(away);
                score(games.getFirst().id(), 2, 0);
                assertThat(ties.findById(item.getId()).orElseThrow().getWinnerTeam()).isNull();
                score(games.getLast().id(), 3, 1);
                var tied = ties.findById(item.getId()).orElseThrow();
                assertThat(tied.getAggregateHomeScore()).isEqualTo(3);
                assertThat(tied.getAggregateAwayScore()).isEqualTo(3);
                cups.chooseTieWinner(season, cup, item.getId(), 5, 4);
                flush();
            } else {
                score(games.getFirst().id(), 1, 0);
            }
            assertThat(ties.findById(item.getId()).orElseThrow().getWinnerTeam().getId()).isEqualTo(home);
            if ("FINAL".equals(item.getRoundCode()) && count >= 4) {
                assertThat(cups.getCompetition(cup).getStatus()).isEqualTo("ACTIVE");
            }
        }
        assertThat(played).isEqualTo(count - 1 + (count >= 4 ? 1 : 0));
        assertThat(cups.getCompetition(cup).getStatus()).isEqualTo("FINISHED");
        var attemptedOverride = new CompetitionHonorsService.AwardInput("CHAMPION", "Чемпион", "TEAM", -1L, 1);
        var update = new CompetitionHonorsService.HonorsUpdate(true, "", List.of(attemptedOverride), List.of());
        var preview = honors.editor(season, cup);
        assertThat(honors.hallOfFame()).isEmpty();
        assertThat(preview.awards()).hasSize(count == 2 ? 2 : 3);
        honors.save(season, cup, update);
        flush();
        var medals = honors.hallOfFame().getFirst().awards();
        assertThat(medals).hasSize(count == 2 ? 2 : 3);
        assertThat(medals.getFirst().teamId()).isEqualTo(tie("FINAL").getWinnerTeam().getId());
        assertThat(medals.get(1).teamId()).isEqualTo(tie("FINAL").getAwayTeam().getId());
        if (count > 2) assertThat(medals.get(2).teamId()).isEqualTo(tie("THIRD_PLACE").getWinnerTeam().getId());
        if (count >= 4) {
            var bronze = tie("THIRD_PLACE");
            var game = em.createQuery("select l.match.id from CupTieMatch l where l.tie.id = :tie", Long.class)
                .setParameter("tie", bronze.getId()).getSingleResult();
            protocols.reopenVerifiedProtocol(game, null);
            flush();
            assertThat(cups.getCompetition(cup).getStatus()).isEqualTo("ACTIVE");
            assertThat(honors.hallOfFame()).isEmpty();
            score(game, 0, 1);
            assertThat(honors.hallOfFame()).isEmpty();
            honors.save(season, cup, update);
            assertThat(honors.hallOfFame().getFirst().awards().get(2).teamId()).isEqualTo(tie("THIRD_PLACE").getWinnerTeam().getId());
            assertThat(cups.getCompetition(cup).getStatus()).isEqualTo("FINISHED");
        }
    }

    @Test void threeTeamsAwardBronzeWithoutGameAndReassignAfterCorrection() {
        draw(3, true);
        var semi = ties.findAllDetailedByCompetitionId(cup).stream()
            .filter(t -> "SEMIFINAL".equals(t.getRoundCode()) && t.getAwayTeam() != null).findFirst().orElseThrow();
        var games = schedule(semi);
        score(games.getFirst().id(), 1, 0);
        score(games.getLast().id(), 0, 0);
        assertThat(tie("THIRD_PLACE").getWinnerTeam().getId()).isEqualTo(ids.get(2));
        protocols.reopenVerifiedProtocol(games.getLast().id(), null);
        flush();
        assertThat(tie("THIRD_PLACE").getWinnerTeam()).isNull();
        score(games.getLast().id(), 2, 0);
        assertThat(tie("THIRD_PLACE").getWinnerTeam().getId()).isEqualTo(ids.get(1));
        assertThat(tie("FINAL").getAwayTeam().getId()).isEqualTo(ids.get(2));
    }

    @Test void rejectsRepeatedTeamEvenWhenAllParticipantsPresent() {
        create(5, false, true, CompetitionRosterMode.OWN);
        var order = new ArrayList<>(ids);
        order.add(ids.getFirst());
        assertThatThrownBy(() -> cups.draw(season, cup, order, null)).hasMessageContaining("ровно по одному");
    }

    @Test void draftCanBeRedrawnUntilConfirmed() {
        create(5, true, true, CompetitionRosterMode.OWN);
        cups.draw(season, cup, List.of(), null);
        flush();
        var redrawn = cups.draw(season, cup, ids.reversed(), null);
        assertThat(redrawn.ties().getFirst().homeTeam().id()).isEqualTo(ids.getLast());
        cups.confirmDraw(season, cup, null);
        assertThatThrownBy(() -> cups.draw(season, cup, ids, null)).hasMessageContaining("утверждена");
        assertThatThrownBy(() -> cups.confirmDraw(season, cup, null)).hasMessageContaining("уже утверждена");
    }

    @Test void sharedRosterFollowsSeason() {
        create(2, false, true, CompetitionRosterMode.SEASON_SHARED);
        var entry = register(0, "Игрок");
        assertThat(cups.eligiblePlayers(season, cup, ids.getFirst())).extracting(Player::getId)
            .containsExactly(entry.getPlayer().getId());
        entry.setActive(false);
        flush();
        assertThat(cups.roster(season, cup)).isEmpty();
    }

    @Test void extraTimeAloneCannotResolveDraw() {
        create(4, false, false, CompetitionRosterMode.OWN);
        cups.draw(season, cup, ids, null);
        assertThatThrownBy(() -> cups.confirmDraw(season, cup, null)).hasMessageContaining("пенальти");
    }

    private SeasonPlayer register(int team, String name) {
        var player = new Player();
        player.setFullName(name);
        em.persist(player);
        var entry = new SeasonPlayer();
        entry.setPlayer(player);
        entry.setSeason(em.find(Season.class, season));
        entry.setTeam(em.find(Team.class, ids.get(team)));
        em.persist(entry);
        return entry;
    }

    @Test void honorsRequireCompleteSelectionOnlyForPublication() {
        create(2, false, true, CompetitionRosterMode.SEASON_SHARED);
        var competition = cups.getCompetition(cup);
        competition.setPlayersOnField(5);
        var slots = new ArrayList<CompetitionHonorsService.SlotInput>();
        for (int i = 0; i < 5; i++) {
            var player = register(0, "Игрок " + i);
            slots.add(new CompetitionHonorsService.SlotInput(player.getPlayer().getId(), "Позиция", 10 + i * 15, 50, i));
        }
        var partial = slots.subList(0, 2);
        honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(false, "1-2-1", List.of(), partial));
        assertThat(honors.editor(season, cup).slots()).hasSize(2);
        assertThatThrownBy(() -> honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(true, "1-2-1", List.of(), partial)))
            .hasMessageContaining("всех игроков");
        assertThatThrownBy(() -> honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(true, "4-4-2", List.of(), slots)))
            .hasMessageContaining("Схема");
        honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(true, "1-2-1", List.of(), slots));
        assertThat(honors.hallOfFame().getFirst().slots()).hasSize(5);
    }

    @Test void honorsKeepPublishedSnapshotWhenPlayerLeavesCupRoster() {
        create(2, false, true, CompetitionRosterMode.OWN);
        var entry = register(0, "Иван Иванов");
        var team = entry.getTeam();
        var player = entry.getPlayer();
        cups.addRosterPlayers(season, cup, team.getId(), List.of(player.getId()), null);
        var award = new CompetitionHonorsService.AwardInput("BEST_PLAYER", "Лучший игрок", "PLAYER", player.getId(), 10);
        honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(false, "", List.of(award), List.of()));
        assertThat(honors.hallOfFame()).isEmpty();
        honors.save(season, cup, new CompetitionHonorsService.HonorsUpdate(true, "", List.of(award), List.of()));
        String oldName = team.getName();
        team.setName("Новый клуб");
        team.setShortName("НК");
        player.setFullName("Иван Петров");
        entry.setActive(false);
        flush();
        assertThat(honors.editor(season, cup).players()).isEmpty();
        var snapshot = honors.hallOfFame().getFirst().awards().getFirst();
        assertThat(snapshot.winnerName()).isEqualTo("Иван Иванов");
        assertThat(snapshot.teamName()).isEqualTo(oldName);
        assertThat(snapshot.teamShortName()).isEqualTo(oldName);
        assertThat(snapshot.teamId()).isEqualTo(ids.getFirst());
        assertThatThrownBy(() -> honors.save(season, cup,
            new CompetitionHonorsService.HonorsUpdate(true, "", List.of(award), List.of())))
            .hasMessageContaining("заявке");
    }

    @Test void honorsAreIndependentAcrossCompetitionsAndHiddenWithDeactivatedSeason() {
        create(2, false, true, CompetitionRosterMode.SEASON_SHARED);
        var championship = cups.createChampionship(season, "Лига", null);
        var award = new CompetitionHonorsService.AwardInput(null, "Честная игра", "TEAM", ids.getFirst(), 10);
        var update = new CompetitionHonorsService.HonorsUpdate(true, "", List.of(award), List.of());
        honors.save(season, cup, update);
        flush();
        assertThat(honors.editor(season, championship.id()).awards()).isEmpty();
        assertThat(honors.hallOfFame()).extracting(CompetitionHonorsService.HallEntryData::competitionId).containsExactly(cup);
        em.find(Season.class, season).setStatus(SeasonStatus.CLOSED);
        flush();
        assertThat(honors.hallOfFame()).hasSize(1);
        em.find(Season.class, season).setActive(false);
        flush();
        assertThat(honors.hallOfFame()).isEmpty();
    }

    @Test void separateRosterReleasesVacatedSlot() {
        create(2, false, true, CompetitionRosterMode.OWN);
        var first = register(0, "Первый");
        Long second = register(0, "Второй").getPlayer().getId();
        Long team = ids.getFirst();
        cups.addRosterPlayers(season, cup, team, List.of(first.getPlayer().getId()), null);
        first.setActive(false);
        flush();
        assertThat(cups.eligiblePlayers(season, cup, team)).isEmpty();
        cups.addRosterPlayers(season, cup, team, List.of(second), null);
        em.find(SeasonPlayer.class, first.getId()).setActive(true);
        flush();
        assertThat(cups.eligiblePlayers(season, cup, team)).extracting(Player::getId).containsExactly(second);
    }

    @Test void separateRosterRejectsOpponent() {
        create(2, false, true, CompetitionRosterMode.OWN);
        var other = register(1, "Соперник");
        assertThatThrownBy(() -> cups.addRosterPlayers(season, cup, ids.getFirst(), List.of(other.getPlayer().getId()), null))
            .hasMessageContaining("эту команду");
    }

    @Test void separateRosterLimitIsEnforced() {
        create(2, false, true, CompetitionRosterMode.OWN);
        var one = register(0, "Первый");
        var two = register(0, "Второй");
        assertThatThrownBy(() -> cups.addRosterPlayers(season, cup, ids.getFirst(),
            List.of(one.getPlayer().getId(), two.getPlayer().getId()), null)).hasMessageContaining("лимит");
    }
}
