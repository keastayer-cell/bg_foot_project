package com.footballstats.backend.repository;

import com.footballstats.backend.domain.Team;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TeamRepository extends JpaRepository<Team, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Team t where t.id in :ids order by t.id")
    List<Team> lockForScheduling(@Param("ids") List<Long> ids);

	List<Team> findAllByActiveTrueOrderByNameAsc();

	List<Team> findAllByOrderByNameAsc();

	Optional<Team> findByNameIgnoreCase(String name);
}
