package com.footballstats.backend.service;

import com.footballstats.backend.domain.SeasonStatus;
import com.footballstats.backend.domain.Team;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;


// Requires a disposable PostgreSQL database with work and mailer schemas (test profile uses create-drop).
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "standings.postgres.test", matches = "true")
@SpringBootTest
@ActiveProfiles("test")
class StandingsConcurrencyTest {
    @Autowired SeasonService seasons;
    @Autowired SeasonStandingsService standings;
    @Autowired EntityManager em;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;

    @Test void sameSeasonRecalculationsWaitForCommitAndKeepBothRows() throws Exception {
        Long id = transactions.execute(tx -> {
            var season = seasons.createSeason("Parallel", 1, false, null, null, SeasonStatus.DRAFT,
                25, 11, null, null, false, null, null, List.of(), 3, 1, 2, null);
            var ids = List.of("Alpha", "Beta").stream().map(name -> {
                Team team = new Team();
                team.setName(name);
                em.persist(team);
                return team.getId();
            }).toList();
            seasons.replaceSeasonTeams(season.getId(), ids, null);
            return season.getId();
        });
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> transactions.executeWithoutResult(tx -> {
                standings.recalculateSeasonStandings(id, null);
                em.flush();
                ready.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            }));
            try {
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                var second = pool.submit(() -> transactions.executeWithoutResult(tx -> {
                    started.countDown();
                    standings.recalculateSeasonStandings(id, null);
                }));
                assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
                // Verify an actual PostgreSQL lock wait, not just a delayed worker.
                boolean waiting = false;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (!waiting && System.nanoTime() < deadline) {
                    waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                        select exists (select 1 from pg_stat_activity
                            where datname = current_database() and wait_event_type = 'Lock'
                              and query like '%w_season %' and cardinality(pg_blocking_pids(pid)) > 0)
                        """, Boolean.class));
                    if (!waiting) Thread.sleep(25);
                }
                assertThat(waiting).isTrue();
                assertThat(second.isDone()).isFalse();
                release.countDown();
                second.get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
                first.get(5, TimeUnit.SECONDS);
            }
        }
        assertThat(standings.getSeasonStandings(id).rows()).extracting(row -> row.getTeam().getName())
            .containsExactlyInAnyOrder("Alpha", "Beta");
    }
}
