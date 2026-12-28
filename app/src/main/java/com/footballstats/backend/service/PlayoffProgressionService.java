package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@Transactional
public class PlayoffProgressionService {
    private final SeasonPlayoffBracketRepository brackets;
    private final SeasonPlayoffTieRepository ties;
    private final SeasonPlayoffTieMatchRepository links;
    private final CompetitionRepository competitions;
    private final TourMatchRepository matches;

    public PlayoffProgressionService(SeasonPlayoffBracketRepository brackets, SeasonPlayoffTieRepository ties,
            SeasonPlayoffTieMatchRepository links, CompetitionRepository competitions, TourMatchRepository matches) {
        this.brackets = brackets;
        this.ties = ties;
        this.links = links;
        this.competitions = competitions;
        this.matches = matches;
    }

    private static boolean playoff(TourMatch match) {
        Tour tour = match.getTour();
        return SeasonPlayoffService.PLAYOFF_STAGE.equalsIgnoreCase(tour.getStageType())
            && (tour.getCompetition() == null || tour.getCompetition().getType() == CompetitionType.CHAMPIONSHIP);
    }

    private record Draw(SeasonPlayoffBracket bracket, List<SeasonPlayoffTie> ties, List<SeasonPlayoffTieMatch> links) {
        List<SeasonPlayoffTieMatch> legs(SeasonPlayoffTie tie) {
            return links.stream().filter(link -> link.getTie().getId().equals(tie.getId())).toList();
        }
    }

    private Draw lock(Long seasonId) {
        var bracket = brackets.lockBySeasonId(seasonId)
            .orElseThrow(() -> new IllegalArgumentException("Сетка плей-офф ещё не сформирована."));
        var fixtures = links.findAllDetailedBySeasonId(seasonId);
        // Free slots left by games cancelled before unbinding was introduced.
        var cancelled = fixtures.stream().filter(link -> link.getMatch().getScheduleStatus() == MatchScheduleStatus.CANCELLED).toList();
        if (!cancelled.isEmpty()) {
            links.deleteAll(cancelled);
            links.flush();
            fixtures.removeAll(cancelled);
        }
        return new Draw(bracket, ties.findAllDetailedBySeasonId(seasonId), fixtures);
    }

    private boolean belongs(SeasonPlayoffTie tie, TourMatch match) {
        if (tie.getHomeTeam() == null || tie.getAwayTeam() == null
                || !SeasonPlayoffService.tourNameForRound(tie.getRoundCode()).equalsIgnoreCase(match.getTour().getName())) return false;
        var ids = List.of(tie.getHomeTeam().getId(), tie.getAwayTeam().getId());
        return ids.contains(match.getHomeTeam().getId()) && ids.contains(match.getAwayTeam().getId());
    }

