package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.ProcedureStudy;
import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcedureStudyRepository extends JpaRepository<ProcedureStudy, UUID> {

    Optional<ProcedureStudy> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    Optional<ProcedureStudy> findByClinicalOrderId(UUID clinicalOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ProcedureStudy s where s.id = :id and s.tenantId = :t and s.hospitalId = :h")
    Optional<ProcedureStudy> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    @Query("""
            select s from ProcedureStudy s where s.tenantId = :t and s.hospitalId = :h and s.status in :statuses
              and (:q = '' or lower(s.patientName) like concat('%', :q, '%') or lower(coalesce(s.patientUhid, '')) like concat('%', :q, '%')
                   or lower(s.orderNumber) like concat('%', :q, '%') or lower(s.serviceName) like concat('%', :q, '%'))
            order by case s.priority when 'STAT' then 0 when 'URGENT' then 1 else 2 end, s.orderedAt asc, s.id""")
    Page<ProcedureStudy> worklist(@Param("t") UUID t, @Param("h") UUID h, @Param("statuses") Collection<ProcedureStudyStatus> statuses,
                                  @Param("q") String q, Pageable page);

    List<ProcedureStudy> findByTenantIdAndPatientIdAndStatusOrderByVerifiedAtDesc(UUID tenantId, UUID patientId, ProcedureStudyStatus status);

    List<ProcedureStudy> findByTenantIdAndHospitalIdAndPatientIdOrderByOrderedAtDesc(UUID tenantId, UUID hospitalId, UUID patientId);

    long countByTenantIdAndHospitalIdAndStatus(UUID tenantId, UUID hospitalId, ProcedureStudyStatus status);
}
