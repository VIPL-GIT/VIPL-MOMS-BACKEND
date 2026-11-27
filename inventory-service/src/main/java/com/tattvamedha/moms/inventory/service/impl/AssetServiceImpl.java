package com.tattvamedha.moms.inventory.service.impl;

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
import com.tattvamedha.moms.inventory.dto.request.AssetRequest;
import com.tattvamedha.moms.inventory.dto.request.AssetStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.AssetResponse;
import com.tattvamedha.moms.inventory.entity.Asset;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
import com.tattvamedha.moms.inventory.mapper.AssetMapper;
import com.tattvamedha.moms.inventory.repository.AssetRepository;
import com.tattvamedha.moms.inventory.service.AssetService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssetServiceImpl implements AssetService {

    private static final Set<String> SORTABLE = Set.of("name", "nextMaintenanceDate", "createdAt");

    private final AssetRepository repository;
    private final AssetMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient departmentRefs;

    @Override
    @Transactional
    public AssetResponse create(AssetRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating asset");
        if (request.assetTag() != null && repository.existsByTenantIdAndHospitalIdAndAssetTagIgnoreCase(scope.tenantId(), scope.hospitalId(), request.assetTag())) {
            throw new DuplicateResourceException("A asset with this asset tag already exists.");
        }
        departmentRefs.activeDepartment(scope, request.departmentId());
        Asset entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "ASSET_CREATED", "Asset", entity.getId(), null, "Created");
        log.info("Asset created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public AssetResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Asset"));
    }

    @Override
    @Transactional
    public AssetResponse update(UUID id, AssetRequest request) {
        Scope scope = scopes.hospitalScope();
        Asset entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Asset"));
        if (request.assetTag() != null && repository.existsByTenantIdAndHospitalIdAndAssetTagIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.assetTag(), id)) {
            throw new DuplicateResourceException("A asset with this asset tag already exists.");
        }
        if (request.departmentId() != null && !request.departmentId().equals(entity.getDepartmentId())) {
            departmentRefs.activeDepartment(scope, request.departmentId());
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "ASSET_UPDATED", "Asset", id, null, "Updated");
        log.info("Asset updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AssetResponse> list(UUID departmentId, AssetStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<Asset>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("departmentId", departmentId), Specs.eq("status", status), Specs.search(q, "assetTag", "name", "serialNumber"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public AssetResponse changeStatus(UUID id, AssetStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        Asset entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Asset"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "ASSET_STATUS_CHANGED", "Asset", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Asset status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
