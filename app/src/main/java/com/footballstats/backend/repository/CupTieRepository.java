package com.footballstats.backend.repository;

import com.footballstats.backend.domain.CupTie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CupTieRepository extends JpaRepository<CupTie, Long> {
    @Query("""
        SELECT tie FROM CupTie tie
        LEFT JOIN FETCH tie.homeTeam
        LEFT JOIN FETCH tie.awayTeam
        LEFT JOIN FETCH tie.winnerTeam
        LEFT JOIN FETCH tie.homeSourceTie
        LEFT JOIN FETCH tie.awaySourceTie
        WHERE tie.competition.id = :competitionId
        ORDER BY tie.roundOrder ASC, tie.slotOrder ASC
        """)
    List<CupTie> findAllDetailedByCompetitionId(@Param("competitionId") Long competitionId);
    // Detach later rounds before deleting an unconfirmed draw.
    @org.springframework.data.jpa.repository.Modifying
    @Query("update CupTie t set t.homeSourceTie = null, t.awaySourceTie = null where t.competition.id = :competitionId")
    void detachDraftSources(@Param("competitionId") Long competitionId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from CupTie t where t.competition.id = :competitionId")
    void deleteAllByCompetition_Id(@Param("competitionId") Long competitionId);
}
