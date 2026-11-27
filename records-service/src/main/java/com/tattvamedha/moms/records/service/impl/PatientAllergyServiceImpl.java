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
import com.tattvamedha.moms.records.dto.request.PatientAllergyRequest;
import com.tattvamedha.moms.records.dto.request.PatientAllergyStatusRequest;
import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.entity.PatientAllergy;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.mapper.PatientAllergyMapper;
import com.tattvamedha.moms.records.repository.PatientAllergyRepository;
import com.tattvamedha.moms.records.service.PatientAllergyService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PatientAllergyServiceImpl implements PatientAllergyService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "allergen");

    private final PatientAllergyRepository repository;
    private final PatientAllergyMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public PatientAllergyResponse create(PatientAllergyRequest request) {
        UUID tenantId = scopes.tenantScope();
        log.info("Creating allergy");

        PatientAllergy entity = mapper.toEntity(request);
        entity.setTenantId(tenantId);

        repository.save(entity);
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PATIENT_ALLERGY_CREATED", "PatientAllergy", entity.getId(), null, "Created");
        log.info("Allergy created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PatientAllergyResponse get(UUID id) {
        UUID tenantId = scopes.tenantScope();
        return repository.findByIdAndTenantId(id, tenantId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Allergy"));
    }

    @Override
    @Transactional
    public PatientAllergyResponse update(UUID id, PatientAllergyRequest request) {
        UUID tenantId = scopes.tenantScope();
        PatientAllergy entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Allergy"));

        mapper.update(request, entity);

        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PATIENT_ALLERGY_UPDATED", "PatientAllergy", id, null, "Updated");
        log.info("Allergy updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PatientAllergyResponse> list(UUID patientId, AllergyCategory category, RecordStatus status, String q, int page, int size, String sort) {
        // Records are listed per patient only: never every patient's records across the organisation.
        if (patientId == null) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PATIENT_REQUIRED", "Choose a patient to see their records.");
        }
        UUID tenantId = scopes.tenantScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<PatientAllergy>all(Specs.tenant(tenantId), Specs.eq("patientId", patientId), Specs.eq("category", category), Specs.eq("status", status), Specs.search(q, "allergen"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public PatientAllergyResponse changeStatus(UUID id, PatientAllergyStatusRequest request) {
        UUID tenantId = scopes.tenantScope();
        PatientAllergy entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Allergy"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "PATIENT_ALLERGY_STATUS_CHANGED", "PatientAllergy", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Allergy status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
