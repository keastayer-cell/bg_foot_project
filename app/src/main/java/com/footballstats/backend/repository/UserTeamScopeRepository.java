package com.footballstats.backend.repository;

import com.footballstats.backend.domain.UserTeamScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;

public interface UserTeamScopeRepository extends JpaRepository<UserTeamScope, Long> {

    List<UserTeamScope> findByUser_IdAndActiveTrue(Long userId);

    default Optional<UserTeamScope> currentScope(Long userId) {
        OffsetDateTime now = OffsetDateTime.now();
        var scopes = findByUser_IdAndActiveTrue(userId).stream()
            .filter(scope -> scope.isEffectiveAt(now)).toList();
        if (scopes.size() > 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Назначено несколько команд. Обратитесь к администратору для исправления доступа.");
        }
        return scopes.stream().findFirst();
    }

    default UserTeamScope requireCurrentScope(Long userId) {
        return currentScope(userId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.FORBIDDEN, "Нет действующего назначения команды."));
    }

    @org.springframework.data.jpa.repository.Query("""
        select s from UserTeamScope s join fetch s.user u join fetch s.team t
        where t.id = :teamId and t.active = true and s.active = true
          and (s.validFrom is null or s.validFrom <= :now)
          and (s.validTo is null or s.validTo > :now)
          and exists (select r.id from UserRole r where r.user = u and r.active = true
                      and r.role.code = com.footballstats.backend.domain.RoleCode.TEAM_REP)
          and not exists (select other.id from UserTeamScope other
              where other.user = u and other.id <> s.id and other.active = true and other.team.active = true
                and (other.validFrom is null or other.validFrom <= :now)
                and (other.validTo is null or other.validTo > :now))
        """)
    List<UserTeamScope> findNotificationRecipients(
        @org.springframework.data.repository.query.Param("teamId") Long teamId,
        @org.springframework.data.repository.query.Param("now") OffsetDateTime now);

    Optional<UserTeamScope> findByUser_IdAndTeam_IdAndActiveTrue(Long userId, Long teamId);
}
