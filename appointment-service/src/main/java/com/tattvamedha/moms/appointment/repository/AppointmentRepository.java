package com.tattvamedha.moms.appointment.repository;

import com.tattvamedha.moms.appointment.entity.Appointment;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;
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

/** Persistence for Appointment. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface AppointmentRepository extends JpaRepository<Appointment, UUID>, JpaSpecificationExecutor<Appointment> {

    Optional<Appointment> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    /** Every appointment of one patient in the tenant, in all hospitals (used to refresh the stored patient details). */
    List<Appointment> findByTenantIdAndPatientId(UUID tenantId, UUID patientId);
    @Query("select count(a) from Appointment a where a.tenantId = :t and a.hospitalId = :h and a.doctorId = :doctorId and a.appointmentDate = :date and a.startTime = :start and a.status in :active")
    long countActiveInSlot(@Param("t") UUID t, @Param("h") UUID h, @Param("doctorId") UUID doctorId, @Param("date") LocalDate date, @Param("start") java.time.LocalTime start, @Param("active") java.util.Collection<com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus> active);
    @Query("select a from Appointment a where a.tenantId = :t and a.hospitalId = :h and a.doctorId = :doctorId and a.appointmentDate = :date and a.status in :active")
    List<Appointment> findActiveForDoctorOnDate(@Param("t") UUID t, @Param("h") UUID h, @Param("doctorId") UUID doctorId, @Param("date") LocalDate date, @Param("active") java.util.Collection<com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus> active);
    @Query("select coalesce(max(a.tokenNumber), 0) from Appointment a where a.tenantId = :t and a.hospitalId = :h and a.doctorId = :doctorId and a.appointmentDate = :date")
    int maxToken(@Param("t") UUID t, @Param("h") UUID h, @Param("doctorId") UUID doctorId, @Param("date") LocalDate date);
    @Query("select count(a) > 0 from Appointment a where a.tenantId = :t and a.hospitalId = :h and a.patientId = :patientId and a.appointmentDate = :date and a.startTime < :end and a.endTime > :start and a.status in :active")
    boolean patientHasOverlap(@Param("t") UUID t, @Param("h") UUID h, @Param("patientId") UUID patientId, @Param("date") LocalDate date, @Param("start") java.time.LocalTime start, @Param("end") java.time.LocalTime end, @Param("active") java.util.Collection<com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus> active);
    @Query("select count(a) > 0 from Appointment a where a.tenantId = :t and a.hospitalId <> :h and a.doctorId = :doctorId and a.appointmentDate = :date and a.startTime < :end and a.endTime > :start and a.status in :active")
    boolean doctorBusyElsewhere(@Param("t") UUID t, @Param("h") UUID h, @Param("doctorId") UUID doctorId, @Param("date") LocalDate date, @Param("start") java.time.LocalTime start, @Param("end") java.time.LocalTime end, @Param("active") java.util.Collection<com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus> active);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    java.util.Optional<Appointment> lockById(@Param("id") UUID id);
}
