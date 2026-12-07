package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountKind;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for UserAccount. */
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {
    Optional<UserAccount> findByNormalizedUsername(String normalizedUsername);
    boolean existsByNormalizedUsername(String normalizedUsername);

    // A mobile number or email is unique within each kind of account (patient, or staff/administrator), not across
    // both: one person may have a Swastya patient account and a staff account with the same contacts (V48).
    Optional<UserAccount> findByNormalizedEmailAndUserType(String normalizedEmail, UserType userType);
    Optional<UserAccount> findByNormalizedEmailAndUserTypeNot(String normalizedEmail, UserType userType);
    Optional<UserAccount> findByNormalizedMobileAndUserType(String normalizedMobile, UserType userType);
    Optional<UserAccount> findByNormalizedMobileAndUserTypeNot(String normalizedMobile, UserType userType);

    default Optional<UserAccount> findByEmail(AccountKind kind, String normalizedEmail) {
        if (normalizedEmail == null) return Optional.empty();
        return kind == AccountKind.PATIENT
                ? findByNormalizedEmailAndUserType(normalizedEmail, UserType.HEALTHCARE_USER_CONSUMER)
                : findByNormalizedEmailAndUserTypeNot(normalizedEmail, UserType.HEALTHCARE_USER_CONSUMER);
    }

    default Optional<UserAccount> findByMobile(AccountKind kind, String normalizedMobile) {
        if (normalizedMobile == null) return Optional.empty();
        return kind == AccountKind.PATIENT
                ? findByNormalizedMobileAndUserType(normalizedMobile, UserType.HEALTHCARE_USER_CONSUMER)
                : findByNormalizedMobileAndUserTypeNot(normalizedMobile, UserType.HEALTHCARE_USER_CONSUMER);
    }

    default boolean emailTaken(AccountKind kind, String normalizedEmail) {
        return findByEmail(kind, normalizedEmail).isPresent();
    }

    default boolean mobileTaken(AccountKind kind, String normalizedMobile) {
        return findByMobile(kind, normalizedMobile).isPresent();
    }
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
