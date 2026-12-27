package com.footballstats.backend.repository;

import com.footballstats.backend.domain.SeasonPlayoffBracket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SeasonPlayoffBracketRepository extends JpaRepository<SeasonPlayoffBracket, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select b from SeasonPlayoffBracket b where b.season.id = :seasonId")
    Optional<SeasonPlayoffBracket> lockBySeasonId(@org.springframework.data.repository.query.Param("seasonId") Long seasonId);

    Optional<SeasonPlayoffBracket> findBySeason_Id(Long seasonId);
}