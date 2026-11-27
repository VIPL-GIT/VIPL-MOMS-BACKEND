package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.HealthcareConsumerRegistration;
import com.tattvamedha.moms.auth.entity.enums.ConsumerRegistrationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HealthcareConsumerRegistrationRepository
        extends JpaRepository<HealthcareConsumerRegistration, UUID> {
    long countByNormalizedIdentifierAndIssuedAtAfter(String normalizedIdentifier, Instant issuedAfter);
    List<HealthcareConsumerRegistration> findAllByNormalizedIdentifierAndStatus(
            String normalizedIdentifier, ConsumerRegistrationStatus status);
    Optional<HealthcareConsumerRegistration> findByRegistrationTokenHash(String registrationTokenHash);
}
