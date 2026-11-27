package com.tattvamedha.moms.radiology.service.impl;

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
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationRequest;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationStatusRequest;
import com.tattvamedha.moms.radiology.dto.response.ImagingExaminationResponse;
import com.tattvamedha.moms.radiology.entity.ImagingExamination;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import com.tattvamedha.moms.radiology.mapper.ImagingExaminationMapper;
import com.tattvamedha.moms.radiology.repository.ImagingExaminationRepository;
import com.tattvamedha.moms.radiology.service.ImagingExaminationService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImagingExaminationServiceImpl implements ImagingExaminationService {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final ImagingExaminationRepository repository;
    private final ImagingExaminationMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.radiology.repository.ImagingOrderRepository orders;

    @Override
    @Transactional
    public ImagingExaminationResponse create(ImagingExaminationRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating imaging examination");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A imaging examination with this code already exists.");
        }
        ImagingExamination entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        linkWaitingOrders(scope, entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "IMAGING_EXAMINATION_CREATED", "ImagingExamination", entity.getId(), null, "Created");
        log.info("Imaging examination created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ImagingExaminationResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Imaging examination"));
    }

    @Override
    @Transactional
    public ImagingExaminationResponse update(UUID id, ImagingExaminationRequest request) {
        Scope scope = scopes.hospitalScope();
        ImagingExamination entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Imaging examination"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A imaging examination with this code already exists.");
        }
        mapper.update(request, entity);
        linkWaitingOrders(scope, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "IMAGING_EXAMINATION_UPDATED", "ImagingExamination", id, null, "Updated");
        log.info("Imaging examination updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ImagingExaminationResponse> list(Modality modality, UUID serviceId, MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<ImagingExamination>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("modality", modality), Specs.eq("serviceId", serviceId), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ImagingExaminationResponse changeStatus(UUID id, ImagingExaminationStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        ImagingExamination entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Imaging examination"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        linkWaitingOrders(scope, entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "IMAGING_EXAMINATION_STATUS_CHANGED", "ImagingExamination", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Imaging examination status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    /** Orders that arrived before this examination was configured get its modality as soon as it is active. */
    private void linkWaitingOrders(com.tattvamedha.moms.common.security.Scope scope, com.tattvamedha.moms.radiology.entity.ImagingExamination entity) {
        if (entity.getStatus() != com.tattvamedha.moms.radiology.entity.enums.MasterStatus.ACTIVE || entity.getServiceId() == null) {
            return;
        }
        repository.flush();
        int linked = orders.linkUnconfigured(scope.tenantId(), scope.hospitalId(), entity.getServiceId(), entity);
        if (linked > 0) {
            log.info("Linked {} waiting imaging order(s) to examination id={}", linked, entity.getId());
        }
    }
}
