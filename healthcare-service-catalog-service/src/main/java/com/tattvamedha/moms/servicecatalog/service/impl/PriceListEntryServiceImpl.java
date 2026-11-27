package com.tattvamedha.moms.servicecatalog.service.impl;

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
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.PriceListEntryResponse;
import com.tattvamedha.moms.servicecatalog.entity.PriceListEntry;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import com.tattvamedha.moms.servicecatalog.mapper.PriceListEntryMapper;
import com.tattvamedha.moms.servicecatalog.repository.PriceListEntryRepository;
import com.tattvamedha.moms.servicecatalog.repository.HealthcareServiceRepository;
import com.tattvamedha.moms.servicecatalog.service.PriceListEntryService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceListEntryServiceImpl implements PriceListEntryService {

    private static final Set<String> SORTABLE = Set.of("effectiveFrom", "createdAt");

    private final PriceListEntryRepository repository;
    private final HealthcareServiceRepository healthcareServiceRepository;
    private final PriceListEntryMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public PriceListEntryResponse create(PriceListEntryRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating tariff price");

        PriceListEntry entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setService(healthcareServiceRepository.findByIdAndTenantIdAndHospitalId(request.serviceId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare Service")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PRICE_LIST_ENTRY_CREATED", "PriceListEntry", entity.getId(), null, "Created");
        log.info("Tariff price created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PriceListEntryResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Tariff price"));
    }

    @Override
    @Transactional
    public PriceListEntryResponse update(UUID id, PriceListEntryRequest request) {
        Scope scope = scopes.hospitalScope();
        PriceListEntry entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Tariff price"));

        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PRICE_LIST_ENTRY_UPDATED", "PriceListEntry", id, null, "Updated");
        log.info("Tariff price updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PriceListEntryResponse> list(UUID serviceId, TariffClass tariffClass, CatalogStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "effectiveFrom,desc");
        var spec = Specs.<PriceListEntry>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("service.id", serviceId), Specs.eq("tariffClass", tariffClass), Specs.eq("status", status), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public PriceListEntryResponse changeStatus(UUID id, PriceListEntryStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        PriceListEntry entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Tariff price"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PRICE_LIST_ENTRY_STATUS_CHANGED", "PriceListEntry", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Tariff price status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}
