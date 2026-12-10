package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleReferral;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface TeleReferralRepository extends JpaRepository<TeleReferral, UUID> {

    @Query("""
            SELECT r FROM TeleReferral r
            WHERE r.tenantId = :tenantId AND r.toHospitalId = :hospitalId
              AND (:status IS NULL OR r.status = :status)
              AND (:overdue = FALSE OR (r.status = com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus.REQUESTED AND r.dueAt < :now))
            """)
    Page<TeleReferral> incoming(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
                                @Param("status") TeleReferralStatus status, @Param("overdue") boolean overdue,
                                @Param("now") Instant now, Pageable page);

    @Query("""
            SELECT r FROM TeleReferral r
            WHERE r.tenantId = :tenantId AND r.fromHospitalId = :hospitalId
              AND (:status IS NULL OR r.status = :status)
            """)
    Page<TeleReferral> outgoing(@Param("tenantId") UUID tenantId, @Param("hospitalId") UUID hospitalId,
                                @Param("status") TeleReferralStatus status, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TeleReferral r WHERE r.id = :id AND r.tenantId = :tenantId")
    java.util.Optional<TeleReferral> lock(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    /** Waiting past their response target (the escalation job). */
    @Query("SELECT r.id FROM TeleReferral r WHERE r.status = com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus.REQUESTED AND r.dueAt < :now AND r.overdueNotified = FALSE ORDER BY r.dueAt")
    List<UUID> overdueIds(@Param("now") Instant now, Pageable page);

    /** Referrals raised per referring facility. Rows: hospitalId, count. */
    @Query(value = """
            SELECT from_hospital_id, COUNT(*) FROM tele_referrals
            WHERE tenant_id = :tenantId AND created_at >= CAST(:from AS date) AND created_at < CAST(:to AS date) + 1
            GROUP BY from_hospital_id
            """, nativeQuery = true)
    List<Object[]> sentBySpoke(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Referrals per AAM service package (not cancelled). Rows: package, count. */
    @Query(value = """
            SELECT service_package, COUNT(*) FROM tele_referrals
            WHERE tenant_id = :tenantId AND created_at >= CAST(:from AS date) AND created_at < CAST(:to AS date) + 1
              AND service_package IS NOT NULL AND status <> 'CANCELLED'
            GROUP BY service_package
            """, nativeQuery = true)
    List<Object[]> byServicePackage(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Per receiving hub. Rows: hospitalId, name, received, advised, declined, open, overdue, response minutes sum, responded. */
    @Query(value = """
            SELECT to_hospital_id, MAX(to_hospital_name),
                   COUNT(*),
                   COUNT(*) FILTER (WHERE status IN ('ADVISED', 'CLOSED')),
                   COUNT(*) FILTER (WHERE status = 'DECLINED'),
                   COUNT(*) FILTER (WHERE status IN ('REQUESTED', 'ACCEPTED')),
                   COUNT(*) FILTER (WHERE status = 'REQUESTED' AND due_at < :now),
                   COALESCE(SUM(EXTRACT(EPOCH FROM (accepted_at - created_at)) / 60.0) FILTER (WHERE accepted_at IS NOT NULL), 0),
                   COUNT(*) FILTER (WHERE accepted_at IS NOT NULL)
            FROM tele_referrals
            WHERE tenant_id = :tenantId AND created_at >= CAST(:from AS date) AND created_at < CAST(:to AS date) + 1
            GROUP BY to_hospital_id
            """, nativeQuery = true)
    List<Object[]> summarise(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                             @Param("now") Instant now);
}
