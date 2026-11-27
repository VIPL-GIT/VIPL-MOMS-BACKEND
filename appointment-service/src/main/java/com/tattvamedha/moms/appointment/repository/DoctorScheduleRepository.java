package com.tattvamedha.moms.appointment.repository;

import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.entity.enums.Weekday;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for Doctor schedule. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, UUID>, JpaSpecificationExecutor<DoctorSchedule> {

    Optional<DoctorSchedule> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from DoctorSchedule s where s.id = :id and s.tenantId = :t and s.hospitalId = :h")
    Optional<DoctorSchedule> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
    List<DoctorSchedule> findByTenantIdAndHospitalIdAndDoctorIdAndStatus(UUID t, UUID h, UUID doctorId, com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus status);
    List<DoctorSchedule> findByTenantIdAndHospitalIdAndStatus(UUID t, UUID h, com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus status);
}
