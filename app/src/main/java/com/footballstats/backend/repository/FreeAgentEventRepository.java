package com.footballstats.backend.repository;

import com.footballstats.backend.domain.FreeAgentEvent;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FreeAgentEventRepository extends JpaRepository<FreeAgentEvent, Long> {
    Optional<FreeAgentEvent> findFirstBySeasonIdAndPlayerIdOrderByIdDesc(Long seasonId, Long playerId);
}
