package com.tattvamedha.moms.audit.service;

import com.tattvamedha.moms.audit.dto.response.AuditRecordResponse;
import com.tattvamedha.moms.audit.entity.AuditRecord;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;
import com.tattvamedha.moms.audit.mapper.AuditRecordMapper;
import com.tattvamedha.moms.audit.repository.AuditRecordRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ingest (idempotent) and query of the append-only audit trail. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditStoreService {

    private final AuditRecordRepository records;
    private final AuditRecordMapper mapper;
    private final ScopeResolver scopes;

    /** Matches common-lib AuditPublisher.AuditEvent. */
    public record IncomingAuditEvent(@NotNull UUID eventId, @NotBlank @Size(max = 60) String sourceService,
                                     @NotBlank String category, @NotBlank @Size(max = 100) String action,
                                     @NotBlank @Size(max = 100) String entityType, UUID entityId, UUID patientId, UUID actorId,
                                     @Size(max = 150) String actorName, @Size(max = 1000) String description,
                                     @Size(max = 100) String traceId, @NotNull Instant occurredAt) {
    }

    @Transactional
    public void ingest(IncomingAuditEvent e) {
        Scope scope = scopes.hospitalScope();
        if (records.existsByEventId(e.eventId())) {
            return; // redelivery
        }
        AuditRecord r = new AuditRecord();
        r.setTenantId(scope.tenantId());
        r.setHospitalId(scope.hospitalId());
        r.setEventId(e.eventId());
        r.setSourceService(e.sourceService());
        r.setCategory(AuditCategory.valueOf(e.category()));
        r.setAction(e.action());
        r.setEntityType(e.entityType());
        r.setEntityId(e.entityId());
        r.setPatientId(e.patientId());
        r.setActorId(e.actorId());
        r.setActorName(e.actorName());
        r.setDescription(e.description());
        r.setTraceId(e.traceId());
        r.setOccurredAt(e.occurredAt());
        try {
            records.saveAndFlush(r);
        } catch (DataIntegrityViolationException race) {
            log.debug("Concurrent duplicate audit event ignored eventId={}", e.eventId());
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditRecordResponse> search(AuditCategory category, String action, UUID patientId, UUID actorId,
                                                    String entityType, UUID entityId, Instant from, Instant to, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<AuditRecord>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("category", category),
                Specs.eq("action", action), Specs.eq("patientId", patientId), Specs.eq("actorId", actorId),
                Specs.eq("entityType", entityType), Specs.eq("entityId", entityId),
                Specs.instantFrom("occurredAt", from), Specs.instantTo("occurredAt", to));
        return cappedPage(spec, PageRequests.of(page, size, "occurredAt,desc", Set.of("occurredAt"), "occurredAt,desc"));
    }

    /**
     * A page without counting the whole trail (load test, 6 Dec 2026: with 10 lakh rows the exact count made every page
     * take about 2 seconds). The total is exact up to 10,000 and shown as "10,000+" beyond that.
     */
    private PageResponse<AuditRecordResponse> cappedPage(org.springframework.data.jpa.domain.Specification<AuditRecord> spec,
                                                         org.springframework.data.domain.Pageable pageable) {
        var slice = records.findBy(spec, q -> q.slice(pageable));
        int page = pageable.getPageNumber();
        int size = pageable.getPageSize();
        long counted;
        if (!slice.hasNext() && !(slice.isEmpty() && page > 0)) {
            counted = (long) page * size + slice.getNumberOfElements();
        } else if (records.findBy(spec, q -> q.slice(org.springframework.data.domain.PageRequest.of((int) PageResponse.COUNT_CAP, 1))).hasContent()) {
            counted = PageResponse.COUNT_CAP + 1;
        } else {
            counted = records.count(spec);
        }
        return PageResponse.capped(slice.getContent().stream().map(mapper::toResponse).toList(), page, size, counted);
    }

    /**
     * The same search read with a cursor (scale update, 6 Dec 2026): newest first, continuing after the last row of
     * the previous page, so deep pages cost the same as the first and no total is counted. Uses idx_audit_time.
     */
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.CursorPage<AuditRecordResponse> feed(AuditCategory category, String action,
            UUID patientId, UUID actorId, String entityType, UUID entityId, Instant from, Instant to, String cursor, int size) {
        Scope scope = scopes.hospitalScope();
        int n = com.tattvamedha.moms.common.api.CursorPage.safeSize(size);
        var after = com.tattvamedha.moms.common.api.CursorPage.Position.decode(cursor);
        org.springframework.data.jpa.domain.Specification<AuditRecord> olderThan = after == null ? null : (root, q, cb) -> cb.or(
                cb.lessThan(root.get("occurredAt"), after.at()),
                cb.and(cb.equal(root.get("occurredAt"), after.at()), cb.lessThan(root.get("id"), after.id())));
        var spec = Specs.<AuditRecord>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("category", category),
                Specs.eq("action", action), Specs.eq("patientId", patientId), Specs.eq("actorId", actorId),
                Specs.eq("entityType", entityType), Specs.eq("entityId", entityId),
                Specs.instantFrom("occurredAt", from), Specs.instantTo("occurredAt", to), olderThan);
        var sort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "occurredAt", "id");
        java.util.List<AuditRecordResponse> rows = records.findBy(spec, q -> q.sortBy(sort).limit(n + 1).all())
                .stream().map(mapper::toResponse).toList();
        return com.tattvamedha.moms.common.api.CursorPage.of(rows, n,
                r -> new com.tattvamedha.moms.common.api.CursorPage.Position(r.occurredAt(), r.id()));
    }

    /** "Who accessed this patient's record?" - clinical access and actions on one patient. */
    @Transactional(readOnly = true)
    public PageResponse<AuditRecordResponse> patientAccessLog(UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<AuditRecord>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId));
        return cappedPage(spec, PageRequests.of(page, size, "occurredAt,desc", Set.of("occurredAt"), "occurredAt,desc"));
    }
}
