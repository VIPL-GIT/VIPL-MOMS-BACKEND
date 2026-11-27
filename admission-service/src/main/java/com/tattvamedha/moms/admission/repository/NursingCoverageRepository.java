package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.NursingCoverage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Nursing roster. Every lookup is qualified by tenant and hospital. */
public interface NursingCoverageRepository extends JpaRepository<NursingCoverage, UUID> {

    Optional<NursingCoverage> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    /** Coverage of one staff member that overlaps [from, to). */
    @Query("select c from NursingCoverage c where c.tenantId = :t and c.hospitalId = :h and c.staffId = :staff"
            + " and c.cancelledAt is null and c.startsAt < :to and c.endsAt > :from order by c.startsAt")
    List<NursingCoverage> overlapping(@Param("t") UUID t, @Param("h") UUID h, @Param("staff") UUID staff,
                                      @Param("from") Instant from, @Param("to") Instant to);

    /** Everyone's coverage overlapping [from, to) at this hospital. */
    @Query("select c from NursingCoverage c where c.tenantId = :t and c.hospitalId = :h"
            + " and c.cancelledAt is null and c.startsAt < :to and c.endsAt > :from order by c.startsAt, c.staffName")
    List<NursingCoverage> inPeriod(@Param("t") UUID t, @Param("h") UUID h, @Param("from") Instant from, @Param("to") Instant to);

    /** Roster history (including cancelled entries) overlapping [from, to). */
    @Query("select c from NursingCoverage c where c.tenantId = :t and c.hospitalId = :h"
            + " and c.startsAt < :to and c.endsAt > :from"
            + " and (:staff is null or c.staffId = :staff) order by c.startsAt desc, c.staffName")
    List<NursingCoverage> history(@Param("t") UUID t, @Param("h") UUID h, @Param("staff") UUID staff,
                                  @Param("from") Instant from, @Param("to") Instant to);
}
