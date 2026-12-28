package com.footballstats.backend.service;

import com.footballstats.backend.repository.TeamRepository;
import com.footballstats.backend.repository.TourMatchRepository;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
final class MatchScheduleGuard {
    private final TeamRepository teams;
    private final TourMatchRepository matches;

    MatchScheduleGuard(TeamRepository teams, TourMatchRepository matches) {
        this.teams = teams;
        this.matches = matches;
    }

    void check(Long homeId, Long awayId, OffsetDateTime kickoff, Long exceptId) {
        List<Long> ids = List.of(homeId, awayId);
        // Serialize competing bookings for either team in a consistent order.
        teams.lockForScheduling(ids);
        if (matches.hasKickoffConflict(ids, kickoff, exceptId)) {
            throw new IllegalArgumentException("У одной из команд уже есть матч в это время. Выберите другое время начала.");
        }
    }
}
