package com.footballstats.backend.service;

import com.footballstats.backend.domain.*;
import com.footballstats.backend.repository.CupTieRepository;
import com.footballstats.backend.repository.SeasonPlayoffTieRepository;
import com.footballstats.backend.repository.SeasonStandingsRowRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class CompetitionPodium {
    static final Set<String> CODES = Set.of("CHAMPION", "SILVER", "BRONZE");
    private final SeasonStandingsRowRepository standings;
    private final SeasonPlayoffTieRepository playoffs;
    private final CupTieRepository cups;

    public CompetitionPodium(SeasonStandingsRowRepository standings, SeasonPlayoffTieRepository playoffs, CupTieRepository cups) {
        this.standings = standings;
        this.playoffs = playoffs;
        this.cups = cups;
    }

    record Place(String code, String title, Team team, int order) {}
    private record Tie(String code, Team home, Team away, Team winner) {}

    List<Place> resolve(Competition competition) {
        if (!"FINISHED".equals(competition.getStatus())) return List.of();
        var season = competition.getSeason();
        if (competition.getType() == CompetitionType.CUP) {
            return knockout(cups.findAllDetailedByCompetitionId(competition.getId()).stream()
                .map(t -> new Tie(t.getRoundCode(), t.getHomeTeam(), t.getAwayTeam(), t.getWinnerTeam())).toList());
        }
        if (season.isPlayoffEnabled()) {
            return knockout(playoffs.findAllDetailedBySeasonId(season.getId()).stream()
                .map(t -> new Tie(t.getRoundCode(), t.getHomeTeam(), t.getAwayTeam(), t.getWinnerTeam())).toList());
        }
        var rows = standings.findAllDetailedBySeasonId(season.getId());
        if (rows.size() < 2 || rows.stream().noneMatch(row -> row.getMatchesPlayed() > 0)) return List.of();
        return places(rows.get(0).getTeam(), rows.get(1).getTeam(), rows.size() > 2 ? rows.get(2).getTeam() : null);
    }

    private List<Place> knockout(List<Tie> ties) {
        var last = ties.stream().filter(t -> "FINAL".equals(t.code())).findFirst().orElse(null);
        if (last == null || last.winner() == null || last.home() == null || last.away() == null) return List.of();
        Team runnerUp;
        if (last.winner().getId().equals(last.home().getId())) runnerUp = last.away();
        else if (last.winner().getId().equals(last.away().getId())) runnerUp = last.home();
        else return List.of();
        var bronze = ties.stream().filter(t -> "THIRD_PLACE".equals(t.code())).findFirst().orElse(null);
        if (bronze != null && bronze.winner() == null) return List.of();
        return places(last.winner(), runnerUp, bronze == null ? null : bronze.winner());
    }

    private List<Place> places(Team first, Team second, Team third) {
        var places = new ArrayList<Place>();
        places.add(new Place("CHAMPION", "Чемпион", first, 10));
        places.add(new Place("SILVER", "Серебряный призёр", second, 20));
        if (third != null) places.add(new Place("BRONZE", "Бронзовый призёр", third, 30));
        return places;
    }
}
