package com.tattvamedha.moms.hospital.service;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.entity.HospitalAuditLog;
import com.tattvamedha.moms.hospital.repository.HospitalAuditLogRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Writes the hospital audit trail and the matching business log line. Every hospital and facility write goes
 * through {@link #record}, so this is the single place that reports "change committed" — only after the
 * transaction has really committed. Only identifiers and record codes are logged, never request bodies.
 */
@Service
public class HospitalAuditService {

    private static final Logger log = LoggerFactory.getLogger(HospitalAuditService.class);

    private final HospitalAuditLogRepository repo;

    public HospitalAuditService(HospitalAuditLogRepository repo) {
        this.repo = repo;
    }

    public void record(Hospital h, UUID actor, String action, String type, UUID entity, String description) {
        HospitalAuditLog l = new HospitalAuditLog();
        l.setTenantId(h.getTenantId());
        l.setHospitalId(h.getId());
        l.setActorId(actor);
        l.setAction(action);
        l.setEntityType(type);
        l.setEntityId(entity);
        l.setDescription(description);
        l.setCorrelationId(MDC.get("correlationId"));
        l.setCreatedBy(actor);
        repo.save(l);
        if (action.endsWith("_DELETED")) {
            return; // FacilityDeletionService logs its own post-commit line
        }
        UUID hospitalId = h.getId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    log.info("Hospital change committed action={} type={} id={} hospitalId={} actorId={}",
                            action, type, entity, hospitalId, actor);
                }
            });
        } else {
            log.info("Hospital change recorded action={} type={} id={} hospitalId={} actorId={}",
                    action, type, entity, hospitalId, actor);
        }
    }
}
