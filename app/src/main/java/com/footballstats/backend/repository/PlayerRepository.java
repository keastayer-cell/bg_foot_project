package com.footballstats.backend.repository;

import com.footballstats.backend.domain.Player;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PlayerRepository extends JpaRepository<Player, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Player p where p.id in :ids order by p.id")
    List<Player> lockApplicants(@Param("ids") java.util.Collection<Long> ids);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Player p where p.id = (select r.player.id from SeasonTransferRequest r where r.id = :requestId)")
    java.util.Optional<Player> lockTransferPlayer(@Param("requestId") Long requestId);

    interface CareerStats {
        Long getPlayerId();
        int getGoals();
        int getYellowCards();
        int getRedCards();
    }

    String COUNTABLE_EVENTS = """
        FROM MatchEvent e JOIN e.match m JOIN m.tour t JOIN m.protocol protocol
        WHERE m.active = true AND t.active = true AND t.published = true
          AND m.scheduleStatus <> com.footballstats.backend.domain.MatchScheduleStatus.CANCELLED
          AND protocol.status = com.footballstats.backend.domain.MatchProtocolStatus.VERIFIED
        """;
    String GOALS = "e.eventType IN (GOAL, PENALTY_GOAL)";
    String YELLOWS = "e.eventType IN (YELLOW_CARD, SECOND_YELLOW_RED)";
    String REDS = "e.eventType IN (RED_CARD, SECOND_YELLOW_RED)";

    @Query("SELECT e.player.id AS playerId, "
        + "SUM(CASE WHEN " + GOALS + " THEN 1 ELSE 0 END) AS goals, "
        + "SUM(CASE WHEN " + YELLOWS + " THEN 1 ELSE 0 END) AS yellowCards, "
        + "SUM(CASE WHEN " + REDS + " THEN 1 ELSE 0 END) AS redCards "
        + COUNTABLE_EVENTS + " AND e.player.id IN :ids GROUP BY e.player.id")
    List<CareerStats> careerStats(@Param("ids") List<Long> ids);

    String PLAYER_EVENTS = "SELECT COUNT(e) " + COUNTABLE_EVENTS + " AND e.player = p AND ";

    Page<Player> findByActiveTrueOrderByFullName(Pageable pageable);

    @Query("""
            SELECT p
            FROM Player p
            WHERE p.active = TRUE
                AND lower(p.fullName) LIKE lower(concat('% ', :prefix, '%'))
            ORDER BY p.fullName
            """)
    Page<Player> findActiveByNamePrefix(@Param("prefix") String prefix, Pageable pageable);

    @Query("""
            SELECT p
            FROM Player p
            WHERE (:activeFlag = 0 OR p.active = TRUE)
              AND (:namePattern IS NULL OR lower(p.fullName) LIKE :namePattern)
              AND (:teamId IS NULL OR EXISTS (
                    SELECT 1
                    FROM PlayerTeam pt
                    WHERE pt.player.id = p.id
                      AND pt.team.id = :teamId
                      AND pt.active = TRUE
              ))
                          AND (:seasonId IS NULL OR EXISTS (
                          SELECT 1
                          FROM SeasonPlayer sp
                          WHERE sp.player.id = p.id
                            AND sp.season.id = :seasonId
                            AND sp.active = TRUE
                            AND (:teamId IS NULL OR sp.team.id = :teamId)
                          ))
            """
            + " AND (:goals IS NULL OR (" + PLAYER_EVENTS + GOALS + ") = :goals)"
            + " AND (:yellowCards IS NULL OR (" + PLAYER_EVENTS + YELLOWS + ") = :yellowCards)"
            + " AND (:redCards IS NULL OR (" + PLAYER_EVENTS + REDS + ") = :redCards)"
            + " ORDER BY p.fullName, p.id")
    Page<Player> searchPlayers(
        @Param("activeFlag") int activeFlag,
      @Param("namePattern") String namePattern,
        @Param("teamId") Long teamId,
        @Param("seasonId") Long seasonId,
        @Param("goals") Integer goals,
        @Param("yellowCards") Integer yellowCards,
        @Param("redCards") Integer redCards,
        Pageable pageable
    );

    @Query("""
        SELECT p
        FROM Player p
        WHERE p.active = TRUE
          AND NOT EXISTS (
                SELECT 1 FROM SeasonApplicationPlayer row
                WHERE row.player.id=p.id AND row.application.season.id=:seasonId
                  AND row.application.team.id<>:teamId
                  AND row.application.status=com.footballstats.backend.domain.SeasonApplicationStatus.SUBMITTED
          )
          AND NOT EXISTS (
                SELECT 1 FROM PlayerTeam pt
                WHERE pt.player.id=p.id AND pt.active=TRUE AND pt.team.id<>:teamId
          )
          AND NOT EXISTS (
                SELECT 1
                FROM SeasonPlayer sp
                JOIN sp.season season
                WHERE sp.player.id = p.id
                  AND sp.active = TRUE
                  AND season.active = TRUE
                  AND season.status = com.footballstats.backend.domain.SeasonStatus.ACTIVE
                  AND sp.team.id <> :teamId
          )
          AND NOT EXISTS (
                SELECT 1
                FROM SeasonPlayer sp
                WHERE sp.player.id = p.id
                  AND sp.season.id = :seasonId
                  AND sp.active = TRUE
                  AND sp.team.id = :teamId
          )
        ORDER BY p.fullName
        """)
    List<Player> findActiveAvailableForSeasonAndNotInTeam(@Param("seasonId") Long seasonId, @Param("teamId") Long teamId);

    boolean existsByFullNameIgnoreCase(String fullName);
}
