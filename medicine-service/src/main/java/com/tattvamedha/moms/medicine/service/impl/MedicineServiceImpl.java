package com.tattvamedha.moms.medicine.service.impl;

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
import com.tattvamedha.moms.medicine.dto.request.MedicineRequest;
import com.tattvamedha.moms.medicine.dto.request.MedicineStatusRequest;
import com.tattvamedha.moms.medicine.dto.response.MedicineResponse;
import com.tattvamedha.moms.medicine.entity.Medicine;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;
import com.tattvamedha.moms.medicine.mapper.MedicineMapper;
import com.tattvamedha.moms.medicine.repository.MedicineRepository;
import com.tattvamedha.moms.medicine.service.MedicineService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineServiceImpl implements MedicineService {

    private static final Set<String> SORTABLE = Set.of("name", "genericName", "createdAt");

    private final MedicineRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final MedicineMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.files.FileReferenceClient fileRefs;

    @Override
    @Transactional
    public MedicineResponse create(MedicineRequest request) {
        UUID tenantId = scopes.tenantScope();
        log.info("Creating medicine");
        if (request.medicineCode() != null && repository.existsByTenantIdAndMedicineCodeIgnoreCase(tenantId, request.medicineCode())) {
            throw new DuplicateResourceException("A medicine with this medicine code already exists.");
        }
        Medicine entity = mapper.toEntity(request);
        entity.setTenantId(tenantId);

        repository.save(entity);
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "MEDICINE_CREATED", "Medicine", entity.getId(), null, "Created");
        log.info("Medicine created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public MedicineResponse get(UUID id) {
        UUID tenantId = scopes.tenantScope();
        return repository.findByIdAndTenantId(id, tenantId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine"));
    }

    @Override
    @Transactional
    public MedicineResponse setImage(UUID id, UUID fileId) {
        UUID tenantId = scopes.tenantScope();
        Medicine entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new com.tattvamedha.moms.common.exception.ResourceNotFoundException("Medicine"));
        UUID previous = entity.getImageFileId();
        if (java.util.Objects.equals(previous, fileId)) {
            return mapper.toResponse(entity);
        }
        var scope = new com.tattvamedha.moms.common.security.Scope(tenantId, null, null);
        if (fileId != null) {
            fileRefs.attach(scope, fileId, "MEDICINE_IMAGE", id);
        }
        entity.setImageFileId(fileId);
        if (previous != null) {
            fileRefs.retire(scope, previous, id);
        }
        log.info("Medicine image {} medicineId={}", fileId == null ? "removed" : "updated", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional
    public MedicineResponse update(UUID id, MedicineRequest request) {
        UUID tenantId = scopes.tenantScope();
        Medicine entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine"));
        if (request.medicineCode() != null && repository.existsByTenantIdAndMedicineCodeIgnoreCaseAndIdNot(tenantId, request.medicineCode(), id)) {
            throw new DuplicateResourceException("A medicine with this medicine code already exists.");
        }
        mapper.update(request, entity);

        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "MEDICINE_UPDATED", "Medicine", id, null, "Updated");
        log.info("Medicine updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MedicineResponse> list(DosageForm dosageForm, ScheduleCategory scheduleCategory, MedicineStatus status, String q, int page, int size, String sort) {
        UUID tenantId = scopes.tenantScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<Medicine>all(Specs.tenant(tenantId), Specs.eq("dosageForm", dosageForm), Specs.eq("scheduleCategory", scheduleCategory), Specs.eq("status", status), Specs.search(q, "medicineCode", "name", "genericName", "brandName"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public MedicineResponse changeStatus(UUID id, MedicineStatusRequest request) {
        UUID tenantId = scopes.tenantScope();
        Medicine entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "MEDICINE_STATUS_CHANGED", "Medicine", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Medicine status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        UUID tenantId = scopes.tenantScope();
        UUID hospitalId = null;
        log.info("Permanent deletion requested type=medicine id={}", id);
        Medicine entity = repository.lockForDelete(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine"));
        deletionGuard.requireInactive("medicine", entity.getStatus() == com.tattvamedha.moms.medicine.entity.enums.MedicineStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.requireUnusedElsewhere("medicine", id, tenantId, hospitalId, java.util.List.of(
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("pharmacy-service", "medicine", "pharmacy stock or prescriptions"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("treatment-service", "medicine", "clinical prescriptions"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("records-service", "medicine", "patient allergy records")));
        jdbc.update("delete from medicine_ingredients where medicine_id = ?", id);
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "MEDICINE_DELETED", "Medicine", id, null, "Permanently deleted");
        deletionGuard.afterCommit("medicine", id, () -> "tenantId=" + tenantId);
    }
}
