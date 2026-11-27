package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.UserAccount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for UserAccount. */
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {
    Optional<UserAccount> findByNormalizedUsername(String normalizedUsername);
    Optional<UserAccount> findByNormalizedEmail(String normalizedEmail);
    Optional<UserAccount> findByNormalizedMobile(String normalizedMobile);
    boolean existsByNormalizedUsername(String normalizedUsername);
    boolean existsByNormalizedEmail(String normalizedEmail);
    boolean existsByNormalizedMobile(String normalizedMobile);
    Optional<UserAccount> findByPrimeSuperAdminTrue();
    Optional<UserAccount> findByStaffId(UUID staffId);
    Optional<UserAccount> findByPersonId(UUID personId);
    long countByPrimeSuperAdminTrue();
    List<UserAccount> findAllByPrimaryHospitalId(UUID primaryHospitalId);
    List<UserAccount> findAllByOrganizationId(UUID organizationId);

    /**
     * Administrator user list, filtered and paged in PostgreSQL. A null hospital/organization means "not restricted
     * by that column"; the caller always applies the actor's scope. {@code q} is a lower-cased %term% or empty.
     */
    @org.springframework.data.jpa.repository.Query("""
            select u from UserAccount u
            where (:hospitalId is null or u.primaryHospitalId = :hospitalId)
              and (:organizationId is null or u.organizationId = :organizationId)
              and u.accountStatus in :statuses
              and (:q = ''
                   or lower(u.displayName) like :q
                   or u.normalizedUsername like :q
                   or u.normalizedEmail like :q
                   or u.normalizedMobile like :q)
            """)
    org.springframework.data.domain.Page<UserAccount> search(
            @org.springframework.data.repository.query.Param("hospitalId") UUID hospitalId,
            @org.springframework.data.repository.query.Param("organizationId") UUID organizationId,
            @org.springframework.data.repository.query.Param("statuses") java.util.Collection<com.tattvamedha.moms.auth.entity.enums.AccountStatus> statuses,
            @org.springframework.data.repository.query.Param("q") String q,
            org.springframework.data.domain.Pageable pageable);
}
