package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.MedicationAdministration;
import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicationAdministrationRepository extends JpaRepository<MedicationAdministration, UUID> {

    Optional<MedicationAdministration> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<MedicationAdministration> findByItem_IdInOrderByAdministeredAtDesc(Collection<UUID> itemIds);

    Optional<MedicationAdministration> findByTenantIdAndHospitalIdAndIdempotencyKey(UUID tenantId, UUID hospitalId, String key);

    boolean existsByItem_IdAndOutcomeAndEnteredInErrorAtIsNullAndAdministeredAtAfter(UUID itemId, AdministrationOutcome outcome,
                                                                                     Instant after);
}
