package com.tattvamedha.moms.integration.service.impl;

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
import com.tattvamedha.moms.integration.dto.request.ExternalSystemRequest;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemStatusRequest;
import com.tattvamedha.moms.integration.dto.response.ExternalSystemResponse;
import com.tattvamedha.moms.integration.entity.ExternalSystem;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;
import com.tattvamedha.moms.integration.mapper.ExternalSystemMapper;
import com.tattvamedha.moms.integration.repository.ExternalSystemRepository;
import com.tattvamedha.moms.integration.service.ExternalSystemService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalSystemServiceImpl implements ExternalSystemService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final ExternalSystemRepository repository;
    private final ExternalSystemMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ExternalSystemResponse create(ExternalSystemRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating external system");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A external system with this code already exists.");
        }
        ExternalSystem entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "EXTERNAL_SYSTEM_CREATED", "ExternalSystem", entity.getId(), null, "Created");
        log.info("External system created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ExternalSystemResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("External system"));
    }

    @Override
    @Transactional
    public ExternalSystemResponse update(UUID id, ExternalSystemRequest request) {
        Scope scope = scopes.hospitalScope();
        ExternalSystem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("External system"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A external system with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "EXTERNAL_SYSTEM_UPDATED", "ExternalSystem", id, null, "Updated");
        log.info("External system updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ExternalSystemResponse> list(SystemType systemType, IntegrationStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<ExternalSystem>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("systemType", systemType), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ExternalSystemResponse changeStatus(UUID id, ExternalSystemStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        ExternalSystem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("External system"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "EXTERNAL_SYSTEM_STATUS_CHANGED", "ExternalSystem", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("External system status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
