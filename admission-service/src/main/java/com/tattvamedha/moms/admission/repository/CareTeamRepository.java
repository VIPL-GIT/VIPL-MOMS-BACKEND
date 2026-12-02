package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.CareTeamMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CareTeamRepository extends JpaRepository<CareTeamMember, UUID> {

    List<CareTeamMember> findByTenantIdAndHospitalIdAndAdmissionIdOrderByStartedAtAsc(UUID tenantId, UUID hospitalId, UUID admissionId);

    @Query("SELECT m FROM CareTeamMember m WHERE m.tenantId = ?1 AND m.hospitalId = ?2 AND m.admissionId = ?3 AND m.endedAt IS NULL")
    List<CareTeamMember> open(UUID tenantId, UUID hospitalId, UUID admissionId);

    @Query("SELECT m FROM CareTeamMember m WHERE m.tenantId = ?1 AND m.hospitalId = ?2 AND m.admissionId = ?3 AND m.staffId = ?4 AND m.endedAt IS NULL")
    List<CareTeamMember> openFor(UUID tenantId, UUID hospitalId, UUID admissionId, UUID staffId);

    @Query("SELECT m FROM CareTeamMember m WHERE m.tenantId = ?1 AND m.hospitalId = ?2 AND m.staffId = ?3 AND m.endedAt IS NULL")
    List<CareTeamMember> openForStaff(UUID tenantId, UUID hospitalId, UUID staffId);

    Optional<CareTeamMember> findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndSourceId(UUID tenantId, UUID hospitalId,
                                                                                                 UUID admissionId, String sourceType, UUID sourceId);

    Optional<CareTeamMember> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}
