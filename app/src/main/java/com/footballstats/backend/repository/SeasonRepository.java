package com.footballstats.backend.repository;

import com.footballstats.backend.domain.Season;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SeasonRepository extends JpaRepository<Season, Long> {

    List<Season> findAllByActiveTrueOrderByCreatedAtDescIdDesc();

    List<Season> findAllByOrderByCreatedAtDescIdDesc();

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select s from Season s where s.id = :id")
    Optional<Season> findForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    boolean existsByActiveTrueAndStatus(com.footballstats.backend.domain.SeasonStatus status);

    boolean existsByNameIgnoreCase(String name);

    Optional<Season> findByNameIgnoreCase(String name);
}
