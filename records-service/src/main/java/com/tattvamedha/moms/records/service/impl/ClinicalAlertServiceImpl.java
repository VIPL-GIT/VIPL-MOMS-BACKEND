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
import com.tattvamedha.moms.records.dto.request.ClinicalAlertRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.entity.ClinicalAlert;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.mapper.ClinicalAlertMapper;
import com.tattvamedha.moms.records.repository.ClinicalAlertRepository;
import com.tattvamedha.moms.records.service.ClinicalAlertService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicalAlertServiceImpl implements ClinicalAlertService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final ClinicalAlertRepository repository;
    private final ClinicalAlertMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ClinicalAlertResponse create(ClinicalAlertRequest request) {
        UUID tenantId = scopes.tenantScope();
        log.info("Creating clinical alert");

        ClinicalAlert entity = mapper.toEntity(request);
        entity.setTenantId(tenantId);

        repository.save(entity);
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "CLINICAL_ALERT_CREATED", "ClinicalAlert", entity.getId(), null, "Created");
        log.info("Clinical alert created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicalAlertResponse get(UUID id) {
        UUID tenantId = scopes.tenantScope();
        return repository.findByIdAndTenantId(id, tenantId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Clinical alert"));
    }

    @Override
    @Transactional
    public ClinicalAlertResponse update(UUID id, ClinicalAlertRequest request) {
        UUID tenantId = scopes.tenantScope();
        ClinicalAlert entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Clinical alert"));

        mapper.update(request, entity);

        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "CLINICAL_ALERT_UPDATED", "ClinicalAlert", id, null, "Updated");
        log.info("Clinical alert updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ClinicalAlertResponse> list(UUID patientId, AlertType alertType, RecordStatus status, String q, int page, int size, String sort) {
        // Records are listed per patient only: never every patient's records across the organisation.
        if (patientId == null) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PATIENT_REQUIRED", "Choose a patient to see their records.");
        }
        UUID tenantId = scopes.tenantScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<ClinicalAlert>all(Specs.tenant(tenantId), Specs.eq("patientId", patientId), Specs.eq("alertType", alertType), Specs.eq("status", status), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ClinicalAlertResponse changeStatus(UUID id, ClinicalAlertStatusRequest request) {
        UUID tenantId = scopes.tenantScope();
        ClinicalAlert entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Clinical alert"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "CLINICAL_ALERT_STATUS_CHANGED", "ClinicalAlert", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Clinical alert status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
