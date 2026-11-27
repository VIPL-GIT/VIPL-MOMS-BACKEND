package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.MedicationDoseTask;
import com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationDoseTaskRepository extends JpaRepository<MedicationDoseTask, UUID> {

    Optional<MedicationDoseTask> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from MedicationDoseTask t where t.id = :id and t.tenantId = :t and t.hospitalId = :h")
    Optional<MedicationDoseTask> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    @Query("select t from MedicationDoseTask t join fetch t.item where t.tenantId = :t and t.hospitalId = :h"
            + " and t.admissionId in :admissions and t.dueAt >= :from and t.dueAt < :to order by t.dueAt")
    List<MedicationDoseTask> inWindow(@Param("t") UUID t, @Param("h") UUID h, @Param("admissions") Collection<UUID> admissions,
                                      @Param("from") Instant from, @Param("to") Instant to);

    List<MedicationDoseTask> findByItem_IdOrderByDueAtAsc(UUID itemId);

    List<MedicationDoseTask> findByItem_IdInAndDueAtGreaterThanEqualOrderByDueAtAsc(Collection<UUID> itemIds, Instant from);

    @Query("select t.dueAt from MedicationDoseTask t where t.item.id = :item and t.dueAt >= :from and t.dueAt < :to")
    List<Instant> dueTimes(@Param("item") UUID itemId, @Param("from") Instant from, @Param("to") Instant to);

    /** Doses not yet charted stop being due (order stopped or held, patient discharged). Charted doses are untouched. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MedicationDoseTask t set t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.CANCELLED,"
            + " t.cancelledAt = :now, t.cancelReason = :reason, t.claimedBy = null, t.claimedByName = null, t.claimedAt = null,"
            + " t.version = t.version + 1"
            + " where t.item.id = :item and t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.SCHEDULED and t.dueAt >= :from")
    int cancelOpen(@Param("item") UUID itemId, @Param("from") Instant from, @Param("now") Instant now, @Param("reason") String reason);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MedicationDoseTask t set t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.CANCELLED,"
            + " t.cancelledAt = :now, t.cancelReason = :reason, t.claimedBy = null, t.claimedByName = null, t.claimedAt = null,"
            + " t.version = t.version + 1"
            + " where t.tenantId = :t and t.hospitalId = :h and t.admissionId = :admission"
            + " and t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.SCHEDULED")
    int cancelOpenForAdmission(@Param("t") UUID t, @Param("h") UUID h, @Param("admission") UUID admissionId,
                               @Param("now") Instant now, @Param("reason") String reason);

    /** Inserts a scheduled dose unless that order already has one at that time (safe under concurrent worklist reads). */
    @Modifying
    @Query(value = "insert into medication_dose_tasks (id, tenant_id, hospital_id, prescription_item_id, prescription_id, encounter_id,"
            + " admission_id, patient_id, due_at, status, created_at, updated_at, version)"
            + " values (:id, :t, :h, :item, :rx, :enc, :adm, :patient, :due, 'SCHEDULED', now(), now(), 0)"
            + " on conflict (prescription_item_id, due_at) do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h, @Param("item") UUID item, @Param("rx") UUID rx,
                       @Param("enc") UUID encounter, @Param("adm") UUID admission, @Param("patient") UUID patient, @Param("due") Instant due);

    /** Resuming a held order brings back its future doses that were set aside by the hold. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MedicationDoseTask t set t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.SCHEDULED,"
            + " t.cancelledAt = null, t.cancelReason = null, t.version = t.version + 1"
            + " where t.item.id = :item and t.status = com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus.CANCELLED"
            + " and t.cancelReason like 'On hold:%' and t.dueAt >= :from")
    int restoreHeld(@Param("item") UUID itemId, @Param("from") Instant from);

    long countByTenantIdAndHospitalIdAndAdmissionIdAndStatus(UUID t, UUID h, UUID admissionId, DoseTaskStatus status);
}
