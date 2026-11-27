package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.Infusion;
import com.tattvamedha.moms.treatment.entity.enums.InfusionStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InfusionRepository extends JpaRepository<Infusion, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Infusion i where i.id = :id and i.tenantId = :t and i.hospitalId = :h")
    Optional<Infusion> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    @Query("select i from Infusion i join fetch i.item where i.tenantId = :t and i.hospitalId = :h and i.admissionId in :admissions"
            + " order by i.startedAt desc")
    List<Infusion> forAdmissions(@Param("t") UUID t, @Param("h") UUID h, @Param("admissions") Collection<UUID> admissions);

    Optional<Infusion> findFirstByItem_IdAndStatusIn(UUID itemId, Collection<InfusionStatus> statuses);

    long countByTenantIdAndHospitalIdAndAdmissionIdAndStatusIn(UUID t, UUID h, UUID admissionId, Collection<InfusionStatus> statuses);
}
