package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.AdmissionWristband;
import com.tattvamedha.moms.admission.entity.enums.WristbandStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdmissionWristbandRepository extends JpaRepository<AdmissionWristband, UUID> {

    Optional<AdmissionWristband> findByToken(String token);

    Optional<AdmissionWristband> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from AdmissionWristband w where w.admission.id = :admission and w.status = :status")
    Optional<AdmissionWristband> lockByAdmissionAndStatus(@Param("admission") UUID admissionId, @Param("status") WristbandStatus status);

    Optional<AdmissionWristband> findByAdmission_IdAndStatus(UUID admissionId, WristbandStatus status);

    List<AdmissionWristband> findByAdmission_IdOrderByIssuedAtDesc(UUID admissionId);
}
