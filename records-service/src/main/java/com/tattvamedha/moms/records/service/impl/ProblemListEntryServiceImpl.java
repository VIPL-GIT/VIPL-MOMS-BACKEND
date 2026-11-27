package com.tattvamedha.moms.records.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryRequest;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryStatusRequest;
import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import com.tattvamedha.moms.records.entity.ProblemListEntry;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.mapper.ProblemListEntryMapper;
import com.tattvamedha.moms.records.repository.ProblemListEntryRepository;
import com.tattvamedha.moms.records.service.ProblemListEntryService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProblemListEntryServiceImpl implements ProblemListEntryService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final ProblemListEntryRepository repository;
    private final ProblemListEntryMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ProblemListEntryResponse create(ProblemListEntryRequest request) {
        UUID tenantId = scopes.tenantScope();
        log.info("Creating problem");

        ProblemListEntry entity = mapper.toEntity(request);
        entity.setTenantId(tenantId);

        repository.save(entity);
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PROBLEM_LIST_ENTRY_CREATED", "ProblemListEntry", entity.getId(), null, "Created");
        log.info("Problem created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ProblemListEntryResponse get(UUID id) {
        UUID tenantId = scopes.tenantScope();
        return repository.findByIdAndTenantId(id, tenantId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Problem"));
    }

    @Override
    @Transactional
    public ProblemListEntryResponse update(UUID id, ProblemListEntryRequest request) {
        UUID tenantId = scopes.tenantScope();
        ProblemListEntry entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Problem"));

        mapper.update(request, entity);

        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PROBLEM_LIST_ENTRY_UPDATED", "ProblemListEntry", id, null, "Updated");
        log.info("Problem updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProblemListEntryResponse> list(UUID patientId, RecordStatus status, String q, int page, int size, String sort) {
        // Records are listed per patient only: never every patient's records across the organisation.
        if (patientId == null) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PATIENT_REQUIRED", "Choose a patient to see their records.");
        }
        UUID tenantId = scopes.tenantScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<ProblemListEntry>all(Specs.tenant(tenantId), Specs.eq("patientId", patientId), Specs.eq("status", status), Specs.search(q, "description", "icd10Code"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ProblemListEntryResponse changeStatus(UUID id, ProblemListEntryStatusRequest request) {
        UUID tenantId = scopes.tenantScope();
        ProblemListEntry entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Problem"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PROBLEM_LIST_ENTRY_STATUS_CHANGED", "ProblemListEntry", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Problem status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
