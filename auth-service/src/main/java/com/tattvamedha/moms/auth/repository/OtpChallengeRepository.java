package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.OtpChallenge;
import com.tattvamedha.moms.auth.entity.enums.ChallengeStatus;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence operations for OTP challenges. */
public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, UUID> {

    /**
     * Serializes OTP verification for one challenge.
     *
     * <p>The mobile OTP input can complete at almost the same instant that a
     * user taps Verify. Without a database lock, two requests can observe the
     * same PENDING challenge concurrently. For first login that can produce two
     * setup-token issuance attempts and leave the UI holding a superseded
     * one-time token. PostgreSQL row locking makes verification atomic.</p>
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select challenge from OtpChallenge challenge where challenge.id = :id")
    Optional<OtpChallenge> findByIdForVerification(@Param("id") UUID id);

    List<OtpChallenge> findAllByUserAccountIdAndStatus(
            UUID userAccountId, ChallengeStatus status);

    List<OtpChallenge> findAllByUserAccountIdAndPurposeAndStatus(
            UUID userAccountId, OtpPurpose purpose, ChallengeStatus status);

    long countByUserAccountIdAndIssuedAtAfter(
            UUID userAccountId, java.time.Instant issuedAfter);
}
