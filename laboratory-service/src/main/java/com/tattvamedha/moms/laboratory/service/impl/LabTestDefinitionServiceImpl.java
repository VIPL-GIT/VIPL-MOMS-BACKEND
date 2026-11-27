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
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestDefinitionResponse;
import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.mapper.LabTestDefinitionMapper;
import com.tattvamedha.moms.laboratory.repository.LabTestDefinitionRepository;
import com.tattvamedha.moms.laboratory.service.LabTestDefinitionService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LabTestDefinitionServiceImpl implements LabTestDefinitionService {

    private static final Set<String> SORTABLE = Set.of("name", "code", "createdAt");

    private final LabTestDefinitionRepository repository;
    private final LabTestDefinitionMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.laboratory.repository.LabOrderRepository orders;

    @Override
    @Transactional
    public LabTestDefinitionResponse create(LabTestDefinitionRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating lab test");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A lab test with this code already exists.");
        }
        LabTestDefinition entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        linkWaitingOrders(scope, entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_DEFINITION_CREATED", "LabTestDefinition", entity.getId(), null, "Created");
        log.info("Lab test created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public LabTestDefinitionResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Lab test"));
    }

    @Override
    @Transactional
    public LabTestDefinitionResponse update(UUID id, LabTestDefinitionRequest request) {
        Scope scope = scopes.hospitalScope();
        LabTestDefinition entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Lab test"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A lab test with this code already exists.");
        }
        mapper.update(request, entity);
        linkWaitingOrders(scope, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_DEFINITION_UPDATED", "LabTestDefinition", id, null, "Updated");
        log.info("Lab test updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<LabTestDefinitionResponse> list(LabSection section, UUID serviceId, MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<LabTestDefinition>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("section", section), Specs.eq("serviceId", serviceId), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public LabTestDefinitionResponse changeStatus(UUID id, LabTestDefinitionStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        LabTestDefinition entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Lab test"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        linkWaitingOrders(scope, entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "LAB_TEST_DEFINITION_STATUS_CHANGED", "LabTestDefinition", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Lab test status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    /**
     * Orders that arrived before this test was configured are linked as soon as the test is active, so the
     * laboratory can enter their results (orders already resulted keep their history).
     */
    private void linkWaitingOrders(Scope scope, LabTestDefinition entity) {
        if (entity.getStatus() != MasterStatus.ACTIVE || entity.getServiceId() == null) {
            return;
        }
        repository.flush();
        int linked = orders.linkUnconfigured(scope.tenantId(), scope.hospitalId(), entity.getServiceId(), entity);
        if (linked > 0) {
            log.info("Linked {} waiting lab order(s) to test definition id={}", linked, entity.getId());
        }
    }
}
