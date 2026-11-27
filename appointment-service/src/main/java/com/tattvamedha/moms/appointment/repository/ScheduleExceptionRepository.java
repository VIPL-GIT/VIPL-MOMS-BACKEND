package com.tattvamedha.moms.appointment.repository;

import com.tattvamedha.moms.appointment.entity.ScheduleException;
import com.tattvamedha.moms.appointment.entity.enums.ExceptionType;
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

/** Persistence for Schedule exception. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ScheduleExceptionRepository extends JpaRepository<ScheduleException, UUID>, JpaSpecificationExecutor<ScheduleException> {

    Optional<ScheduleException> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<ScheduleException> findByTenantIdAndHospitalIdAndDoctorIdAndExceptionDateAndActiveTrue(UUID t, UUID h, UUID doctorId, LocalDate date);
}