    // Older brackets may already have fixtures but no link rows. Keep existing links and seed order.
    private SeasonPlayoffTie attach(Draw draw, TourMatch match) {
        for (var existing : draw.links()) {
            if (existing.getMatch().getId().equals(match.getId())) return existing.getTie();
        }
        var tie = draw.ties().stream().filter(t -> belongs(t, match)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Команды должны составлять определённую пару этого раунда плей-офф."));
        var legs = draw.legs(tie);
        if (legs.size() >= tie.getLegCount()) throw new IllegalArgumentException("Все матчи пары уже назначены.");
        var link = new SeasonPlayoffTieMatch();
        link.setTie(tie);
        link.setMatch(match);
        link.setLegNumber(legs.stream().anyMatch(item -> item.getLegNumber() == 1) ? 2 : 1);
        draw.links().add(links.save(link));
        return tie;
    }

    private SeasonPlayoffTie resolve(Draw draw, TourMatch match) {
        var tie = attach(draw, match);
        if (tie.getLegCount() > 1 && draw.legs(tie).size() < tie.getLegCount()) {
            for (var other : matches.findAllActiveDetailedBySeasonId(draw.bracket().getSeason().getId())) {
                if (other.getScheduleStatus() != MatchScheduleStatus.CANCELLED && playoff(other) && belongs(tie, other)) attach(draw, other);
            }
        }
        return tie;
    }

    public void link(TourMatch match) {
        if (playoff(match)) resolve(lock(match.getTour().getSeason().getId()), match);
    }

    public void unlink(TourMatch match) {
        if (!playoff(match)) return;
        var draw = lock(match.getTour().getSeason().getId());
        draw.links().stream().filter(link -> link.getMatch().getId().equals(match.getId())).findFirst().ifPresent(links::delete);
    }

    public void verified(TourMatch match, MatchProtocol current) {
        if (!playoff(match)) return;
        var draw = lock(match.getTour().getSeason().getId());
        var tie = resolve(draw, match);
        var legs = draw.legs(tie);
        if (legs.size() != tie.getLegCount()) return;
        int home = 0, away = 0;
        for (var leg : legs) {
            TourMatch game = leg.getMatch();
            var protocol = game.getId().equals(match.getId()) ? current : game.getProtocol();
            if (protocol == null || protocol.getStatus() != MatchProtocolStatus.VERIFIED) return;
            boolean direct = game.getHomeTeam().getId().equals(tie.getHomeTeam().getId());
            home += direct ? protocol.getHomeScore() : protocol.getAwayScore();
            away += direct ? protocol.getAwayScore() : protocol.getHomeScore();
        }
        if (tie.getWinnerTeam() != null && Integer.valueOf(home).equals(tie.getAggregateHomeScore())
                && Integer.valueOf(away).equals(tie.getAggregateAwayScore())) return;
        tie.setAggregateHomeScore(home);
        tie.setAggregateAwayScore(away);
        if (home == away) {
            tie.setStatus("AWAITING_PENALTIES");
            tie.setUpdatedAt(OffsetDateTime.now());
        } else {
            finish(draw, tie, home > away);
        }
    }

    public void penalties(Long seasonId, Long tieId, Integer home, Integer away) {
        var draw = lock(seasonId);
        draw.bracket().getSeason().requireEditable();
        var tie = draw.ties().stream().filter(t -> t.getId().equals(tieId)).findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пара плей-офф не найдена."));
        if (!"AWAITING_PENALTIES".equals(tie.getStatus()) || tie.getAggregateHomeScore() == null
                || !tie.getAggregateHomeScore().equals(tie.getAggregateAwayScore())) {
            throw new IllegalArgumentException("Серия пенальти доступна только при равном общем счёте после подтверждения всех матчей.");
        }
        if (home == null || away == null || home < 0 || away < 0 || home.equals(away)) {
            throw new IllegalArgumentException("Укажите неравный неотрицательный счёт серии пенальти.");
        }
        tie.setHomePenaltyScore(home);
        tie.setAwayPenaltyScore(away);
        finish(draw, tie, home > away);
    }

    private void finish(Draw draw, SeasonPlayoffTie tie, boolean homeWon) {
        Team winner = homeWon ? tie.getHomeTeam() : tie.getAwayTeam();
        Team loser = homeWon ? tie.getAwayTeam() : tie.getHomeTeam();
        tie.setWinnerTeam(winner);
        tie.setStatus("COMPLETED");
        tie.setUpdatedAt(OffsetDateTime.now());
        advance(draw, tie, winner, loser);
        if (draw.ties().stream().allMatch(t -> t.getWinnerTeam() != null)) setFinished(draw, true);
    }

    private void setFinished(Draw draw, boolean finished) {
        draw.bracket().setStatus(finished ? "COMPLETED" : "READY");
        draw.bracket().setUpdatedAt(OffsetDateTime.now());
        competitions.findBySeason_IdAndTypeAndActiveTrue(draw.bracket().getSeason().getId(), CompetitionType.CHAMPIONSHIP)
            .ifPresent(competition -> {
                competition.setStatus(finished ? "FINISHED" : "ACTIVE");
                competition.setUpdatedAt(OffsetDateTime.now());
            });
    }

    public void invalidate(TourMatch match) {
        if (!playoff(match)) return;
        var draw = lock(match.getTour().getSeason().getId());
        var tie = resolve(draw, match);
        if (tie.getWinnerTeam() != null) advance(draw, tie, null, null);
        tie.setWinnerTeam(null);
        tie.setHomePenaltyScore(null);
        tie.setAwayPenaltyScore(null);
        tie.setAggregateHomeScore(null);
        tie.setAggregateAwayScore(null);
        tie.setStatus("READY");
        tie.setUpdatedAt(OffsetDateTime.now());
        if ("COMPLETED".equals(draw.bracket().getStatus())) setFinished(draw, false);
    }

    private void advance(Draw draw, SeasonPlayoffTie tie, Team winner, Team loser) {
        for (var next : draw.ties()) {
            boolean home = next.getHomeSourceTie() != null && tie.getId().equals(next.getHomeSourceTie().getId());
            boolean away = next.getAwaySourceTie() != null && tie.getId().equals(next.getAwaySourceTie().getId());
            if (!home && !away) continue;
            if (!draw.legs(next).isEmpty() || next.getWinnerTeam() != null ||
                    (winner == null && matches.findAllActiveDetailedBySeasonId(draw.bracket().getSeason().getId())
                        .stream().anyMatch(game -> game.getScheduleStatus() != MatchScheduleStatus.CANCELLED && playoff(game) && belongs(next, game)))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Уже назначен следующий матч. Сначала проверьте и снимите его с расписания.");
            }
            if (home) next.setHomeTeam("LOSER".equals(next.getHomeSourceResult()) ? loser : winner);
            if (away) next.setAwayTeam("LOSER".equals(next.getAwaySourceResult()) ? loser : winner);
            next.setStatus(next.getHomeTeam() == null || next.getAwayTeam() == null ? "PLANNED" : "READY");
            next.setUpdatedAt(OffsetDateTime.now());
        }
    }
}
