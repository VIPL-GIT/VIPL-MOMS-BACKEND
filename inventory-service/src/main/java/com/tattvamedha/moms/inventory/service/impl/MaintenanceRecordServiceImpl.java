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
import com.tattvamedha.moms.inventory.dto.request.MaintenanceRecordRequest;

import com.tattvamedha.moms.inventory.dto.response.MaintenanceRecordResponse;
import com.tattvamedha.moms.inventory.entity.MaintenanceRecord;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;
import com.tattvamedha.moms.inventory.mapper.MaintenanceRecordMapper;
import com.tattvamedha.moms.inventory.repository.MaintenanceRecordRepository;
import com.tattvamedha.moms.inventory.repository.AssetRepository;
import com.tattvamedha.moms.inventory.service.MaintenanceRecordService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaintenanceRecordServiceImpl implements MaintenanceRecordService {

    private static final Set<String> SORTABLE = Set.of("performedOn", "createdAt");

    private final MaintenanceRecordRepository repository;
    private final AssetRepository assetRepository;
    private final MaintenanceRecordMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public MaintenanceRecordResponse create(MaintenanceRecordRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating maintenance record");

        MaintenanceRecord entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setAsset(assetRepository.findByIdAndTenantIdAndHospitalId(request.assetId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Asset")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "MAINTENANCE_RECORD_CREATED", "MaintenanceRecord", entity.getId(), null, "Created");
        log.info("Maintenance record created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public MaintenanceRecordResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance record"));
    }

    @Override
    @Transactional
    public MaintenanceRecordResponse update(UUID id, MaintenanceRecordRequest request) {
        Scope scope = scopes.hospitalScope();
        MaintenanceRecord entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance record"));

        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "MAINTENANCE_RECORD_UPDATED", "MaintenanceRecord", id, null, "Updated");
        log.info("Maintenance record updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MaintenanceRecordResponse> list(UUID assetId, MaintenanceType maintenanceType, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "performedOn,desc");
        var spec = Specs.<MaintenanceRecord>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("asset.id", assetId), Specs.eq("maintenanceType", maintenanceType), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }
}
