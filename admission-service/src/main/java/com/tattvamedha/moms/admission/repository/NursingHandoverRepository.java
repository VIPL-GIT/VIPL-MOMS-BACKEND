package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.NursingHandover;
import com.tattvamedha.moms.admission.entity.enums.HandoverStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NursingHandoverRepository extends JpaRepository<NursingHandover, UUID> {

    Optional<NursingHandover> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<NursingHandover> findByTenantIdAndHospitalIdAndWard_IdInAndHandedOverAtAfterOrderByHandedOverAtDesc(
            UUID tenantId, UUID hospitalId, Collection<UUID> wardIds, Instant after, Pageable page);

    long countByTenantIdAndHospitalIdAndWard_IdAndStatus(UUID tenantId, UUID hospitalId, UUID wardId, HandoverStatus status);
}
