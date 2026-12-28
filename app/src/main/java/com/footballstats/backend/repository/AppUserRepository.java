package com.footballstats.backend.repository;

import com.footballstats.backend.domain.AppUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.id = :id")
    Optional<AppUser> findForTeamAssignment(@Param("id") Long id);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    Optional<AppUser> findByEmailIgnoreCase(String email);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<AppUser> findByPasswordResetTokenHash(String passwordResetTokenHash);

    @Query("""
        SELECT u
        FROM AppUser u
        WHERE (:name IS NULL OR lower(u.name) LIKE :name)
          AND (:email IS NULL OR lower(u.email) LIKE :email)
        ORDER BY u.email
        """)
    Page<AppUser> searchUsers(
        @Param("name") String name,
        @Param("email") String email,
        Pageable pageable
    );

    @Query("""
        SELECT DISTINCT u
        FROM AppUser u
        JOIN UserRole ur ON ur.user = u
        WHERE ur.active = true
          AND ur.role.code = :roleCode
          AND (:name IS NULL OR lower(u.name) LIKE :name)
          AND (:email IS NULL OR lower(u.email) LIKE :email)
        ORDER BY u.email
        """)
    Page<AppUser> searchUsersByRole(
        @Param("name") String name,
        @Param("email") String email,
        @Param("roleCode") com.footballstats.backend.domain.RoleCode roleCode,
        Pageable pageable
    );
}
