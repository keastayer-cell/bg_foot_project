package com.footballstats.backend.repository;

import com.footballstats.backend.domain.CompetitionRosterPlayer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CompetitionRosterPlayerRepository extends JpaRepository<CompetitionRosterPlayer, Long> {
    @Query("""
        SELECT crp FROM CompetitionRosterPlayer crp
        JOIN FETCH crp.player player
        JOIN FETCH crp.team team
        WHERE crp.competition.id = :competitionId AND crp.active = TRUE
        ORDER BY team.name ASC, player.fullName ASC
        """)
    List<CompetitionRosterPlayer> findAllActiveDetailedByCompetitionId(@Param("competitionId") Long competitionId);
    @Query("""
        SELECT entry FROM CompetitionRosterPlayer entry
        JOIN FETCH entry.player player
        JOIN FETCH entry.team team
        WHERE entry.competition.id = :competitionId AND entry.active = TRUE AND player.active = TRUE
          AND EXISTS (SELECT ct.id FROM CompetitionTeam ct
                      WHERE ct.competition = entry.competition AND ct.team = team)
          AND EXISTS (SELECT sp.id FROM SeasonPlayer sp
                      WHERE sp.season = entry.competition.season AND sp.player = player
                        AND sp.team = team AND sp.active = TRUE)
        """)
    List<CompetitionRosterPlayer> findHonorsCandidates(@Param("competitionId") Long competitionId);

    Optional<CompetitionRosterPlayer> findByCompetition_IdAndPlayer_Id(Long competitionId, Long playerId);
    long countByCompetition_IdAndTeam_IdAndActiveTrue(Long competitionId, Long teamId);
}
