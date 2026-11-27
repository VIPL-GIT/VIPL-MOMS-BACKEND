package com.tattvamedha.moms.laboratory.service.impl;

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
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse;
import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.mapper.LabTestParameterMapper;
import com.tattvamedha.moms.laboratory.repository.LabTestParameterRepository;
import com.tattvamedha.moms.laboratory.repository.LabTestDefinitionRepository;
import com.tattvamedha.moms.laboratory.service.LabTestParameterService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LabTestParameterServiceImpl implements LabTestParameterService {

    private static final Set<String> SORTABLE = Set.of("sortOrder", "name");

    private final LabTestParameterRepository repository;
    private final LabTestDefinitionRepository labTestDefinitionRepository;
    private final LabTestParameterMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public LabTestParameterResponse create(LabTestParameterRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating test parameter");

        LabTestParameter entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setTestDefinition(labTestDefinitionRepository.findByIdAndTenantIdAndHospitalId(request.testDefinitionId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Lab Test Definition")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_PARAMETER_CREATED", "LabTestParameter", entity.getId(), null, "Created");
        log.info("Test parameter created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public LabTestParameterResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Test parameter"));
    }

    @Override
    @Transactional
    public LabTestParameterResponse update(UUID id, LabTestParameterRequest request) {
        Scope scope = scopes.hospitalScope();
        LabTestParameter entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Test parameter"));

        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_PARAMETER_UPDATED", "LabTestParameter", id, null, "Updated");
        log.info("Test parameter updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<LabTestParameterResponse> list(UUID testDefinitionId, MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "sortOrder,asc");
        var spec = Specs.<LabTestParameter>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("testDefinition.id", testDefinitionId), Specs.eq("status", status), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public LabTestParameterResponse changeStatus(UUID id, LabTestParameterStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        LabTestParameter entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Test parameter"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_PARAMETER_STATUS_CHANGED", "LabTestParameter", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Test parameter status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
