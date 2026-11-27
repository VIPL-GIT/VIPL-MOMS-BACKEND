package com.tattvamedha.moms.department.service;

import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.exception.ConflictException;
import com.tattvamedha.moms.department.exception.ResourceNotFoundException;
import com.tattvamedha.moms.department.integration.DepartmentReferenceClient;
import com.tattvamedha.moms.department.repository.DepartmentRepository;
import com.tattvamedha.moms.department.security.CurrentActor;
import com.tattvamedha.moms.department.security.DepartmentAccessGuard;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Permanently deletes a department that was created by mistake and never used.
 *
 * <p>Allowed only for a DRAFT or INACTIVE department that has stayed unchanged for the quiet period, has no
 * sub-departments, heads, specialties or mappings, and that no other service references (staff, rooms, wards,
 * schedules, encounters, charges, catalogue, stores). Every other service must answer; otherwise nothing is deleted.
 * The status history and audit log are kept (neither has a foreign key to the department any more).</p>
 */
@Service
public class DepartmentDeletionService {

    private static final Logger log = LoggerFactory.getLogger(DepartmentDeletionService.class);

    private final DepartmentRepository departments;
    private final DepartmentAccessGuard guard;
    private final DepartmentAuditService audit;
    private final DepartmentReferenceClient references;
    private final JdbcTemplate jdbc;
    private final Duration quietPeriod;

    public DepartmentDeletionService(DepartmentRepository departments, DepartmentAccessGuard guard, DepartmentAuditService audit,
                                     DepartmentReferenceClient references, JdbcTemplate jdbc,
                                     @Value("${moms.department.deletion.quiet-period-seconds:60}") long quietSeconds) {
        this.departments = departments;
        this.guard = guard;
        this.audit = audit;
        this.references = references;
        this.jdbc = jdbc;
        this.quietPeriod = Duration.ofSeconds(Math.max(0, quietSeconds));
    }

    @Transactional
    public void delete(UUID id, CurrentActor actor) {
        log.info("Permanent deletion requested type=department id={} actorId={}", id, actor.userId());
        Department department = departments.lockForDelete(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found. It may already have been deleted."));
        guard.requireManage(actor, department);

        if (department.getStatus() != DepartmentStatus.DRAFT && department.getStatus() != DepartmentStatus.INACTIVE) {
            block(id, "DEACTIVATE_BEFORE_DELETE", "Deactivate this department before deleting it permanently.");
        }
        Instant changed = department.getUpdatedAt();
        if (changed != null && !quietPeriod.isZero() && changed.plus(quietPeriod).isAfter(Instant.now())) {
            block(id, "RECENTLY_CHANGED", "This department was changed moments ago. Wait about " + quietPeriod.toSeconds()
                    + " seconds for any in-progress work to finish, then delete it.");
        }
        if (departments.existsByParentDepartmentId(id)) {
            block(id, "DEPARTMENT_HAS_SUB_DEPARTMENTS", "This department cannot be deleted because it has sub-departments. Delete or move them first.");
        }
        for (Map.Entry<String, String> local : Map.of(
                "department_head_assignments", "head assignments",
                "department_specialties", "specialties",
                "department_service_mappings", "service mappings",
                "department_location_mappings", "location mappings").entrySet()) {
            Boolean exists = jdbc.queryForObject("select exists(select 1 from " + local.getKey() + " where department_id = ?)", Boolean.class, id);
            if (Boolean.TRUE.equals(exists)) {
                block(id, "DEPARTMENT_HAS_" + local.getKey().replace("department_", "").toUpperCase(),
                        "This department cannot be deleted because it has " + local.getValue() + ". Remove them first.");
            }
        }
        for (Map.Entry<String, String> holder : DepartmentReferenceClient.HOLDERS) {
            long n = references.references(holder.getKey(), id, department.getTenantId(), department.getHospitalId());
            if (n > 0) {
                block(id, "DEPARTMENT_IN_USE", "This department cannot be deleted because it is used in "
                        + holder.getValue() + ". Keep it deactivated instead.");
            }
        }

        // Tombstone in the same transaction: the reconciler re-asks every holder for a day afterwards and raises an
        // ERROR if a late reference appears (a consumer that was down, a request that outlived its timeout).
        com.tattvamedha.moms.common.persistence.DeletionReconciler.recordTombstone(jdbc, "department", id,
                department.getTenantId(), department.getHospitalId(), DepartmentReferenceClient.remotes());

        audit.record(department, actor.userId(), "DEPARTMENT_DELETED", "Department", id,
                "Department " + department.getDepartmentCode() + " permanently deleted");
        departments.delete(department);
        departments.flush();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.info("Permanently deleted type=department id={} hospitalId={} actorId={}", id, department.getHospitalId(), actor.userId());
            }
        });
    }

    private static void block(UUID id, String code, String message) {
        log.warn("Department deletion blocked code={} id={}", code, id);
        throw new ConflictException(code, message);
    }
}
