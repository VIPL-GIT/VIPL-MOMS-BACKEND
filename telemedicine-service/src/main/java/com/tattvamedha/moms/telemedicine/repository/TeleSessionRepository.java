package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeleSessionRepository extends JpaRepository<TeleSession, UUID> {

    Optional<TeleSession> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    Optional<TeleSession> findByTenantIdAndAppointmentId(UUID tenantId, UUID appointmentId);

    @Query("""
            SELECT s FROM TeleSession s
            WHERE s.tenantId = :tenantId AND s.hospitalId = :hospitalId AND s.scheduledDate = :date
              AND (:doctorId IS NULL OR s.doctorId = :doctorId)
            ORDER BY s.scheduledStart, s.sessionNumber
            """)
    List<TeleSession> findDay(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
                              @Param("date") LocalDate date, @Param("doctorId") UUID doctorId, Pageable page);

    /** Sessions of the patients linked to a MOMS Patient app account, newest first. */
    @Query("""
            SELECT s FROM TeleSession s
            WHERE s.tenantId = :tenantId AND s.patientId = :patientId AND s.appointmentId IS NOT NULL AND s.scheduledDate >= :from
            ORDER BY s.scheduledDate DESC, s.scheduledStart DESC
            """)
    List<TeleSession> findForPatient(@Param("tenantId") UUID tenantId, @Param("patientId") UUID patientId,
                                     @Param("from") LocalDate from, Pageable page);

    /** Per hospital and status, for the organisation dashboard. Rows: hospitalId, status, count, sum of minutes. */
    @Query(value = """
            SELECT hospital_id, status, COUNT(*) AS sessions,
                   COALESCE(SUM(EXTRACT(EPOCH FROM (ended_at - started_at)) / 60.0)
                            FILTER (WHERE started_at IS NOT NULL AND ended_at IS NOT NULL), 0) AS minutes,
                   COUNT(*) FILTER (WHERE started_at IS NOT NULL AND ended_at IS NOT NULL) AS timed
            FROM tele_sessions
            WHERE tenant_id = :tenantId AND scheduled_date BETWEEN :from AND :to
            GROUP BY hospital_id, status
            """, nativeQuery = true)
    List<Object[]> summarise(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Completed teleconsultations per AAM service package. Rows: package, count. */
    @Query(value = """
            SELECT service_package, COUNT(*) FROM tele_sessions
            WHERE tenant_id = :tenantId AND scheduled_date BETWEEN :from AND :to AND service_package IS NOT NULL AND status = 'ENDED'
            GROUP BY service_package
            """, nativeQuery = true)
    List<Object[]> byServicePackage(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
