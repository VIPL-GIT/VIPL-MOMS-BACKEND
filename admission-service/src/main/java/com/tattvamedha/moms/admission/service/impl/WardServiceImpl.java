package com.tattvamedha.moms.admission.service.impl;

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
import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.dto.request.WardStatusRequest;
import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
import com.tattvamedha.moms.admission.mapper.WardMapper;
import com.tattvamedha.moms.admission.repository.WardRepository;
import com.tattvamedha.moms.admission.service.WardService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class WardServiceImpl implements WardService {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final WardRepository repository;
    private final WardMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient departmentRefs;

    @Override
    @Transactional
    public WardResponse create(WardRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating ward");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A ward with this code already exists.");
        }
        departmentRefs.activeDepartment(scope, request.departmentId());
        Ward entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WARD_CREATED", "Ward", entity.getId(), null, "Created");
        log.info("Ward created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public WardResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
    }

    @Override
    @Transactional
    public WardResponse update(UUID id, WardRequest request) {
        Scope scope = scopes.hospitalScope();
        Ward entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A ward with this code already exists.");
        }
        if (request.departmentId() != null && !request.departmentId().equals(entity.getDepartmentId())) {
            departmentRefs.activeDepartment(scope, request.departmentId());
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WARD_UPDATED", "Ward", id, null, "Updated");
        log.info("Ward updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<WardResponse> list(WardType wardType, WardStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<Ward>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("wardType", wardType), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public WardResponse changeStatus(UUID id, WardStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        Ward entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "WARD_STATUS_CHANGED", "Ward", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Ward status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
